package com.pixitv.tv.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class PixivDataException(message: String) : Exception(message)

/**
 * Pixiv 网页公开 JSON 的解析器。
 *
 * 只解析匿名访问可见的字段，不登录、不伪造 Token，也不依赖 App API 的私有客户端密钥。
 */
object PixivParser {
    private val cropSegment = Regex("^https://i\\.pximg\\.net/c/[^/]+/(.+)$")
    private val profileSize = Regex("_(?:50|100|170)\\.(png|jpg|jpeg|webp)(\\?.*)?$", RegexOption.IGNORE_CASE)
    private val breakTag = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
    private val paragraphEnd = Regex("</p\\s*>", RegexOption.IGNORE_CASE)
    private val anyTag = Regex("<[^>]+>")
    private val blankLines = Regex("\\n{3,}")

    fun parseRanking(raw: String, mode: RankingMode, requestedPage: Int = 1): RankingPage {
        val root = parseObject(raw, "排行榜")
        val contents = root["contents"] as? JsonArray
            ?: throw PixivDataException("排行榜响应缺少 contents")
        val works = contents.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            parseRankingItem(item)
        }
        val page = root.int("page", requestedPage).takeIf { it > 0 } ?: requestedPage
        val total = root.int("rank_total", 0)
        val next = root.string("next")
        val hasMore = works.isNotEmpty() && (
            next.isNotBlank() ||
                (total > 0 && page * 50 < total) ||
                (total <= 0 && contents.size >= 50)
            )
        return RankingPage(mode = mode, works = works, page = page, hasMore = hasMore, rankTotal = total)
    }

    fun parseSearch(raw: String, requestedPage: Int = 1): SearchPage {
        val root = parseObject(raw, "搜索")
        ensureNoError(root, "搜索")
        val body = root["body"] as? JsonObject ?: throw PixivDataException("搜索响应缺少 body")
        val container = (body["illustManga"] as? JsonObject)
            ?: (body["manga"] as? JsonObject)
            ?: throw PixivDataException("搜索响应缺少作品列表")
        val data = container["data"] as? JsonArray ?: JsonArray(emptyList())
        val works = data.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            parseListArtwork(item)
        }
        val total = container.int("total", 0)
        val lastPage = container.int("lastPage", 0)
        val page = requestedPage.coerceAtLeast(1)
        val hasMore = works.isNotEmpty() && (page < lastPage || (lastPage == 0 && page * 60 < total))
        return SearchPage(works = works, total = total, page = page, hasMore = hasMore)
    }

    fun parseIllustDetail(raw: String): IllustPayload {
        val root = parseObject(raw, "作品详情")
        ensureNoError(root, "作品详情")
        val body = root["body"] as? JsonObject ?: throw PixivDataException("详情响应缺少 body")
        val urls = body["urls"] as? JsonObject
        val userIllusts = body["userIllusts"] as? JsonObject
        val authorWorks = userIllusts?.values?.mapNotNull { element ->
            (element as? JsonObject)?.let(::parseListArtwork)
        }.orEmpty()
        val avatar = authorWorks.firstOrNull { it.authorAvatar.isNotBlank() }?.authorAvatar.orEmpty()
        val tagArray = ((body["tags"] as? JsonObject)?.get("tags") as? JsonArray) ?: JsonArray(emptyList())
        val tags = tagArray.mapNotNull { element ->
            ((element as? JsonObject)?.string("tag"))?.takeIf { it.isNotBlank() }
        }
        val summary = ArtworkSummary(
            id = body.long("illustId"),
            title = body.string("illustTitle").ifBlank { "无题" },
            authorId = body.long("userId"),
            authorName = body.string("userName"),
            authorAvatar = avatar,
            coverUrl = upgradeThumbUrl(urls?.string("small").orEmpty().ifBlank { urls?.string("regular").orEmpty() }),
            pageCount = body.int("pageCount", 1).coerceAtLeast(1),
            illustType = body.int("illustType", 0),
            xRestrict = body.int("xRestrict", 0),
            width = body.int("width", 0),
            height = body.int("height", 0),
            tags = tags,
            description = cleanHtml(body.string("description")),
            createDate = body.string("createDate"),
            bookmarkCount = body.long("bookmarkCount", 0),
            likeCount = body.long("likeCount", 0),
            viewCount = body.long("viewCount", 0),
            aiType = body.int("aiType", 0),
        )
        if (summary.id <= 0L) throw PixivDataException("作品 ID 无效")
        return IllustPayload(summary, authorWorks)
    }

    fun parsePages(raw: String): List<ArtworkPage> {
        val root = parseObject(raw, "作品分页")
        ensureNoError(root, "作品分页")
        val array = root["body"] as? JsonArray ?: throw PixivDataException("分页响应缺少 body")
        return array.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val urls = item["urls"] as? JsonObject ?: return@mapNotNull null
            val page = ArtworkPage(
                smallUrl = urls.string("small"),
                regularUrl = urls.string("regular"),
                originalUrl = urls.string("original"),
                width = item.int("width", 0),
                height = item.int("height", 0),
            )
            if (page.regularUrl.isBlank() && page.originalUrl.isBlank() && page.smallUrl.isBlank()) {
                null
            } else {
                page
            }
        }
    }

    fun parseProbe(raw: String): Boolean {
        val root = runCatching { parseObject(raw, "连通性探测") }.getOrNull() ?: return false
        return (root["contents"] as? JsonArray)?.isNotEmpty() == true
    }

    fun upgradeThumbUrl(url: String): String {
        if (url.isBlank()) return ""
        if (!url.startsWith("https://i.pximg.net/c/")) return url
        return cropSegment.replace(url) { match ->
            "https://i.pximg.net/c/540x540_70/" + match.groupValues[1]
        }
    }

    fun upgradeAvatarUrl(url: String): String {
        if (url.isBlank()) return ""
        return profileSize.replace(url) { match ->
            val ext = match.groupValues[1]
            val suffix = match.groupValues[2]
            "_170.$ext$suffix"
        }
    }

    fun cleanHtml(input: String): String {
        if (input.isBlank()) return ""
        var text = input
        text = breakTag.replace(text, "\n")
        text = paragraphEnd.replace(text, "\n")
        text = anyTag.replace(text, "")
        text = text.replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#039;", "'")
            .replace("&amp;", "&")
        return blankLines.replace(text, "\n\n").trim()
    }

    private fun parseRankingItem(item: JsonObject): ArtworkSummary? {
        val id = item.long("illust_id", 0L)
        if (id <= 0L) return null
        val content = item["illust_content_type"] as? JsonObject
        val sexual = content?.int("sexual", 0) ?: item.int("xRestrict", 0)
        return ArtworkSummary(
            id = id,
            title = item.string("title").ifBlank { "无题" },
            authorId = item.long("user_id", 0L),
            authorName = item.string("user_name"),
            authorAvatar = upgradeAvatarUrl(item.string("profile_img")),
            coverUrl = upgradeThumbUrl(item.string("url")),
            pageCount = item.int("illust_page_count", 1).coerceAtLeast(1),
            illustType = item.int("illust_type", 0),
            xRestrict = sexual,
            width = item.int("width", 0),
            height = item.int("height", 0),
            tags = item.stringList("tags"),
            likeCount = item.long("rating_count", 0L),
            viewCount = item.long("view_count", 0L),
            rank = item.intOrNull("rank"),
        )
    }

    private fun parseListArtwork(item: JsonObject): ArtworkSummary? {
        val id = item.string("id").toLongOrNull() ?: item.long("id", 0L)
        if (id <= 0L) return null
        return ArtworkSummary(
            id = id,
            title = item.string("title").ifBlank { "无题" },
            authorId = item.string("userId").toLongOrNull() ?: item.long("userId", 0L),
            authorName = item.string("userName"),
            authorAvatar = upgradeAvatarUrl(item.string("profileImageUrl")),
            coverUrl = upgradeThumbUrl(item.string("url")),
            pageCount = item.int("pageCount", 1).coerceAtLeast(1),
            illustType = item.int("illustType", 0),
            xRestrict = item.int("xRestrict", 0),
            width = item.int("width", 0),
            height = item.int("height", 0),
            tags = item.stringList("tags"),
            description = cleanHtml(item.string("description")),
            createDate = item.string("createDate"),
            aiType = item.int("aiType", 0),
        )
    }

    private fun parseObject(raw: String, label: String): JsonObject {
        if (raw.isBlank()) throw PixivDataException("$label 响应为空")
        return try {
            kotlinx.serialization.json.Json.parseToJsonElement(raw).jsonObject
        } catch (error: Exception) {
            throw PixivDataException("$label 响应不是有效的 JSON")
        }
    }

    private fun ensureNoError(root: JsonObject, label: String) {
        val flag = root["error"]
        if (flag is JsonPrimitive && flag.contentOrNull == "true") {
            val message = root.string("message").ifBlank { "接口返回错误" }
            throw PixivDataException("$label 失败：$message")
        }
    }

    private fun JsonObject.string(name: String): String {
        val element = this[name] ?: return ""
        if (element is JsonNull) return ""
        return (element as? JsonPrimitive)?.contentOrNull.orEmpty()
    }

    private fun JsonObject.long(name: String, fallback: Long = 0L): Long {
        val element = this[name] ?: return fallback
        if (element is JsonNull) return fallback
        val primitive = element as? JsonPrimitive ?: return fallback
        return primitive.contentOrNull?.trim()?.toLongOrNull() ?: fallback
    }

    private fun JsonObject.int(name: String, fallback: Int = 0): Int = long(name, fallback.toLong()).toInt()

    private fun JsonObject.intOrNull(name: String): Int? {
        val element = this[name] ?: return null
        if (element is JsonNull) return null
        return (element as? JsonPrimitive)?.contentOrNull?.trim()?.toIntOrNull()
    }

    private fun JsonObject.stringList(name: String): List<String> {
        val array = this[name] as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            (element as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        }
    }
}
