package com.pixitv.tv.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * HibiAPI 公共实例（https://hibiapi.getloli.com）的 Pixiv 镜像响应解析。
 *
 * 镜像实现的是 Pixiv App API 形状：排行/搜索返回 { illusts, next_url }，
 * 详情返回 { illust }，详情里的 meta_pages 同时给出多页图片。
 */
object HibiParser {
    const val PAGE_SIZE = 30

    fun rankingModeApiValue(mode: RankingMode): String = when (mode) {
        RankingMode.DAILY -> "day"
        RankingMode.WEEKLY -> "week"
        RankingMode.MONTHLY -> "month"
        RankingMode.ROOKIE -> "week_rookie"
    }

    fun parseRanking(raw: String, mode: RankingMode, requestedPage: Int, pageSize: Int = PAGE_SIZE): RankingPage {
        val root = parseObject(raw, "HibiAPI 排行")
        val works = (root["illusts"] as? JsonArray)?.mapIndexedNotNull { index, element ->
            (element as? JsonObject)?.let { parseIllustObject(it, rank = (requestedPage - 1) * pageSize + index + 1) }
        }.orEmpty()
        if (works.isEmpty()) throw PixivDataException("HibiAPI 排行响应缺少 illusts")
        return RankingPage(
            mode = mode,
            works = works,
            page = requestedPage,
            hasMore = root.string("next_url").isNotBlank(),
            rankTotal = 0,
        )
    }

    fun parseSearch(raw: String, requestedPage: Int, pageSize: Int = PAGE_SIZE): SearchPage {
        val root = parseObject(raw, "HibiAPI 搜索")
        val works = (root["illusts"] as? JsonArray)?.mapNotNull { element ->
            (element as? JsonObject)?.let { parseIllustObject(it) }
        }.orEmpty()
        val next = root.string("next_url").isNotBlank()
        return SearchPage(
            works = works,
            total = 0,
            page = requestedPage,
            hasMore = next || works.size >= pageSize,
        )
    }

    fun parseIllust(raw: String): IllustPayload {
        val root = parseObject(raw, "HibiAPI 详情")
        val work = (root["illust"] as? JsonObject) ?: root
        val summary = parseIllustObject(work) ?: throw PixivDataException("HibiAPI 详情缺少有效作品")
        return IllustPayload(summary, authorWorks = emptyList())
    }

    /**
     * 解析 App API 的插画列表响应（我的收藏 / 关注新作等）：`illusts[]` + `next_url`。
     * App API 与 HibiAPI 的插画对象字段形状一致，复用同一套映射。
     */
    fun parseAppIllustPage(raw: String): Pair<List<ArtworkSummary>, String?> {
        val root = parseObject(raw, "Pixiv App API")
        val works = (root["illusts"] as? JsonArray)?.mapNotNull { element ->
            (element as? JsonObject)?.let { parseIllustObject(it) }
        }.orEmpty()
        val next = root.string("next_url").takeIf { it.isNotBlank() }
        return works to next
    }

    fun parsePages(raw: String): List<ArtworkPage> {
        val root = parseObject(raw, "HibiAPI 分页")
        val work = (root["illust"] as? JsonObject) ?: root
        return pagesOf(work)
    }

    private fun parseIllustObject(work: JsonObject, rank: Int? = null): ArtworkSummary? {
        val id = work.long("id")
        if (id <= 0L) return null
        val user = work["user"] as? JsonObject
        val imageUrls = work["image_urls"] as? JsonObject
        val avatar = (user?.get("profile_image_urls") as? JsonObject)?.string("medium").orEmpty()
        val tags = (work["tags"] as? JsonArray)?.mapNotNull { element ->
            ((element as? JsonObject)?.string("name"))?.takeIf { it.isNotBlank() }
        }.orEmpty()
        val type = work.string("type").lowercase()
        val illustType = when {
            type == "manga" || type == "novel" -> 1
            type == "ugoira" -> 2
            else -> 0
        }
        return ArtworkSummary(
            id = id,
            title = work.string("title").ifBlank { "无题" },
            authorId = user?.long("id") ?: 0L,
            authorName = user?.string("name").orEmpty(),
            authorAvatar = PixivParser.upgradeAvatarUrl(avatar),
            coverUrl = PixivParser.upgradeThumbUrl(imageUrls?.string("medium").orEmpty()),
            pageCount = work.int("page_count").coerceAtLeast(1),
            illustType = illustType,
            xRestrict = work.int("x_restrict"),
            width = work.int("width"),
            height = work.int("height"),
            tags = tags,
            description = PixivParser.cleanHtml(work.string("caption")),
            createDate = work.string("create_date"),
            bookmarkCount = work.long("total_bookmarks"),
            likeCount = 0L,
            viewCount = work.long("total_view"),
            rank = rank,
            aiType = work.int("illust_ai_type"),
        )
    }

    private fun pagesOf(work: JsonObject): List<ArtworkPage> {
        val metaPages = work["meta_pages"] as? JsonArray
        val fromPages = metaPages?.mapNotNull { element ->
            val urls = (element as? JsonObject)?.get("image_urls") as? JsonObject ?: return@mapNotNull null
            val large = urls.string("large").ifBlank { urls.string("medium") }
            val original = urls.string("original").ifBlank { large }
            if (large.isBlank() && original.isBlank()) null
            else ArtworkPage(
                smallUrl = urls.string("square_medium").ifBlank { urls.string("medium") },
                regularUrl = large,
                originalUrl = original,
                width = 0,
                height = 0,
            )
        }.orEmpty()
        if (fromPages.isNotEmpty()) return fromPages
        val imageUrls = work["image_urls"] as? JsonObject ?: return emptyList()
        val single = work["meta_single_page"] as? JsonObject
        val large = imageUrls.string("large").ifBlank { imageUrls.string("medium") }
        val original = single?.string("original_image_url").orEmpty().ifBlank { large }
        if (large.isBlank() && original.isBlank()) return emptyList()
        return listOf(
            ArtworkPage(
                smallUrl = imageUrls.string("square_medium").ifBlank { imageUrls.string("medium") },
                regularUrl = large,
                originalUrl = original,
                width = work.int("width"),
                height = work.int("height"),
            ),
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

    private fun JsonObject.string(name: String): String {
        val element = this[name] ?: return ""
        if (element is JsonNull) return ""
        return (element as? JsonPrimitive)?.contentOrNull.orEmpty()
    }

    private fun JsonObject.long(name: String): Long {
        val element = this[name] ?: return 0L
        if (element is JsonNull) return 0L
        return (element as? JsonPrimitive)?.contentOrNull?.trim()?.toLongOrNull() ?: 0L
    }

    private fun JsonObject.int(name: String): Int = long(name).toInt()
}
