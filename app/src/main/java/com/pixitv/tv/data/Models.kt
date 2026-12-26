package com.pixitv.tv.data

import kotlinx.serialization.Serializable

/**
 * 列表、详情、收藏与历史共用的作品摘要。
 *
 * 字段全部带默认值：Pixiv 的网页接口偶尔会省略非核心字段，缺少它们不应该让整页失败。
 */
@Serializable
data class ArtworkSummary(
    val id: Long,
    val title: String,
    val authorId: Long = 0L,
    val authorName: String = "",
    val authorAvatar: String = "",
    val coverUrl: String = "",
    val pageCount: Int = 1,
    val illustType: Int = 0,
    val xRestrict: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val tags: List<String> = emptyList(),
    val description: String = "",
    val createDate: String = "",
    val bookmarkCount: Long = 0L,
    val likeCount: Long = 0L,
    val viewCount: Long = 0L,
    val rank: Int? = null,
    val aiType: Int = 0,
) {
    val isManga: Boolean get() = illustType == 1
    val isUgoira: Boolean get() = illustType == 2
}

@Serializable
data class ArtworkPage(
    val smallUrl: String = "",
    val regularUrl: String = "",
    val originalUrl: String = "",
    val width: Int = 0,
    val height: Int = 0,
) {
    /** 查看器里按“高清原图”设置选择地址。 */
    fun bestUrl(original: Boolean): String {
        if (original) {
            originalUrl.takeIf { it.isNotBlank() }?.let { return it }
        }
        return regularUrl.takeIf { it.isNotBlank() }
            ?: originalUrl.takeIf { it.isNotBlank() }
            ?: smallUrl
    }
}

@Serializable
data class IllustPayload(
    val summary: ArtworkSummary,
    val authorWorks: List<ArtworkSummary> = emptyList(),
)

data class RankingPage(
    val mode: RankingMode,
    val works: List<ArtworkSummary>,
    val page: Int,
    val hasMore: Boolean,
    val rankTotal: Int = 0,
)

enum class RankingMode(
    val apiValue: String,
    val title: String,
    val shortTitle: String,
    val subtitle: String,
) {
    DAILY("daily", "今日热门", "日榜", "每天更新 · 此刻正在流行"),
    WEEKLY("weekly", "本周人气", "周榜", "一周佳作 · 经得起回看"),
    MONTHLY("monthly", "本月精选", "月榜", "整月沉淀 · 值得慢慢欣赏"),
    ROOKIE("rookie", "新人推荐", "新人", "初来乍到 · 发现下一颗新星"),
}

enum class SearchOrder(val apiValue: String, val label: String) {
    LATEST("date_d", "最新"),
    POPULAR("popular_d", "热门"),
}

data class SearchPage(
    val works: List<ArtworkSummary>,
    val total: Int,
    val page: Int,
    val hasMore: Boolean,
)

data class Loaded<T>(
    val value: T,
    val fromCache: Boolean = false,
)

data class ConnectionReport(
    val reachable: Boolean,
    val route: String,
    val elapsedMs: Long,
    val message: String,
)
