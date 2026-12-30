package cc.thbwiki.reader.data.special

import androidx.compose.runtime.Immutable

/**
 * Relationship kinds reported by `特殊:链入页面` (`Special:WhatLinksHere`).
 */
enum class BacklinkRelationKind(val label: String) {
    LINK("链入"),
    EMBED("嵌入"),
    IMAGE_USAGE("文件使用"),
    REDIRECT("重定向")
}

/**
 * Secondary backlink pointing through a redirect page (`blredirect=1` -> `redirlinks`).
 */
@Immutable
data class RedirectChildLink(
    val pageId: Int,
    val namespace: Int,
    val title: String
)

/**
 * Unified row for `特殊:链入页面`, coalescing `backlinks`, `embeddedin`, and `imageusage` hits
 * for the same source page into one item with all matching relation badges.
 */
@Immutable
data class WhatLinksHereItem(
    val pageId: Int,
    val namespace: Int,
    val title: String,
    val relations: Set<BacklinkRelationKind>,
    val isRedirect: Boolean = false,
    val redirectLinks: List<RedirectChildLink> = emptyList()
)

@Immutable
data class WhatLinksHereFilter(
    val targetTitle: String,
    val namespaceId: Int? = null,
    val includeLinks: Boolean = true,
    val includeTransclusions: Boolean = true,
    val includeImageUsage: Boolean = true,
    val includeRedirects: Boolean = true
)

/**
 * Independent continuation cursors for the 3 MediaWiki query lists backing WhatLinksHere.
 * A null token after the initial page means that specific list is exhausted and will not re-run.
 */
@Immutable
data class WhatLinksHereCursor(
    val blContinue: String? = null,
    val eiContinue: String? = null,
    val iuContinue: String? = null
) {
    val hasMore: Boolean
        get() = !blContinue.isNullOrBlank() || !eiContinue.isNullOrBlank() || !iuContinue.isNullOrBlank()
}

@Immutable
data class WhatLinksHerePage(
    val targetTitle: String,
    val items: List<WhatLinksHereItem> = emptyList(),
    val nextCursor: WhatLinksHereCursor? = null,
    val isTargetFileNamespace: Boolean = false
)

/**
 * Redirect filter options supported by MediaWiki `allpages` (`apfilterredir` / `gapfilterredir`).
 */
enum class AllPagesRedirectFilter(val apiValue: String, val label: String) {
    ALL("all", "含重定向"),
    NON_REDIRECTS("nonredirects", "隐藏重定向"),
    REDIRECTS_ONLY("redirects", "仅重定向")
}

/**
 * Page index row shared by `特殊:前缀索引` and `特殊:所有页面`.
 */
@Immutable
data class SpecialPageIndexItem(
    val pageId: Int,
    val namespace: Int,
    val title: String,
    val isRedirect: Boolean = false,
    val lengthBytes: Int? = null,
    val touchedIso: String = ""
)

@Immutable
data class SpecialPageIndexPage(
    val items: List<SpecialPageIndexItem> = emptyList(),
    val nextContinue: String? = null
)

/**
 * Category directory row for `特殊:分类` (`list=allcategories&acprop=size|hidden`).
 */
@Immutable
data class SpecialCategoryItem(
    val name: String,
    val totalSize: Int,
    val pageCount: Int,
    val subcatCount: Int,
    val fileCount: Int,
    val isHidden: Boolean = false
) {
    val fullTitle: String
        get() = "分类:$name"
}

@Immutable
data class SpecialCategoriesPage(
    val items: List<SpecialCategoryItem> = emptyList(),
    val nextContinue: String? = null
)
