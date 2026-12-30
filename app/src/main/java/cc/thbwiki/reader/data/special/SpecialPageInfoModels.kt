package cc.thbwiki.reader.data.special

import androidx.compose.runtime.Immutable
import java.util.Locale

@Immutable
data class PageProtectionEntry(
    val type: String,
    val level: String,
    val expiry: String,
    val isCascading: Boolean = false
) {
    val localizedType: String
        get() = when (type.lowercase(Locale.ROOT)) {
            "edit" -> "编辑"
            "move" -> "移动"
            "create" -> "创建"
            "upload" -> "上传"
            else -> type
        }

    val localizedLevel: String
        get() = when (level.lowercase(Locale.ROOT)) {
            "autoconfirmed" -> "自动确认"
            "sysop" -> "管理员"
            "edit-mainpage" -> "首页保护"
            "bureaucrat" -> "行政员"
            else -> level
        }

    val localizedExpiry: String
        get() = when {
            expiry.equals("infinity", ignoreCase = true) ||
                expiry.equals("infinite", ignoreCase = true) ||
                expiry.equals("indefinite", ignoreCase = true) -> "无限期"
            expiry.isBlank() -> "未指定"
            else -> expiry
        }
}

@Immutable
data class PageInfoData(
    // 1. 基础档案
    val title: String,
    val displayTitle: String = title,
    val pageId: Int = 0,
    val namespace: Int = 0,
    val contentModel: String = "wikitext",
    val pageLanguage: String = "zh",
    val pageLanguageDir: String = "ltr",
    val lengthBytes: Int = 0,
    val canonicalUrl: String = "",
    val talkPageId: Int? = null,
    val isRedirect: Boolean = false,
    val redirectTarget: String? = null,
    val isDisambiguation: Boolean = false,
    val description: String = "",
    val pageImageName: String? = null,

    // 2. 修订与创建
    val creatorName: String = "",
    val creatorUserId: Int = 0,
    val createdAtIso: String = "",
    val firstRevId: Long = 0L,
    val lastEditorName: String = "",
    val lastEditorUserId: Int = 0,
    val lastEditedAtIso: String = "",
    val lastRevId: Long = 0L,
    val lastEditComment: String = "",
    val touchedAtIso: String = "",
    val contributorSample: List<String> = emptyList(),
    val hasMoreContributors: Boolean = false,

    // 3. 保护与关联状态
    val protections: List<PageProtectionEntry> = emptyList(),
    val restrictionTypes: List<String> = emptyList(),
    val isWatched: Boolean = false,
    val watchersCount: Int? = null,
    val visitingWatchersCount: Int? = null,
    val categories: List<String> = emptyList(),
    val hiddenCategories: List<String> = emptyList(),
    val redirectCount: Int = 0,
    val hasMoreRedirects: Boolean = false,
    val linksHereCount: Int = 0,
    val hasMoreLinksHere: Boolean = false,
    val templatesCount: Int = 0,
    val hasMoreTemplates: Boolean = false,
    val outgoingLinksCount: Int = 0,
    val hasMoreOutgoingLinks: Boolean = false,
    val transcludedInCount: Int = 0,
    val hasMoreTranscludedIn: Boolean = false,

    // 4. 索引与技术属性
    val isNoIndex: Boolean = false,
    val isNoToc: Boolean = false,
    val defaultSort: String? = null,
    val smwSemanticActive: Boolean = false,
    val tableMappingSchemes: List<String> = emptyList(),
    val extraPageProps: List<Pair<String, String>> = emptyList()
) {
    val localizedContentModel: String
        get() = when (contentModel.lowercase(Locale.ROOT)) {
            "wikitext" -> "Wikitext"
            "scribunto" -> "Lua 模块"
            "css", "sanitized-css" -> "CSS"
            "javascript" -> "JavaScript"
            "json" -> "JSON"
            "flow-board" -> "Flow 讨论板"
            else -> contentModel
        }

    val indexingPolicyLabel: String
        get() = if (isNoIndex) "禁止索引" else "允许索引"

    val formattedLength: String
        get() = QueryPageMetricFormatter.formatByteMetric(lengthBytes.toLong().coerceAtLeast(0L))
}
