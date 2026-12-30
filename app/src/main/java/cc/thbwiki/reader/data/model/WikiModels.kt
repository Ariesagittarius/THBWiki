package cc.thbwiki.reader.data.model

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.settings.ContentRatingLevel
import kotlinx.serialization.Serializable

enum class WikiNamespace(val id: Int, val label: String) {
    MAIN(0, "词条"),
    FILE(6, "文件"),
    CATEGORY(14, "分类"),
    PROPERTY(102, "属性"),
    OMAKETXT(506, "附带文档"),
    DIALOGUE(508, "游戏对话"),
    LYRICS(512, "歌词"),
    OTHER(-1, "页面");

    companion object {
        fun fromId(id: Int): WikiNamespace = entries.firstOrNull { it.id == id } ?: OTHER
    }
}

@Immutable
data class WikiPageSummary(
    val pageId: Int = 0,
    val title: String,
    val displayTitle: String = title,
    val namespace: Int = 0,
    val description: String = "",
    val thumbnailUrl: String? = null,
    val originalImageUrl: String? = null,
    val thumbnailContentRating: ContentRatingLevel = ContentRatingLevel.NONE,
    val shortUrl: String? = null,
    val categories: List<String> = emptyList(),
    val hiddenCategories: List<String> = emptyList(),
    val revId: Long = 0L,
    val redirectedFrom: String? = null,
    val redirectFragment: String? = null
)

/**
 * Unified representation of a THBWiki link target (`Page`, `Page#Anchor`, `Page?k=v#Anchor`,
 * `?k=v`, or `#Anchor`) and canonical MediaWiki anchor/title normalization (supporting `%XX`
 * URL encoding and `.XX` MediaWiki dot-hex encoding).
 */
@Immutable
data class WikiTargetRef(
    val pageTitle: String,
    val fragment: String? = null,
    val queryParams: Map<String, String> = emptyMap()
) {
    val isSamePageAnchor: Boolean
        get() = pageTitle.isBlank() && queryParams.isEmpty() && !fragment.isNullOrBlank()

    val isSamePageQuery: Boolean
        get() = pageTitle.isBlank() && queryParams.isNotEmpty()

    val hasQueryParams: Boolean
        get() = queryParams.isNotEmpty()

    val normalizedPageTitle: String
        get() = normalizePageTitle(pageTitle)

    fun isSamePageAs(otherTitle: String): Boolean =
        isSamePageTitle(pageTitle, otherTitle)

    /**
     * Serializes this target back into the unified route string format while preserving
     * backward compatibility for parameterless targets (`Page`, `Page#Anchor`, `#Anchor`).
     */
    fun toRouteTarget(): String {
        val cleanTitle = pageTitle.trim()
        val sb = StringBuilder()
        if (cleanTitle.isNotEmpty()) {
            sb.append(
                if (queryParams.isNotEmpty() && cleanTitle.contains('?')) {
                    cleanTitle.replace("?", "%3F")
                } else {
                    cleanTitle
                }
            )
        }
        if (queryParams.isNotEmpty()) {
            sb.append('?')
            sb.append(WikiQueryParams.encodeQueryString(queryParams))
        }
        val cleanFrag = fragment?.trim().orEmpty()
        if (cleanFrag.isNotEmpty()) {
            sb.append('#')
            sb.append(cleanFrag)
        }
        return sb.toString()
    }

    companion object {
        private val DOT_HEX_REGEX = Regex("""\.([0-9A-Fa-f]{2})""")

        fun normalizePageTitle(raw: String): String =
            raw.trim().replace('_', ' ').replace(Regex("\\s+"), " ")

        fun isSamePageTitle(first: String, second: String): Boolean {
            val a = normalizePageTitle(first)
            val b = normalizePageTitle(second)
            return a.isNotBlank() && a.equals(b, ignoreCase = true)
        }

        fun parse(raw: String): WikiTargetRef {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return WikiTargetRef(pageTitle = "")

            val hashIdx = trimmed.indexOf('#')
            val beforeHash = if (hashIdx < 0) trimmed else trimmed.substring(0, hashIdx).trim()
            val frag = if (hashIdx < 0) null else trimmed.substring(hashIdx + 1).trim().takeIf { it.isNotEmpty() }

            val qIdx = beforeHash.indexOf('?')
            if (qIdx >= 0) {
                val rawPagePart = beforeHash.substring(0, qIdx).trim()
                val rawQuery = beforeHash.substring(qIdx + 1)
                if (WikiQueryParams.isLikelyQueryString(rawQuery)) {
                    val normalizedPathPart = rawPagePart.trimStart('/')
                    if (normalizedPathPart.equals("index.php", ignoreCase = true) ||
                        normalizedPathPart.endsWith("/index.php", ignoreCase = true)
                    ) {
                        val rawTitleParam = WikiQueryParams.extractRawQueryParam(rawQuery, "title").orEmpty()
                        val decodedTitle = decodePathTitle(rawTitleParam)
                        val customParams = WikiQueryParams.parseRawQuery(rawQuery, stripPageControlParams = true)
                        return WikiTargetRef(
                            pageTitle = decodedTitle,
                            fragment = frag,
                            queryParams = customParams
                        )
                    }
                    val restoredPageTitle = rawPagePart
                        .replace("%3F", "?", ignoreCase = true)
                        .trim()
                    val customParams = WikiQueryParams.parseRawQuery(rawQuery, stripPageControlParams = true)
                    return WikiTargetRef(
                        pageTitle = restoredPageTitle,
                        fragment = frag,
                        queryParams = customParams
                    )
                }
            }

            return WikiTargetRef(pageTitle = beforeHash, fragment = frag)
        }

        /**
         * Parses a site-relative internal THBWiki path+query+fragment (as returned by
         * `ThbWikiSiteConfig.extractInternalWikiHref`, e.g. `/展会同人志列表?e=C100#top` or
         * `/index.php?title=沙盒/网页游戏&start=1&x=2`) into a structured [WikiTargetRef],
         * preserving custom `#urlget` query parameters while stripping MediaWiki control params.
         *
         * Returns `null` for non-page paths (e.g. `/api.php`, blank titles).
         */
        fun parseInternalPath(
            internalPath: String,
            excludeSpecialAndFilePathStyle: Boolean = true
        ): WikiTargetRef? {
            val trimmed = internalPath.trim()
            if (trimmed.isEmpty()) return null

            val hashIdx = trimmed.indexOf('#')
            val beforeHash = if (hashIdx < 0) trimmed else trimmed.substring(0, hashIdx)
            val decodedFragment = if (hashIdx < 0) {
                null
            } else {
                trimmed.substring(hashIdx + 1)
                    .trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let(::decodeFragment)
                    ?.takeIf { it.isNotBlank() }
            }

            val qIdx = beforeHash.indexOf('?')
            val rawPath = (if (qIdx < 0) beforeHash else beforeHash.substring(0, qIdx)).trim()
            val rawQuery = if (qIdx < 0) null else beforeHash.substring(qIdx + 1)

            if (rawPath.startsWith("/api.php", ignoreCase = true) ||
                rawPath.equals("api.php", ignoreCase = true)
            ) {
                return null
            }

            val cleanPathNoSlash = rawPath.removePrefix("/").trim()
            val isIndexPhpOrRoot = cleanPathNoSlash.isEmpty() ||
                cleanPathNoSlash.equals("index.php", ignoreCase = true) ||
                cleanPathNoSlash.endsWith("/index.php", ignoreCase = true)

            val rawTitleParam = if (isIndexPhpOrRoot) {
                WikiQueryParams.extractRawQueryParam(rawQuery, "title")
            } else {
                null
            }

            if (rawTitleParam != null) {
                val decodedPage = normalizeOmakeAliases(decodePathTitle(rawTitleParam))
                if (decodedPage.isBlank()) return null
                if (excludeSpecialAndFilePathStyle && isExcludedFileOrUploadTarget(decodedPage)) {
                    return null
                }
                val isSpecialTarget = decodedPage.startsWith("特殊:") ||
                    decodedPage.startsWith("Special:", ignoreCase = true)
                val customParams = if (isSpecialTarget) {
                    parseSpecialPreservingQuery(rawQuery)
                } else {
                    WikiQueryParams.parseRawQuery(rawQuery, stripPageControlParams = true)
                }
                return WikiTargetRef(
                    pageTitle = decodedPage,
                    fragment = decodedFragment,
                    queryParams = customParams
                )
            }

            if (isIndexPhpOrRoot) {
                // Bare query on root without `title=` is not a valid page path
                return null
            }

            val decodedPage = normalizeOmakeAliases(decodePathTitle(cleanPathNoSlash))
            if (decodedPage.isBlank()) return null
            if (excludeSpecialAndFilePathStyle && isExcludedFileOrUploadTarget(decodedPage)) {
                return null
            }
            val isSpecialTarget = decodedPage.startsWith("特殊:") ||
                decodedPage.startsWith("Special:", ignoreCase = true)
            val customParams = if (isSpecialTarget) {
                parseSpecialPreservingQuery(rawQuery)
            } else {
                WikiQueryParams.parseRawQuery(rawQuery, stripPageControlParams = true)
            }
            return WikiTargetRef(
                pageTitle = decodedPage,
                fragment = decodedFragment,
                queryParams = customParams
            )
        }

        private fun parseSpecialPreservingQuery(rawQuery: String?): Map<String, String> {
            val all = WikiQueryParams.parseRawQuery(rawQuery, stripPageControlParams = false)
            if (all.isEmpty()) return emptyMap()
            val strippedForSpecial = setOf("title", "useskin", "uselang", "printable", "variant", "mobileaction")
            return all.filterKeys { it.lowercase() !in strippedForSpecial }
        }

        /**
         * Filters out `文件:`/`File:` media pages and `特殊:上传文件`/`Special:Upload` missing-cover
         * redlinks while preserving valid `特殊:`/`Special:` routes (e.g. `特殊:通知`, `特殊:最近更改`,
         * `特殊:用户贡献/...`, `特殊:链入页面/...`) so [SpecialPageRouter] can handle them.
         */
        private fun isExcludedFileOrUploadTarget(decodedPage: String): Boolean {
            return decodedPage.startsWith("文件:", ignoreCase = true) ||
                decodedPage.startsWith("File:", ignoreCase = true) ||
                decodedPage.startsWith("特殊:上传文件", ignoreCase = true) ||
                decodedPage.startsWith("Special:Upload", ignoreCase = true)
        }

        private fun decodePathTitle(raw: String): String =
            runCatching {
                java.net.URLDecoder.decode(raw, "UTF-8").replace('_', ' ').trim()
            }.getOrElse { raw.replace('_', ' ').trim() }

        private fun normalizeOmakeAliases(decoded: String): String = when {
            decoded.startsWith("omakezh:", ignoreCase = true) ->
                "附带文档:${decoded.substringAfter(':').trimStart('/')}"
            decoded.startsWith("omakeja:", ignoreCase = true) ->
                "附带文档:${decoded.substringAfter(':').trimStart('/')}"
            else -> decoded
        }

        fun decodeFragment(raw: String): String {
            val pctDecoded = runCatching {
                java.net.URLDecoder.decode(raw, "UTF-8")
            }.getOrDefault(raw)
            // MediaWiki legacy anchor encoding uses `.E7.AC.A6` instead of `%E7%AC%A6`
            val dotDecoded = if (DOT_HEX_REGEX.containsMatchIn(pctDecoded)) {
                val pctForm = DOT_HEX_REGEX.replace(pctDecoded) { "%${it.groupValues[1]}" }
                runCatching { java.net.URLDecoder.decode(pctForm, "UTF-8") }.getOrDefault(pctDecoded)
            } else {
                pctDecoded
            }
            return dotDecoded.trim()
        }

        fun normalizeAnchor(raw: String): String {
            return decodeFragment(raw)
                .replace('_', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
                .lowercase()
        }
    }
}

@Immutable
data class WikiSection(
    val index: String,
    val level: Int,
    val title: String,
    val number: String,
    val anchor: String,
    val htmlLevel: Int = level + 1,
    val titleSpans: List<WikiInlineSpan> = emptyList()
)

@Immutable
data class WikiFootnote(
    val id: String,
    val label: String,
    val text: String,
    val spans: List<WikiInlineSpan> = emptyList()
)

@Immutable
data class NavboxLink(
    val title: String,
    val targetPage: String,
    val isRedLink: Boolean = false,
    val isCurrentPage: Boolean = false
)

@Immutable
data class NavboxSection(
    val label: String = "",
    val labelTargetPage: String? = null,
    val collapsible: Boolean = false,
    val initiallyCollapsed: Boolean = false,
    val links: List<NavboxLink> = emptyList(),
    val children: List<NavboxSection> = emptyList()
)

@Immutable
data class NavboxGroup(
    val title: String,
    val links: List<NavboxLink>,
    val titleTargetPage: String? = null,
    val aboveSpans: List<WikiInlineSpan> = emptyList(),
    val belowSpans: List<WikiInlineSpan> = emptyList(),
    val sections: List<NavboxSection> = emptyList(),
    val totalLinkCount: Int = links.size,
    val initialExpanded: Boolean = false,
    val imageUrl: String? = null,
    val imageAlt: String = ""
)

@Immutable
data class SmwProperty(
    val key: String,
    val values: List<String>
)

@Immutable
data class FlowThreadComment(
    val id: String,
    val userId: Int,
    val username: String,
    val text: String,
    val timestamp: Long,
    val parentId: String,
    val likeCount: Int,
    val isPopular: Boolean = false
) {
    /**
     * Official THBWiki SocialProfile avatar URL (`avatar.thbwiki.cc`).
     * Automatically serves the user's custom avatar or falls back to THBWiki's default crest.
     */
    val avatarUrl: String
        get() = if (userId > 0) {
            "https://avatar.thbwiki.cc/thwikicc_wiki_${userId}_l.jpg"
        } else {
            "https://avatar.thbwiki.cc/default_l.jpg"
        }
}

@Immutable
data class SitewideFlowThreadComment(
    val id: String,
    val userId: Int,
    val username: String,
    val text: String,
    val timestamp: Long,
    val parentId: String,
    val likeCount: Int,
    val pageId: Int,
    val pageTitle: String
) {
    val isReply: Boolean get() = parentId.isNotBlank()

    val avatarUrl: String
        get() = if (userId > 0) {
            "https://avatar.thbwiki.cc/thwikicc_wiki_${userId}_l.jpg"
        } else {
            "https://avatar.thbwiki.cc/default_l.jpg"
        }
}

@Immutable
data class SitewideFlowThreadPage(
    val posts: List<SitewideFlowThreadComment>,
    val hasMore: Boolean,
    val nextOffset: Int
)

@Immutable
data class CommentThreadNode(
    val comment: FlowThreadComment,
    val depth: Int = 0,
    val replyToUsername: String? = null,
    val replies: List<CommentThreadNode> = emptyList(),
    val totalReplyCount: Int = 0
) {
    fun flattenReplies(): List<CommentThreadNode> {
        if (replies.isEmpty()) return emptyList()
        val out = mutableListOf<CommentThreadNode>()
        fun dfs(nodes: List<CommentThreadNode>) {
            for (n in nodes) {
                out.add(n)
                if (n.replies.isNotEmpty()) dfs(n.replies)
            }
        }
        dfs(replies)
        return out
    }
}

fun buildCommentThreads(
    comments: List<FlowThreadComment>,
    extraRepliesPool: List<FlowThreadComment> = emptyList()
): List<CommentThreadNode> {
    if (comments.isEmpty()) return emptyList()

    val primaryById = LinkedHashMap<String, FlowThreadComment>(comments.size)
    for (c in comments) {
        if (c.id.isNotBlank() && !primaryById.containsKey(c.id)) {
            primaryById[c.id] = c
        }
    }

    val allById = LinkedHashMap<String, FlowThreadComment>(primaryById.size + extraRepliesPool.size)
    allById.putAll(primaryById)
    for (c in extraRepliesPool) {
        if (c.id.isNotBlank() && !allById.containsKey(c.id)) {
            allById[c.id] = c
        }
    }

    val childrenMap = LinkedHashMap<String, MutableList<FlowThreadComment>>()
    val roots = mutableListOf<FlowThreadComment>()

    for (c in primaryById.values) {
        val pid = c.parentId
        if (pid.isBlank() || pid == c.id || !primaryById.containsKey(pid)) {
            roots.add(c)
        } else {
            childrenMap.getOrPut(pid) { mutableListOf() }.add(c)
        }
    }

    // Attach replies from extraRepliesPool (e.g. matching replies for popular top-level comments)
    if (extraRepliesPool.isNotEmpty()) {
        for (c in extraRepliesPool) {
            if (primaryById.containsKey(c.id)) continue
            val pid = c.parentId
            if (pid.isNotBlank() && pid != c.id && allById.containsKey(pid)) {
                childrenMap.getOrPut(pid) { mutableListOf() }.add(c)
            }
        }
    }

    val visited = HashSet<String>(allById.size)
    fun buildNode(comment: FlowThreadComment, depth: Int, parentUsername: String?): CommentThreadNode {
        visited.add(comment.id)
        val rawChildren = childrenMap[comment.id].orEmpty()
            .filter { it.id !in visited }
            .sortedBy { it.timestamp }
        val childNodes = rawChildren.map { child ->
            buildNode(child, depth + 1, comment.username)
        }
        val descendantCount = childNodes.sumOf { 1 + it.totalReplyCount }
        return CommentThreadNode(
            comment = comment,
            depth = depth,
            replyToUsername = if (depth >= 1) parentUsername else null,
            replies = childNodes,
            totalReplyCount = descendantCount
        )
    }

    return roots.mapNotNull { root ->
        if (root.id in visited) null else buildNode(root, 0, null)
    }
}

@Immutable
data class SearchResultItem(
    val pageId: Int,
    val title: String,
    val namespace: Int,
    val snippetHtml: String,
    val wordCount: Int,
    val timestamp: String,
    val description: String = "",
    val thumbnailUrl: String? = null,
    val thumbnailContentRating: ContentRatingLevel = ContentRatingLevel.NONE
)

@Immutable
data class RecentChangeItem(
    val title: String,
    val namespace: Int,
    val user: String,
    val comment: String,
    val timestamp: String,
    val diffBytes: Int
)

@Immutable
interface WikiInlineSpan {
    @Immutable
    data class Text(
        val text: String,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val strikethrough: Boolean = false,
        val code: Boolean = false,
        val large: Boolean = false,
        val small: Boolean = false,
        val superscript: Boolean = false,
        val subscript: Boolean = false,
        val colorHex: String? = null,
        val fontScale: Float = 1f,
        val backgroundColorHex: String? = null,
        val shadowColorHex: String? = null,
        val shadowBlurDp: Float = 0f
    ) : WikiInlineSpan

    @Immutable
    data class Link(
        val text: String,
        val targetPage: String,
        val isExternal: Boolean = false,
        val externalUrl: String? = null,
        val isRedLink: Boolean = false,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val strikethrough: Boolean = false,
        val fontScale: Float = 1f,
        val colorHex: String? = null,
        val shadowColorHex: String? = null,
        val shadowBlurDp: Float = 0f
    ) : WikiInlineSpan

    @Immutable
    data class Heimu(
        val id: String,
        val text: String,
        val hint: String = "你知道的太多了"
    ) : WikiInlineSpan

    @Immutable
    data class FootnoteRef(
        val label: String,
        val footnoteId: String
    ) : WikiInlineSpan

    @Immutable
    data class Ruby(
        val base: String,
        val annotation: String
    ) : WikiInlineSpan

    @Immutable
    enum class SourceCitationKind {
        VERIFIED,
        DUBIOUS,
        FANWORK
    }

    /**
     * Dedicated structure for THBWiki source-annotated text ranges
     * (`模板:Fact` / `模板:NoFact` / `模板:二设代表作品`).
     */
    @Immutable
    data class SourceScope(
        val children: List<WikiInlineSpan>,
        val sourceHint: String = "",
        val kind: SourceCitationKind = SourceCitationKind.VERIFIED
    ) : WikiInlineSpan

    /**
     * Individual entry inside a THBWiki inline source citation badge
     * (e.g. each link in `[铃奈庵、口授、茨歌仙]`).
     */
    @Immutable
    data class SourceCitationItem(
        val label: String,
        val targetPage: String? = null,
        val externalUrl: String? = null,
        val isRedLink: Boolean = false
    )

    /**
     * Dedicated structure for THBWiki inline source citation badges
     * (`模板:Fact` / `模板:NoFact` / `模板:二设代表作品`).
     */
    @Immutable
    data class SourceBadge(
        val label: String,
        val targetPage: String? = null,
        val externalUrl: String? = null,
        val isRedLink: Boolean = false,
        val items: List<SourceCitationItem> = emptyList(),
        val kind: SourceCitationKind = SourceCitationKind.VERIFIED
    ) : WikiInlineSpan {
        val resolvedItems: List<SourceCitationItem>
            get() = if (items.isNotEmpty()) items else listOf(
                SourceCitationItem(label, targetPage, externalUrl, isRedLink)
            )
    }

    /**
     * Keyboard keycap inline element (`<kbd class="keyboard-key">` / `模板:键盘按钮`).
     */
    @Immutable
    data class KeyCap(
        val text: String
    ) : WikiInlineSpan

    /**
     * Inline math formula from SimpleMathJax (`<span class="smj-container">`).
     */
    @Immutable
    data class MathFormula(
        val latex: String,
        val displayText: String
    ) : WikiInlineSpan

    /**
     * Floating tooltip span (`模板:H:title`, `<span title="..." style="border-bottom:1px dotted">...</span>`).
     */
    @Immutable
    data class Tooltip(
        val text: String,
        val hint: String
    ) : WikiInlineSpan

    /**
     * Native inline image span (small icons, pixel sprites, or images flowing inline with text).
     */
    @Immutable
    data class InlineImage(
        val url: String,
        val fullUrl: String,
        val alt: String = "",
        val widthPx: Int? = null,
        val heightPx: Int? = null,
        val linkTarget: String? = null,
        val contentRating: ContentRatingLevel = ContentRatingLevel.NONE
    ) : WikiInlineSpan

    /**
     * Dedicated inline semantic node for THBWiki `thcsearchlinks` / `.template-search-link`
     * actions ("搜索相似同人曲" on album track titles, "流通检索" on credits/original tracks/prose).
     */
    @Immutable
    data class SearchAction(
        val url: String,
        val label: String,
        val isSimilarTrack: Boolean = false
    ) : WikiInlineSpan
}

@Immutable
data class PagerLink(
    val title: String,
    val targetPage: String
)

@Immutable
data class DefinitionListItem(
    val termSpans: List<WikiInlineSpan> = emptyList(),
    val descriptionSpans: List<WikiInlineSpan> = emptyList(),
    val descriptionBlocks: List<WikiBlock> = emptyList()
)

@Immutable
data class FootnoteBacklink(
    val label: String,
    val anchorId: String
)

@Immutable
data class ListItemNode(
    val spans: List<WikiInlineSpan>,
    val children: List<ListItemNode> = emptyList(),
    val childrenOrdered: Boolean = false,
    val noteId: String? = null,
    val backlinks: List<FootnoteBacklink> = emptyList()
)

@Immutable
data class GalleryImage(
    val thumbnailUrl: String,
    val fullUrl: String,
    val caption: String = "",
    val widthPx: Int? = null,
    val heightPx: Int? = null,
    val contentRating: ContentRatingLevel = ContentRatingLevel.NONE
)

@Immutable
enum class InfoboxGroupTone {
    ACTIVE,
    HISTORICAL,
    NEUTRAL
}

@Immutable
enum class InfoboxEndpointKind {
    URL,
    EMAIL
}

@Immutable
data class InfoboxSubGroup(
    val title: String,
    val tone: InfoboxGroupTone = InfoboxGroupTone.NEUTRAL,
    val items: List<List<WikiInlineSpan>>
)

@Immutable
data class InfoboxEndpoint(
    val label: String = "",
    val target: String,
    val kind: InfoboxEndpointKind = InfoboxEndpointKind.URL
)

@Immutable
data class InfoboxNestedEntry(
    val key: String,
    val valueSpans: List<WikiInlineSpan> = emptyList(),
    val endpoints: List<InfoboxEndpoint> = emptyList(),
    val trailingSpans: List<WikiInlineSpan> = emptyList()
)

@Immutable
sealed interface InfoboxCellContent {
    @Immutable
    data class Rich(
        val spans: List<WikiInlineSpan>
    ) : InfoboxCellContent

    @Immutable
    data class GroupedSections(
        val groups: List<InfoboxSubGroup>
    ) : InfoboxCellContent

    @Immutable
    data class EndpointChips(
        val endpoints: List<InfoboxEndpoint>,
        val trailingSpans: List<WikiInlineSpan> = emptyList()
    ) : InfoboxCellContent

    @Immutable
    data class NestedKeyValues(
        val entries: List<InfoboxNestedEntry>
    ) : InfoboxCellContent
}

@Immutable
data class InfoboxRow(
    val label: String,
    val valueSpans: List<WikiInlineSpan> = emptyList(),
    val isSectionHeader: Boolean = false,
    val valueBlocks: List<WikiBlock> = emptyList(),
    val content: InfoboxCellContent = InfoboxCellContent.Rich(valueSpans)
)

@Immutable
data class VolumeSpecItem(
    val label: String,
    val value: String
)

@Immutable
data class VolumePubRow(
    val label: String,
    val primarySpans: List<WikiInlineSpan>,
    val dateText: String = "",
    val priceSpans: List<WikiInlineSpan> = emptyList(),
    val isSubHeader: Boolean = false,
    val subHeaderSpans: List<WikiInlineSpan> = emptyList()
)

@Immutable
data class VolumeInfoEntry(
    val title: String,
    val shortTabLabel: String,
    val coverImage: GalleryImage? = null,
    val specs: List<VolumeSpecItem> = emptyList(),
    val rows: List<VolumePubRow> = emptyList()
)

@Immutable
data class TableCell(
    val images: List<GalleryImage> = emptyList(),
    val spans: List<WikiInlineSpan> = emptyList(),
    val listItems: List<ListItemNode> = emptyList(),
    val blocks: List<WikiBlock> = emptyList(),
    val isHeader: Boolean = false,
    val colSpan: Int = 1,
    val rowSpan: Int = 1,
    val alignCenter: Boolean = false,
    val isRowSpanContinuation: Boolean = false,
    val isColSpanContinuation: Boolean = false,
    val semanticTone: String? = null,
    val endpointChips: InfoboxCellContent.EndpointChips? = null,
    val horizontalAlign: String? = null,
    val verticalAlign: String? = null
)

@Immutable
data class TableRowMeta(
    val toggleTargetId: String? = null,
    val collapsibleGroupId: String? = null,
    val initiallyCollapsed: Boolean = false
)

@Immutable
data class AlbumTrackField(
    val label: String,
    val spans: List<WikiInlineSpan> = emptyList(),
    val ogTracks: List<List<WikiInlineSpan>> = emptyList(),
    val sources: List<List<WikiInlineSpan>> = emptyList(),
    val searchActions: List<WikiInlineSpan.SearchAction> = emptyList()
)

@Immutable
data class AlbumTrackItem(
    val trackNumber: String = "",
    val trackKind: String = "",
    val titleSpans: List<WikiInlineSpan> = emptyList(),
    val titlePlain: String = "",
    val duration: String = "",
    val fields: List<AlbumTrackField> = emptyList(),
    val searchActions: List<WikiInlineSpan.SearchAction> = emptyList()
)

@Immutable
data class LyricsTrackField(
    val label: String,
    val spans: List<WikiInlineSpan> = emptyList()
)

@Immutable
data class LyricsTrackEntry(
    val titlePlain: String = "",
    val titleSpans: List<WikiInlineSpan> = emptyList(),
    val titleTarget: String? = null,
    val titleIsRedLink: Boolean = false,
    val duration: String = "",
    val coverUrl: String? = null,
    val coverFullUrl: String? = null,
    val coverTitle: String = "",
    val albumSpans: List<WikiInlineSpan> = emptyList(),
    val releaseDate: String = "",
    val fields: List<LyricsTrackField> = emptyList(),
    val extraLines: List<List<WikiInlineSpan>> = emptyList()
)

@Immutable
enum class DialogueBubbleStyle {
    NORMAL,
    SHARP,
    CLOUD,
    CLOUD_GRAY
}

@Immutable
data class TabItem(
    val title: String,
    val blocks: List<WikiBlock>
)

@Immutable
data class ChartDataPoint(
    val label: String,
    val value: Double
)

@Immutable
data class CategoryMembersPage(
    val subcategories: List<String> = emptyList(),
    val pages: List<String> = emptyList(),
    val files: List<WikiPageSummary> = emptyList(),
    val nextContinue: String? = null
)

@Immutable
sealed interface BilingualEntry {
    @Immutable
    data class Heading(val ja: String, val zh: String) : BilingualEntry

    @Immutable
    data class Paragraph(val ja: String, val zh: String, val isCaption: Boolean = false) : BilingualEntry

    @Immutable
    data class BoxedNote(val ja: String, val zh: String) : BilingualEntry

    @Immutable
    data class Media(val image: GalleryImage, val captionJa: String = "", val captionZh: String = "") : BilingualEntry

    @Immutable
    data class StageDirection(val text: String) : BilingualEntry

    @Immutable
    data class Dialogue(val speaker: String, val ja: String, val zh: String) : BilingualEntry
}

@Immutable
data class VideoLink(
    val platform: String,
    val label: String,
    val watchUrl: String,
    val videoId: String
)

@Immutable
data class CharacterDirectoryEntry(
    val name: String,
    val targetPage: String,
    val jpName: String = "",
    val enName: String = "",
    val nicknames: String = "",
    val debutWork: String = "",
    val debutTargetPage: String = "",
    val description: String = "",
    val tag: String = "",
    val showCount: Int = 0,
    val avatarUrl: String? = null
)

sealed interface WikiBlock {
    @Immutable
    data class Heading(
        val level: Int,
        val text: String,
        val anchor: String = "",
        val isHtmlHeading: Boolean = true,
        val titleSpans: List<WikiInlineSpan> = emptyList()
    ) : WikiBlock

    @Immutable
    data class Paragraph(
        val spans: List<WikiInlineSpan>,
        val alignCenter: Boolean = false,
        val alignEnd: Boolean = false
    ) : WikiBlock

    @Immutable
    data class Infobox(
        val title: String,
        val imageUrl: String?,
        val imageCaption: String = "",
        val rows: List<InfoboxRow>,
        val imageContentRating: ContentRatingLevel = ContentRatingLevel.NONE
    ) : WikiBlock

    @Immutable
    data class VolumeInfoCatalog(
        val volumes: List<VolumeInfoEntry>
    ) : WikiBlock

    @Immutable
    data class DataTable(
        val caption: String = "",
        val headers: List<TableCell>,
        val rows: List<List<TableCell>>,
        val sortable: Boolean = false,
        val rowMetas: List<TableRowMeta> = emptyList()
    ) : WikiBlock

    /**
     * Native album / video-program tracklist card (`table.musicTable` / `.template-tracklist` /
     * `.template-video-program-list`), preserving track number, kind, duration, credits, and
     * `.ogmusic` / `.source` original track metadata.
     */
    @Immutable
    data class AlbumTracklist(
        val title: String = "",
        val tracks: List<AlbumTrackItem>
    ) : WikiBlock

    /**
     * Native Material 3 Expressive track-info card for THBWiki `歌词:` namespace `曲目信息`
     * collapsible tables (hero album cover, title, duration, release date, structured credit
     * rows, and expandable `其他版本` alternate-version list).
     */
    @Immutable
    data class LyricsTrackInfo(
        val headerTitle: String = "曲目信息",
        val initiallyCollapsed: Boolean = false,
        val primaryTracks: List<LyricsTrackEntry>,
        val otherVersionsLabel: String = "其他版本",
        val otherVersions: List<LyricsTrackEntry> = emptyList()
    ) : WikiBlock

    @Immutable
    data class Collapsible(
        val title: String,
        val initiallyCollapsed: Boolean,
        val blocks: List<WikiBlock>,
        val titleSpans: List<WikiInlineSpan> = emptyList()
    ) : WikiBlock

    @Immutable
    data class Tabber(
        val tabs: List<TabItem>
    ) : WikiBlock

    @Immutable
    data class Gallery(
        val items: List<GalleryImage>,
        val captionSpans: List<WikiInlineSpan> = emptyList()
    ) : WikiBlock

    @Immutable
    data class ImageFigure(
        val image: GalleryImage
    ) : WikiBlock

    @Immutable
    data class ListBlock(
        val ordered: Boolean,
        val items: List<ListItemNode>,
        val isReferences: Boolean = false
    ) : WikiBlock

    /**
     * Native HTML `<dl><dt><dd>` definition / indented entry list (decoupled from [Quote] so
     * event histories, document links, and `:`-indented items never masquerade as quote boxes).
     */
    @Immutable
    data class DefinitionList(
        val items: List<DefinitionListItem>
    ) : WikiBlock

    @Immutable
    enum class QuoteStyle {
        CLASSIC,
        CORNER_BRACKET,
        DOUBLE_QUOTE
    }

    @Immutable
    data class Quote(
        val spans: List<WikiInlineSpan>,
        val attributionSpans: List<WikiInlineSpan> = emptyList(),
        val style: QuoteStyle = QuoteStyle.CLASSIC
    ) : WikiBlock

    @Immutable
    data class Poem(
        val spans: List<WikiInlineSpan>,
        val isHeading: Boolean = false
    ) : WikiBlock

    @Immutable
    data class Omikuji(
        val image: GalleryImage? = null,
        val artistSpans: List<WikiInlineSpan> = emptyList(),
        val numberText: String = "",
        val statusText: String = "",
        val isSpecialStatus: Boolean = false,
        val characterTitle: String = "",
        val characterName: String = "",
        val characterTargetPage: String? = null,
        val characterAbility: String = "",
        val remarkLines: List<String> = emptyList(),
        val noteGroups: List<List<List<WikiInlineSpan>>> = emptyList(),
        val commentHeaderSpans: List<WikiInlineSpan> = emptyList(),
        val commentParagraphs: List<List<WikiInlineSpan>> = emptyList()
    ) : WikiBlock

    @Immutable
    data class BilingualBanner(
        val jaSpans: List<WikiInlineSpan>,
        val zhSpans: List<WikiInlineSpan>
    ) : WikiBlock

    @Immutable
    data class MediaShowcase(
        val images: List<GalleryImage>,
        val captionSpans: List<WikiInlineSpan> = emptyList(),
        val descriptionSpans: List<WikiInlineSpan> = emptyList()
    ) : WikiBlock

    @Immutable
    data class Callout(
        val title: String,
        val text: String = "",
        val spans: List<WikiInlineSpan> = emptyList(),
        val tone: String = "info",
        val iconUrl: String? = null
    ) : WikiBlock

    @Immutable
    data class StatChart(
        val chartId: String,
        val title: String,
        val chartType: String,
        val yAxisLabel: String = "",
        val maxValue: Double = 0.0,
        val totalValue: Double = 0.0,
        val points: List<ChartDataPoint>
    ) : WikiBlock

    @Immutable
    data class BilingualSection(
        val entries: List<BilingualEntry>
    ) : WikiBlock

    @Immutable
    data class VideoCard(
        val title: String,
        val thumbnailUrl: String?,
        val links: List<VideoLink>
    ) : WikiBlock

    @Immutable
    data class WorkCard(
        val title: String,
        val targetPage: String?,
        val isRedLink: Boolean = false,
        val coverUrl: String? = null,
        val coverContentRating: ContentRatingLevel = ContentRatingLevel.NONE,
        val propLines: List<List<WikiInlineSpan>> = emptyList()
    ) : WikiBlock

    @Immutable
    data class CharacterDirectory(
        val title: String,
        val entries: List<CharacterDirectoryEntry>
    ) : WikiBlock

    @Immutable
    data class NavboxCard(
        val group: NavboxGroup
    ) : WikiBlock

    @Immutable
    data class AudioTrack(
        val title: String,
        val subtitle: String = "",
        val fileName: String = "",
        val audioUrl: String
    ) : WikiBlock

    @Immutable
    data class MusicRoomSection(
        val tracks: List<MusicRoomTrack>
    ) : WikiBlock

    @Immutable
    data class DialogueTurn(
        val speaker: String,
        val isPlayer: Boolean = false,
        val isNarrator: Boolean = false,
        val avatarUrl: String? = null,
        val avatarFallback: String = "",
        val spans: List<WikiInlineSpan> = emptyList(),
        val sceneImage: GalleryImage? = null,
        val tag: String = "",
        val avatarReversed: Boolean = false,
        val bubbleStyle: DialogueBubbleStyle = DialogueBubbleStyle.NORMAL
    ) : WikiBlock

    @Immutable
    data class StageCue(
        val text: String,
        val isBgm: Boolean = false
    ) : WikiBlock

    @Immutable
    data class PagePager(
        val prevTitle: String? = null,
        val prevTarget: String? = null,
        val centerTitle: String? = null,
        val centerTarget: String? = null,
        val nextTitle: String? = null,
        val nextTarget: String? = null,
        val prevLinks: List<PagerLink> = emptyList(),
        val nextLinks: List<PagerLink> = emptyList()
    ) : WikiBlock {
        val resolvedPrevLinks: List<PagerLink>
            get() = when {
                prevLinks.isNotEmpty() -> prevLinks
                !prevTitle.isNullOrBlank() && !prevTarget.isNullOrBlank() ->
                    listOf(PagerLink(prevTitle, prevTarget))
                else -> emptyList()
            }

        val resolvedNextLinks: List<PagerLink>
            get() = when {
                nextLinks.isNotEmpty() -> nextLinks
                !nextTitle.isNullOrBlank() && !nextTarget.isNullOrBlank() ->
                    listOf(PagerLink(nextTitle, nextTarget))
                else -> emptyList()
            }
    }

    @Immutable
    data class TranslationTable(
        val rows: List<TranslationRow>,
        val tableType: TranslationTableType = TranslationTableType.GENERAL
    ) : WikiBlock

    @Immutable
    data class DisambiguationPage(
        val leadPrompt: String = "",
        val entries: List<DisambiguationEntry>,
        val noticeTitle: String = "",
        val noticeBody: String = "",
        val summaryHint: String = ""
    ) : WikiBlock

    @Immutable
    data class LyricsSheet(
        val title: String = "",
        val lines: List<LyricsLine>,
        val hasTimeCodes: Boolean = false,
        val hasTranslation: Boolean = false
    ) : WikiBlock

    @Immutable
    data class StaffList(
        val entries: List<StaffCreditEntry>
    ) : WikiBlock

    @Immutable
    data class MultiImageRow(
        val header: String = "",
        val items: List<GalleryImage>,
        val footer: String = ""
    ) : WikiBlock

    @Immutable
    data class NovelSection(
        val paragraphs: List<NovelParagraph>
    ) : WikiBlock

    @Immutable
    data class MusicRoomCitation(
        val category: String = "",
        val titleZh: String = "",
        val titleJa: String = "",
        val titleTargetPage: String? = null,
        val composer: String = "",
        val audioUrl: String? = null,
        val audioFileName: String = "",
        val commentJa: String = "",
        val commentZh: String = ""
    ) : WikiBlock

    @Immutable
    data class CodeBlock(
        val language: String = "",
        val code: String
    ) : WikiBlock

    @Immutable
    data class CategoryTree(
        val nodes: List<CategoryTreeNode> = emptyList(),
        val notice: String = ""
    ) : WikiBlock

    @Immutable
    data class StoreLinks(
        val title: String = "通贩信息",
        val channels: List<StoreChannel>
    ) : WikiBlock

    @Immutable
    data class SystemRequirements(
        val title: String = "配置需求",
        val subtitle: String = "",
        val specs: List<SystemReqSpec>,
        val notes: List<List<WikiInlineSpan>> = emptyList()
    ) : WikiBlock

    @Immutable
    data class BoothDirectory(
        val title: String = "摊位信息",
        val booths: List<BoothEntry>
    ) : WikiBlock

    /**
     * Ornamental horizontal rule (`<hr />` / `----`).
     */
    @Immutable
    data object Divider : WikiBlock

    /**
     * Top-of-article disambiguation or editorial hatnote (`模板:消歧义`, `.rellink`,
     * `.template-hatnote`, `.template-catmain`).
     */
    @Immutable
    data class DisambigHatnote(
        val leadSpans: List<WikiInlineSpan>,
        val detailBlocks: List<WikiBlock> = emptyList(),
        val badgeLabel: String = "消歧义导向"
    ) : WikiBlock

    /**
     * Wide panoramic (`模板:Wide image` / `模板:Panorama` / `.overflowbugx`)
     * or tall vertical (`模板:Tall image` / `.overflowbugy`) scrollable image viewport.
     */
    @Immutable
    data class ScrollableImage(
        val image: GalleryImage,
        val isPanoramic: Boolean,
        val aspectRatio: Float = 1f
    ) : WikiBlock

    /**
     * Native interactive graphical timeline (`模板:图形时间轴` / `模板:官方作品时间轴` /
     * Wikipedia `Template:Graphical timeline`), normalizing `#Scale`, `#Timeline`,
     * `#Annotations`, `#Legend`, and `#Caption` into coordinate-normalized AST nodes.
     */
    @Immutable
    data class GraphicalTimeline(
        val titlePlain: String = "",
        val titleSpans: List<WikiInlineSpan> = emptyList(),
        val titleBackgroundHex: String? = null,
        val scaleHeightEm: Float = 100f,
        val timelineWidthEm: Float = 12f,
        val ticks: List<TimelineScaleTick> = emptyList(),
        val bars: List<TimelineBar> = emptyList(),
        val legendItems: List<TimelineLegendItem> = emptyList(),
        val annotations: List<TimelineAnnotation> = emptyList(),
        val captionSpans: List<WikiInlineSpan> = emptyList()
    ) : WikiBlock

    /**
     * Native MediaWiki StructuredDiscussions (`Extension:Flow`) discussion block,
     * supporting both single-topic pages (`Topic:<uuid>`) and multi-topic Flow boards.
     */
    @Immutable
    data class FlowDiscussion(
        val boardId: String = "",
        val isSingleTopic: Boolean = true,
        val boardHeaderBlocks: List<WikiBlock> = emptyList(),
        val topics: List<FlowTopicItem> = emptyList(),
        val nextOffset: String? = null,
        val nextOffsetId: String? = null,
        val sortBy: String = "updated"
    ) : WikiBlock

    /**
     * Native interactive THBWiki event calendar (`{{日历}}` / `.app-calendar`),
     * backed by `https://calendar.thwiki.cc/api/events`.
     */
    @Immutable
    data object ThbCalendar : WikiBlock

    /**
     * Native THD2 / 东方DOTS hero status card (`模板:THD2英雄`).
     */
    @Immutable
    data class Thd2HeroCard(
        val name: String,
        val portraitUrl: String? = null,
        val portraitWidthPx: Int? = null,
        val portraitHeightPx: Int? = null,
        val attributes: List<Thd2HeroAttribute> = emptyList(),
        val scalingHeaders: List<String> = emptyList(),
        val scalingRows: List<Thd2HeroScalingRow> = emptyList(),
        val baseStats: List<Thd2HeroBaseStat> = emptyList()
    ) : WikiBlock

    /**
     * Native THD2 / 东方DOTS skill card (`模板:THD2技能` / `table.skillsinfowrapper`).
     */
    @Immutable
    data class Thd2SkillCard(
        val name: String,
        val hotkey: String = "",
        val skillType: Thd2SkillType = Thd2SkillType.NORMAL,
        val iconUrl: String? = null,
        val meta: List<Thd2SkillMeta> = emptyList(),
        val descriptionSpans: List<WikiInlineSpan> = emptyList(),
        val parameters: List<Thd2SkillParameter> = emptyList(),
        val metrics: List<Thd2SkillMetric> = emptyList(),
        val flavorText: String = "",
        val notesSpans: List<WikiInlineSpan> = emptyList()
    ) : WikiBlock

    /**
     * Native THD2 / 东方DOTS talent tree (`模板:THD2天赋`).
     */
    @Immutable
    data class Thd2TalentTree(
        val title: String = "天赋树",
        val tiers: List<Thd2TalentTier>
    ) : WikiBlock

    /**
     * Native THD2 / 东方DOTS 25-level skill build progression card (`技能加点`).
     */
    @Immutable
    data class Thd2SkillBuild(
        val rows: List<Thd2SkillBuildRow>
    ) : WikiBlock

    /**
     * Compact horizontal/wrapping strip of labeled item icons (e.g. `<pre>` equipment rows).
     */
    @Immutable
    data class ItemIconStrip(
        val items: List<ItemIconEntry>
    ) : WikiBlock

    /**
     * Generic decoupled container for removable special-page plugins (e.g. `SandboxWebGamePlugin`).
     */
    @Immutable
    data class PluginBlock(
        val pluginId: String,
        val searchSummary: String = "",
        val payload: Any
    ) : WikiBlock
}

enum class FlowModerationState {
    OPEN,
    LOCKED_RESOLVED,
    HIDDEN,
    DELETED
}

@Immutable
data class FlowTopicItem(
    val topicId: String,
    val title: String,
    val topicPageTarget: String? = null,
    val historyUrl: String? = null,
    val replyCount: Int = 0,
    val updatedTimestamp: String = "",
    val moderationState: FlowModerationState = FlowModerationState.OPEN,
    val moderationNotice: String? = null,
    val summaryBlocks: List<WikiBlock> = emptyList(),
    val posts: List<FlowPostItem> = emptyList()
)

@Immutable
data class FlowPostItem(
    val postId: String,
    val authorName: String,
    val authorTargetPage: String? = null,
    val authorAvatarUrl: String? = null,
    val authorAchievementTitle: String? = null,
    val authorAchievementDesc: String? = null,
    val isAnonymous: Boolean = false,
    val timestamp: String = "",
    val permalinkUrl: String? = null,
    val isModerated: Boolean = false,
    val moderationNote: String? = null,
    val bodyBlocks: List<WikiBlock> = emptyList(),
    val replies: List<FlowPostItem> = emptyList()
)

@Immutable
data class TimelineScaleTick(
    val positionFraction: Float,
    val label: String,
    val isMajor: Boolean
)

@Immutable
data class TimelineBar(
    val id: String,
    val topFraction: Float,
    val heightFraction: Float,
    val leftFraction: Float,
    val widthFraction: Float,
    val backgroundColorHex: String?,
    val borderColorHex: String?,
    val isDivider: Boolean,
    val labelPlain: String,
    val labelSpans: List<WikiInlineSpan>,
    val legendIndex: Int = -1
)

@Immutable
data class TimelineLegendItem(
    val colorHex: String?,
    val labelPlain: String,
    val spans: List<WikiInlineSpan>,
    val primaryTargetPage: String? = null
)

@Immutable
data class TimelineAnnotation(
    val topFraction: Float,
    val colorHex: String?,
    val spans: List<WikiInlineSpan>,
    val plainText: String
)

@Immutable
data class CategoryTreeNode(
    val title: String,
    val targetPage: String,
    val depth: Int = 0
)

@Immutable
data class StoreChannel(
    val label: String,
    val spans: List<WikiInlineSpan>
)

@Immutable
data class SystemReqSpec(
    val label: String,
    val valueSpans: List<WikiInlineSpan>
)

@Immutable
data class BoothEntry(
    val code: String,
    val circleSpans: List<WikiInlineSpan>,
    val circlePlainName: String,
    val officialLinks: List<WikiInlineSpan> = emptyList(),
    val promoLinks: List<WikiInlineSpan> = emptyList(),
    val noteSpans: List<WikiInlineSpan> = emptyList()
)

@Immutable
data class LyricsLine(
    val timeCode: String = "",
    val originalSpans: List<WikiInlineSpan> = emptyList(),
    val translationSpans: List<WikiInlineSpan> = emptyList(),
    val isSeparator: Boolean = false,
    val isSectionHeader: Boolean = false
)

@Immutable
data class StaffCreditEntry(
    val nameSpans: List<WikiInlineSpan>,
    val roleOrTracks: String = ""
)

@Immutable
data class NovelParagraph(
    val spans: List<WikiInlineSpan> = emptyList(),
    val isHeader: Boolean = false,
    val isRightAligned: Boolean = false,
    val isSceneBreak: Boolean = false
)

@Immutable
data class DisambiguationEntry(
    val title: String,
    val targetPage: String,
    val description: String = "",
    val isRedLink: Boolean = false
)

@Immutable
data class IndentedLine(
    val spans: List<WikiInlineSpan>,
    val indentEm: Float = 0f
)

@Immutable
enum class TranslationTableType {
    GENERAL,
    DIALOGUE,
    OMAKE,
    LYRICS
}

@Immutable
enum class TranslationRowKind {
    STANDARD,
    DIALOGUE,
    REMARK,
    NARRATOR,
    HEADER_WHITE,
    HEADING,
    BGM,
    STATUS,
    CHARACTER_NAME
}

@Immutable
data class TranslationRow(
    val speakerSpans: List<WikiInlineSpan> = emptyList(),
    val jaLines: List<IndentedLine> = emptyList(),
    val zhLines: List<IndentedLine> = emptyList(),
    val isHeading: Boolean = false,
    val rowKind: TranslationRowKind = if (isHeading) TranslationRowKind.HEADING else TranslationRowKind.STANDARD,
    val isEmphasis: Boolean = false
)

@Immutable
data class HomeOfficialWork(
    val title: String,
    val targetPage: String,
    val coverUrl: String?,
    val summary: String
)

@Immutable
data class HomeDoujinItem(
    val title: String,
    val targetPage: String,
    val circle: String,
    val coverUrl: String?,
    val contentRating: ContentRatingLevel = ContentRatingLevel.NONE
)

@Immutable
data class HomeNewsItem(
    val text: String,
    val targetPage: String?
)

@Immutable
data class HomeOfficialUpdate(
    val tag: String,
    val title: String,
    val targetPage: String,
    val note: String
)

@Immutable
data class HomeBannerSlide(
    val imageUrl: String,
    val targetPage: String? = null,
    val externalUrl: String? = null,
    val title: String = "",
    val startDate: String = "",
    val endDate: String = ""
)

@Immutable
data class HomePortalData(
    val banners: List<HomeBannerSlide> = emptyList(),
    val officialWorks: List<HomeOfficialWork> = emptyList(),
    val doujinReleases: List<HomeDoujinItem> = emptyList(),
    val hotNews: List<HomeNewsItem> = emptyList(),
    val officialUpdates: List<HomeOfficialUpdate> = emptyList()
)

@Immutable
sealed interface WikiAnchorTarget {
    @Immutable
    data class LeadBlock(val blockIndex: Int) : WikiAnchorTarget

    @Immutable
    data class SectionHeader(val sectionIndex: String) : WikiAnchorTarget

    @Immutable
    data class SectionBlock(val sectionIndex: String, val blockIndex: Int) : WikiAnchorTarget
}

@Immutable
data class WikiParsedSection(
    val section: WikiSection,
    val blocks: List<WikiBlock> = emptyList()
)

@Immutable
data class ParsedHtmlResult(
    val blocks: List<WikiBlock>,
    val navboxes: List<NavboxGroup>,
    val footnotes: Map<String, WikiFootnote>,
    val leadBlocks: List<WikiBlock> = blocks,
    val sections: List<WikiParsedSection> = emptyList(),
    val tocSections: List<WikiSection> = emptyList(),
    val anchorTargets: Map<String, WikiAnchorTarget> = emptyMap(),
    val tocMaxLevel: Int? = null
)

@Immutable
data class MusicRoomTrack(
    val trackNumber: Int,
    val categorySpans: List<WikiInlineSpan> = emptyList(),
    val categoryText: String = "",
    val titleJa: String = "",
    val titleZh: String = "",
    val titleZhPage: String? = null,
    val titleZhIsRed: Boolean = false,
    val composer: String = "",
    val audioUrl: String? = null,
    val audioFileName: String = "",
    val sourceLabel: String = "",
    val titleFootnotes: List<WikiInlineSpan.FootnoteRef> = emptyList(),
    val sourceFootnotes: List<WikiInlineSpan.FootnoteRef> = emptyList(),
    val commentJa: String = "",
    val commentZh: String = ""
)

// --- Native Pure-Text DSL Models (NS 508 / NS 512 / NS 506) ---

@Immutable
sealed interface DialogueEntry {
    @Immutable
    data class Banner(
        val type: String,
        val text: String
    ) : DialogueEntry

    @Immutable
    data class Speech(
        val speaker: String,
        val isNarrator: Boolean,
        val jaText: String,
        val zhText: String,
        val remark: String = ""
    ) : DialogueEntry
}

@Immutable
data class DialogueDocument(
    val title: String,
    val entries: List<DialogueEntry>
)

@Immutable
data class LyricLine(
    val timestamp: String = "",
    val originalText: String = "",
    val originalLang: String = "",
    val translationText: String = "",
    val translationLang: String = "",
    val secondaryOriginalText: String = "",
    val secondaryOriginalLang: String = "",
    val ja: String = "",
    val zh: String = "",
    val en: String = "",
    val isSeparator: Boolean = false
)

@Immutable
data class LyricsDocument(
    val title: String,
    val metadata: Map<String, String>,
    val lines: List<LyricLine>,
    val originalLanguages: List<String> = emptyList(),
    val hasTranslation: Boolean = false,
    val hasTimestamps: Boolean = false
)

@Immutable
data class OmakeSection(
    val heading: String,
    val jaParagraphs: List<String>,
    val zhParagraphs: List<String>
)

@Immutable
data class OmakeDocument(
    val title: String,
    val metadata: Map<String, String>,
    val sections: List<OmakeSection>
)

/**
 * Unified origin descriptor exposed by repository/gateway to upper layers so UI and ViewModels
 * stay decoupled from storage mechanics.
 */
enum class ContentOrigin {
    ONLINE,
    OFFLINE_SNAPSHOT,
    OFFLINE_STALE
}

/**
 * Per-article reading state persisted alongside the offline index row so scroll position,
 * collapsed sections, Tabber active tabs, TOC anchor, and revealed heimu survive online/offline
 * transitions and process death.
 */
@Immutable
@Serializable
data class OfflineReadingState(
    val firstVisibleItemIndex: Int = 0,
    val firstVisibleItemScrollOffset: Int = 0,
    val collapsedSectionIndices: Set<String> = emptySet(),
    val activeTabberTabs: Map<String, Int> = emptyMap(),
    val activeTocAnchor: String? = null,
    val revealedHeimuIds: Set<String> = emptySet(),
    val updatedAtMs: Long = 0L
)

@Immutable
data class RemoteRevisionHead(
    val pageId: Int = 0,
    val canonicalTitle: String,
    val revId: Long = 0L,
    val missing: Boolean = false
)
