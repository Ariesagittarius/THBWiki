package cc.thbwiki.reader.data.special

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.settings.ContentRatingLevel

// =================================================================================================
// Special:ListFiles / Special:NewFiles (Site Media Gallery)
// =================================================================================================

enum class SpecialFileSortMode(
    val apiSort: String,
    val label: String
) {
    TIMESTAMP("timestamp", "最新上传"),
    NAME("name", "按名称索引")
}

/**
 * Curated MIME filter presets verified against live `thwiki.cc` `generator=allimages&gaimime=...`.
 */
enum class SpecialFileMimeFilter(
    val label: String,
    val apiMimeParam: String?
) {
    ALL("全部类型", null),
    ALL_IMAGES("全部图片", "image/jpeg|image/png|image/gif|image/webp|image/svg+xml"),
    PNG("PNG", "image/png"),
    JPEG("JPEG", "image/jpeg"),
    GIF("GIF", "image/gif"),
    SVG("SVG", "image/svg+xml"),
    AUDIO("音频", "audio/mpeg|audio/ogg|audio/flac|audio/midi|audio/wav")
}

@Immutable
data class SpecialFileListFilter(
    val sortMode: SpecialFileSortMode = SpecialFileSortMode.TIMESTAMP,
    val descending: Boolean = true,
    val prefix: String = "",
    val uploader: String = "",
    val mimeFilter: SpecialFileMimeFilter = SpecialFileMimeFilter.ALL
)

@Immutable
data class SpecialMediaFileItem(
    val pageId: Int,
    val canonicalTitle: String,
    val fileName: String,
    val url: String,
    val thumbUrl: String?,
    val mime: String,
    val mediaType: String,
    val width: Int?,
    val height: Int?,
    val sizeBytes: Long?,
    val user: String,
    val timestampIso: String,
    val comment: String = "",
    val contentRating: ContentRatingLevel = ContentRatingLevel.NONE
) {
    val isImage: Boolean
        get() = mime.startsWith("image/", ignoreCase = true) ||
            mediaType.equals("BITMAP", ignoreCase = true) ||
            mediaType.equals("DRAWING", ignoreCase = true)

    val isAudio: Boolean
        get() = mime.startsWith("audio/", ignoreCase = true) ||
            mediaType.equals("AUDIO", ignoreCase = true)

    val displayPreviewUrl: String
        get() = thumbUrl?.takeIf { it.isNotBlank() } ?: url
}

@Immutable
data class SpecialFileListPage(
    val items: List<SpecialMediaFileItem> = emptyList(),
    val nextContinue: String? = null
)

// =================================================================================================
// Special:NewPages (Community New Articles Feed)
// =================================================================================================

@Immutable
data class SpecialNewPagesFilter(
    val namespaceId: Int? = null,
    val excludeRedirects: Boolean = true,
    val creator: String = ""
)

@Immutable
data class SpecialNewPageItem(
    val rcId: Long,
    val pageId: Int,
    val revId: Long,
    val namespace: Int,
    val title: String,
    val user: String,
    val userId: Int,
    val timestampIso: String,
    val sizeBytes: Int,
    val comment: String,
    val parsedCommentHtml: String = "",
    val isRedirect: Boolean = false,
    val isBot: Boolean = false,
    val isAnon: Boolean = false,
    val tags: List<String> = emptyList()
)

@Immutable
data class SpecialNewPagesPage(
    val items: List<SpecialNewPageItem> = emptyList(),
    val nextContinue: String? = null
)

// =================================================================================================
// Special:CategoryTree (Hierarchical Knowledge Tree)
// =================================================================================================

@Immutable
data class CategoryTreeRootPreset(
    val categoryName: String,
    val label: String,
    val hint: String
)

/**
 * Verified real top-level categories on live `thwiki.cc` with rich navigable subtrees.
 * Verified via `action=query&titles=...&prop=categoryinfo` and `generator=categorymembers`.
 */
object ThbCategoryTreePresets {
    val DEFAULT_ROOT: String = "官方分类"

    val CURATED_ROOTS: List<CategoryTreeRootPreset> = listOf(
        CategoryTreeRootPreset("官方分类", "官方分类", "官方作品、角色、原曲、对话、攻略总纲"),
        CategoryTreeRootPreset("官方作品", "官方作品", "官方游戏、出版物、音乐、特典与周边"),
        CategoryTreeRootPreset("同人分类", "同人分类", "同人社团、专辑、同人志、歌词与二次角色"),
        CategoryTreeRootPreset("官方角色", "官方角色", "东方Project 官方登场角色分类"),
        CategoryTreeRootPreset("原曲", "官方原曲", "ZUN 作曲与官方原曲层级"),
        CategoryTreeRootPreset("系统维护", "全站总纲", "THBWiki 全站顶层分类体系"),
        CategoryTreeRootPreset("THBWiki", "THBWiki", "站点图像、模板图标与维基建设")
    )
}

@Immutable
data class CategoryTreeMemberInfo(
    val pageId: Int,
    val namespace: Int,
    val title: String,
    val displayName: String,
    val isSubcategory: Boolean,
    val subcatCount: Int = 0,
    val pageCount: Int = 0,
    val fileCount: Int = 0,
    val totalSize: Int = 0,
    val isHidden: Boolean = false
) {
    val normalizedKey: String
        get() = normalizeCategoryKey(displayName)
}

@Immutable
data class CategoryTreeChildrenPage(
    val parentCategoryName: String,
    val items: List<CategoryTreeMemberInfo> = emptyList(),
    val nextContinue: String? = null
)

/**
 * Immutable cached branch state for one category node in [SpecialCategoryTreeState].
 */
@Immutable
data class CategoryTreeBranchState(
    val children: List<CategoryTreeMemberInfo> = emptyList(),
    val nextContinue: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Flattened visible row emitted by [CategoryTreeFlattener.flatten] for `LazyColumn` rendering.
 */
@Immutable
data class VisibleCategoryTreeRow(
    val rowKey: String,
    val nodePathId: String,
    val member: CategoryTreeMemberInfo,
    val depth: Int,
    val isExpanded: Boolean,
    val isLoading: Boolean,
    val errorMessage: String?,
    val isCycleReference: Boolean,
    val hasMoreChildren: Boolean,
    val isLoadingMoreChildren: Boolean
)

fun normalizeCategoryName(raw: String): String {
    var cleaned = raw.trim().replace('_', ' ').trim()
    while (true) {
        cleaned = when {
            cleaned.startsWith("分类:") -> cleaned.removePrefix("分类:").trim()
            cleaned.startsWith("分類:") -> cleaned.removePrefix("分類:").trim()
            cleaned.startsWith("Category:", ignoreCase = true) -> cleaned.substring("Category:".length).trim()
            else -> return cleaned
        }
    }
}

fun normalizeCategoryKey(raw: String): String =
    normalizeCategoryName(raw).lowercase()

/**
 * Pure JVM-testable pre-order tree flattener with strict ancestor-path cycle detection.
 */
object CategoryTreeFlattener {
    const val MAX_EXPAND_DEPTH = 8

    fun isCycle(candidateCategoryName: String, ancestorKeys: Set<String>): Boolean =
        normalizeCategoryKey(candidateCategoryName) in ancestorKeys

    fun flatten(
        rootNode: CategoryTreeMemberInfo,
        expandedNodePathIds: Set<String>,
        branchesByCategoryKey: Map<String, CategoryTreeBranchState>,
        includePages: Boolean
    ): List<VisibleCategoryTreeRow> {
        val out = ArrayList<VisibleCategoryTreeRow>()
        val rootPathId = "root:${rootNode.normalizedKey}"
        appendNode(
            member = rootNode,
            nodePathId = rootPathId,
            depth = 0,
            ancestorKeys = setOf(rootNode.normalizedKey),
            expandedNodePathIds = expandedNodePathIds,
            branchesByCategoryKey = branchesByCategoryKey,
            includePages = includePages,
            out = out
        )
        return out
    }

    private fun appendNode(
        member: CategoryTreeMemberInfo,
        nodePathId: String,
        depth: Int,
        ancestorKeys: Set<String>,
        expandedNodePathIds: Set<String>,
        branchesByCategoryKey: Map<String, CategoryTreeBranchState>,
        includePages: Boolean,
        out: MutableList<VisibleCategoryTreeRow>
    ) {
        val catKey = member.normalizedKey
        val branch = if (member.isSubcategory) branchesByCategoryKey[catKey] else null
        val isExpanded = member.isSubcategory && nodePathId in expandedNodePathIds && depth < MAX_EXPAND_DEPTH

        out += VisibleCategoryTreeRow(
            rowKey = "node|$nodePathId",
            nodePathId = nodePathId,
            member = member,
            depth = depth,
            isExpanded = isExpanded,
            isLoading = isExpanded && branch?.isLoading == true && branch.children.isEmpty(),
            errorMessage = if (isExpanded) branch?.errorMessage else null,
            isCycleReference = false,
            hasMoreChildren = isExpanded && !branch?.nextContinue.isNullOrBlank(),
            isLoadingMoreChildren = isExpanded && branch?.isLoadingMore == true
        )

        if (!isExpanded || branch == null) return

        val visibleChildren = if (includePages) {
            branch.children
        } else {
            branch.children.filter { it.isSubcategory }
        }

        for (child in visibleChildren) {
            val childPathId = "$nodePathId/${if (child.isSubcategory) "c" else "p"}:${child.normalizedKey}:${child.pageId}"
            if (child.isSubcategory && isCycle(child.displayName, ancestorKeys)) {
                out += VisibleCategoryTreeRow(
                    rowKey = "cycle|$childPathId",
                    nodePathId = childPathId,
                    member = child,
                    depth = depth + 1,
                    isExpanded = false,
                    isLoading = false,
                    errorMessage = null,
                    isCycleReference = true,
                    hasMoreChildren = false,
                    isLoadingMoreChildren = false
                )
                continue
            }

            if (child.isSubcategory) {
                appendNode(
                    member = child,
                    nodePathId = childPathId,
                    depth = depth + 1,
                    ancestorKeys = ancestorKeys + child.normalizedKey,
                    expandedNodePathIds = expandedNodePathIds,
                    branchesByCategoryKey = branchesByCategoryKey,
                    includePages = includePages,
                    out = out
                )
            } else {
                out += VisibleCategoryTreeRow(
                    rowKey = "page|$childPathId",
                    nodePathId = childPathId,
                    member = child,
                    depth = depth + 1,
                    isExpanded = false,
                    isLoading = false,
                    errorMessage = null,
                    isCycleReference = false,
                    hasMoreChildren = false,
                    isLoadingMoreChildren = false
                )
            }
        }
    }
}
