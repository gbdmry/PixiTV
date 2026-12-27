package com.pixitv.tv.data

import android.content.Context

data class PixivUser(
    val id: Long,
    val name: String,
    val avatarUrl: String = "",
    val isPremium: Boolean = false,
)

data class PixivAuthTokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
    val user: PixivUser? = null,
)

data class AccountIllustPage(
    val works: List<ArtworkSummary>,
    val nextUrl: String? = null,
)

class PixivAccountException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Pixiv 登录凭据只保存在应用私有 SharedPreferences（allowBackup=false）；
 * 不写入日志、不进入导出的文件、不提交到仓库。退出登录会清除全部令牌。
 */
class AccountStore(context: Context) {
    private val prefs = context.getSharedPreferences("pixitv_account", Context.MODE_PRIVATE)

    var accessToken: String
        get() = prefs.getString(KEY_ACCESS_TOKEN, "").orEmpty()
        private set(value) { prefs.edit().putString(KEY_ACCESS_TOKEN, value).apply() }

    var refreshToken: String
        get() = prefs.getString(KEY_REFRESH_TOKEN, "").orEmpty()
        private set(value) { prefs.edit().putString(KEY_REFRESH_TOKEN, value).apply() }

    var expiresAtMillis: Long
        get() = prefs.getLong(KEY_EXPIRES_AT, 0L)
        private set(value) { prefs.edit().putLong(KEY_EXPIRES_AT, value).apply() }

    var userId: Long
        get() = prefs.getLong(KEY_USER_ID, 0L)
        private set(value) { prefs.edit().putLong(KEY_USER_ID, value).apply() }

    var userName: String
        get() = prefs.getString(KEY_USER_NAME, "").orEmpty()
        private set(value) { prefs.edit().putString(KEY_USER_NAME, value).apply() }

    var userAvatar: String
        get() = prefs.getString(KEY_USER_AVATAR, "").orEmpty()
        private set(value) { prefs.edit().putString(KEY_USER_AVATAR, value).apply() }

    var isPremium: Boolean
        get() = prefs.getBoolean(KEY_IS_PREMIUM, false)
        private set(value) { prefs.edit().putBoolean(KEY_IS_PREMIUM, value).apply() }

    var pendingVerifier: String
        get() = prefs.getString(KEY_PENDING_VERIFIER, "").orEmpty()
        private set(value) { prefs.edit().putString(KEY_PENDING_VERIFIER, value).apply() }

    var pendingCreatedAt: Long
        get() = prefs.getLong(KEY_PENDING_CREATED_AT, 0L)
        private set(value) { prefs.edit().putLong(KEY_PENDING_CREATED_AT, value).apply() }

    val isLoggedIn: Boolean
        get() = userId > 0L && refreshToken.isNotBlank()

    fun saveLogin(tokens: PixivAuthTokens, user: PixivUser) {
        prefs.edit()
            .putString(KEY_ACCESS_TOKEN, tokens.accessToken)
            .putString(KEY_REFRESH_TOKEN, tokens.refreshToken)
            .putLong(KEY_EXPIRES_AT, System.currentTimeMillis() + tokens.expiresInSeconds.coerceAtLeast(60L) * 1000L)
            .putLong(KEY_USER_ID, user.id)
            .putString(KEY_USER_NAME, user.name)
            .putString(KEY_USER_AVATAR, user.avatarUrl)
            .putBoolean(KEY_IS_PREMIUM, user.isPremium)
            .remove(KEY_PENDING_VERIFIER)
            .remove(KEY_PENDING_CREATED_AT)
            .apply()
    }

    fun updateTokens(accessToken: String, refreshToken: String, expiresInSeconds: Long) {
        prefs.edit()
            .putString(KEY_ACCESS_TOKEN, accessToken)
            .putString(KEY_REFRESH_TOKEN, refreshToken)
            .putLong(KEY_EXPIRES_AT, System.currentTimeMillis() + expiresInSeconds.coerceAtLeast(60L) * 1000L)
            .apply()
    }

    fun savePendingLogin(verifier: String) {
        prefs.edit()
            .putString(KEY_PENDING_VERIFIER, verifier)
            .putLong(KEY_PENDING_CREATED_AT, System.currentTimeMillis())
            .apply()
    }

    fun clearAuth() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_EXPIRES_AT)
            .remove(KEY_USER_ID)
            .remove(KEY_USER_NAME)
            .remove(KEY_USER_AVATAR)
            .remove(KEY_IS_PREMIUM)
            .apply()
    }

    fun clearPendingLogin() {
        prefs.edit()
            .remove(KEY_PENDING_VERIFIER)
            .remove(KEY_PENDING_CREATED_AT)
            .apply()
    }

    private companion object {
        const val KEY_ACCESS_TOKEN = "access_token"
        const val KEY_REFRESH_TOKEN = "refresh_token"
        const val KEY_EXPIRES_AT = "expires_at"
        const val KEY_USER_ID = "user_id"
        const val KEY_USER_NAME = "user_name"
        const val KEY_USER_AVATAR = "user_avatar"
        const val KEY_IS_PREMIUM = "is_premium"
        const val KEY_PENDING_VERIFIER = "pending_verifier"
        const val KEY_PENDING_CREATED_AT = "pending_created_at"
    }
}
