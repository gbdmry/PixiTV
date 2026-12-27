package com.pixitv.tv.data

import com.pixitv.tv.network.NetworkRouter
import com.pixitv.tv.network.PixivException
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

enum class AccountTab(val label: String, val description: String) {
    PUBLIC_BOOKMARKS("公开收藏", "账号里公开的 Pixiv 收藏"),
    PRIVATE_BOOKMARKS("私密收藏", "只有账号本人可见的私密收藏"),
    FOLLOWING("关注新作", "已关注画师发布的新作品"),
}

/**
 * Pixiv OAuth2 Authorization Code + PKCE（使用 Pixiv Android 官方客户端的公开参数）。
 * 这是非官方客户端：不保存账号密码，登录在系统 / 电视浏览器里的 pixiv 官方页面完成。
 */
class PixivAccountClient(
    private val router: NetworkRouter,
    private val store: AccountStore,
) {
    private val refreshLock = Any()

    fun createLoginUrl(): String {
        val verifier = randomUrlToken(64)
        val challenge = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        store.savePendingLogin(verifier)
        return "$LOGIN_URL?code_challenge=$challenge&code_challenge_method=S256&client=pixiv-android"
    }

    fun extractCodeFromCallback(raw: String): String? {
        val text = raw.trim()
        val query = text.substringAfter('?', "").substringBefore('#')
        if (query.isNotBlank()) {
            query.split('&').forEach { pair ->
                val key = pair.substringBefore('=')
                if (key == "code") {
                    val value = pair.substringAfter('=', "").let {
                        runCatching { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }.getOrDefault(it)
                    }
                    if (value.isNotBlank()) return value
                }
            }
        }
        if (text.contains("://") || text.any { it.isWhitespace() }) return null
        return text.takeIf { it.length in 8..512 }
    }

    fun completeLogin(code: String): PixivUser {
        if (code.isBlank()) throw PixivAccountException("Pixiv 没有返回授权码，请重新登录。")
        val verifier = store.pendingVerifier
        val createdAt = store.pendingCreatedAt
        if (verifier.isBlank() || System.currentTimeMillis() - createdAt > LOGIN_TIMEOUT_MS) {
            throw PixivAccountException("登录请求已过期，请回到账号页重新点击登录。")
        }
        val raw = tokenRequest(
            mapOf(
                "client_id" to CLIENT_ID,
                "client_secret" to CLIENT_SECRET,
                "grant_type" to "authorization_code",
                "code" to code,
                "code_verifier" to verifier,
                "redirect_uri" to REDIRECT_URI,
                "include_policy" to "true",
                "get_secure_url" to "true",
            ),
        )
        val tokens = AccountParser.parseTokens(raw)
        val user = tokens.user ?: throw PixivAccountException("Pixiv 登录响应缺少用户信息，请重试。")
        store.saveLogin(tokens, user)
        return user
    }

    fun logout() {
        synchronized(refreshLock) {
            store.clearAuth()
            store.clearPendingLogin()
        }
    }

    fun fetchPage(tab: AccountTab, nextUrl: String?): AccountIllustPage {
        val url = nextUrl?.takeIf { it.isNotBlank() } ?: when (tab) {
            AccountTab.PUBLIC_BOOKMARKS -> bookmarkUrl("public")
            AccountTab.PRIVATE_BOOKMARKS -> bookmarkUrl("private")
            AccountTab.FOLLOWING -> "$FOLLOW_URL?restrict=public&filter=for_ios"
        }
        val raw = authorizedGet(url)
        return try {
            val (works, next) = HibiParser.parseAppIllustPage(raw)
            AccountIllustPage(works, normalizeNextUrl(next))
        } catch (error: PixivDataException) {
            throw PixivAccountException("Pixiv 返回的数据无法识别，请稍后再试。", error)
        }
    }

    private fun bookmarkUrl(restrict: String): String =
        "$BOOKMARKS_URL?user_id=${store.userId}&restrict=$restrict&filter=for_ios"

    private fun normalizeNextUrl(next: String?): String? {
        val value = next?.trim().orEmpty()
        if (value.isBlank()) return null
        return if (value.startsWith("https://app-api.pixiv.net/")) value
        else "https://app-api.pixiv.net/${value.trimStart('/')}"
    }

    private fun authorizedGet(url: String): String {
        val token = validAccessToken()
        try {
            return router.appRequest(url, accessToken = token).text()
        } catch (error: PixivException) {
            if (error.httpCode != 401) throw accountError(error)
            val refreshed = synchronized(refreshLock) {
                refreshLocked()
                store.accessToken
            }
            try {
                return router.appRequest(url, accessToken = refreshed).text()
            } catch (second: PixivException) {
                throw accountError(second)
            }
        }
    }

    private fun validAccessToken(): String = synchronized(refreshLock) {
        if (!store.isLoggedIn) throw PixivAccountException("请先登录 Pixiv 账号。")
        if (store.accessToken.isBlank() || System.currentTimeMillis() >= store.expiresAtMillis - 60_000L) {
            refreshLocked()
        }
        if (store.accessToken.isBlank()) throw PixivAccountException("Pixiv 登录已过期，请重新登录。")
        store.accessToken
    }

    private fun refreshLocked() {
        if (store.refreshToken.isBlank()) throw PixivAccountException("Pixiv 登录已过期，请重新登录。")
        val raw = try {
            tokenRequest(
                mapOf(
                    "client_id" to CLIENT_ID,
                    "client_secret" to CLIENT_SECRET,
                    "grant_type" to "refresh_token",
                    "refresh_token" to store.refreshToken,
                    "include_policy" to "true",
                    "get_secure_url" to "true",
                ),
            )
        } catch (error: PixivAccountException) {
            val httpCode = (error.cause as? PixivException)?.httpCode
            if (httpCode == 400 || httpCode == 401) store.clearAuth()
            throw error
        }
        val tokens = AccountParser.parseTokens(raw)
        store.updateTokens(tokens.accessToken, tokens.refreshToken, tokens.expiresInSeconds)
    }

    private fun tokenRequest(form: Map<String, String>): String {
        try {
            return router.appRequest(TOKEN_URL, accessToken = null, form = form, maxBytes = 1024L * 1024L).text()
        } catch (error: PixivException) {
            if (error.httpCode == 400 || error.httpCode == 401) {
                val refreshing = form["grant_type"] == "refresh_token"
                throw PixivAccountException(
                    if (refreshing) "Pixiv 登录已过期，请重新登录。" else "Pixiv 授权失败或授权码已过期，请重新登录。",
                    error,
                )
            }
            throw PixivAccountException("无法连接 Pixiv 登录服务：${error.userMessage}", error)
        }
    }

    private fun accountError(error: PixivException): PixivAccountException = when (error.httpCode) {
        401 -> PixivAccountException("Pixiv 登录已过期，请重新登录。", error)
        403 -> PixivAccountException("Pixiv 拒绝了这次访问（HTTP 403），请稍后重试或检查账号状态。", error)
        else -> PixivAccountException(error.userMessage, error)
    }

    private fun randomUrlToken(size: Int): String {
        val bytes = ByteArray(size)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private companion object {
        const val CLIENT_ID = "MOBrBDS8blbauoSck0ZfDbtuzpyT"
        const val CLIENT_SECRET = "lsACyCD94FhDUtGTXi3QzcFE2uU1hqtDaKeqrdwj"
        const val REDIRECT_URI = "https://app-api.pixiv.net/web/v1/users/auth/pixiv/callback"
        const val LOGIN_URL = "https://app-api.pixiv.net/web/v1/login"
        const val TOKEN_URL = "https://oauth.secure.pixiv.net/auth/token"
        const val BOOKMARKS_URL = "https://app-api.pixiv.net/v1/user/bookmarks/illust"
        const val FOLLOW_URL = "https://app-api.pixiv.net/v2/illust/follow"
        const val LOGIN_TIMEOUT_MS = 15 * 60 * 1000L
    }
}

object AccountParser {
    fun parseTokens(raw: String): PixivAuthTokens {
        val root = try {
            Json.parseToJsonElement(raw).jsonObject
        } catch (_: Exception) {
            throw PixivAccountException("Pixiv 登录响应不是有效 JSON。")
        }
        val response = (root["response"] as? JsonObject) ?: root
        val access = response.firstString("access_token")
        val refresh = response.firstString("refresh_token")
        if (access.isBlank() || refresh.isBlank()) {
            throw PixivAccountException("Pixiv 登录响应缺少 access_token / refresh_token。")
        }
        val expires = response.firstString("expires_in").toLongOrNull()?.takeIf { it > 0L } ?: 3600L
        val userObj = (response["user"] as? JsonObject) ?: (root["user"] as? JsonObject)
        return PixivAuthTokens(access, refresh, expires, parseUser(userObj))
    }

    fun parseUser(userObj: JsonObject?): PixivUser? {
        if (userObj == null) return null
        val id = userObj.firstString("id").toLongOrNull() ?: return null
        if (id <= 0L) return null
        val avatar = (userObj["profile_image_urls"] as? JsonObject)?.firstString("medium").orEmpty()
        return PixivUser(
            id = id,
            name = userObj.firstString("name").ifBlank { "Pixiv 用户 $id" },
            avatarUrl = PixivParser.upgradeAvatarUrl(avatar),
            isPremium = userObj.firstString("is_premium").equals("true", ignoreCase = true),
        )
    }

    private fun JsonObject.firstString(vararg keys: String): String = keys.firstNotNullOfOrNull { key ->
        val value = this[key]
        if (value is JsonPrimitive && value !is JsonNull) value.contentOrNull else null
    }.orEmpty()
}
