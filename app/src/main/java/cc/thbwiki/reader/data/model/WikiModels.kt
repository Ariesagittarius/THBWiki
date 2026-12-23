package cc.thbwiki.reader.data.model

import androidx.compose.runtime.Immutable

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
    val shortUrl: String? = null,
    val categories: List<String> = emptyList(),
    val revId: Long = 0L,
    val redirectedFrom: String? = null,
    val redirectFragment: String? = null
)

/**
 * Unified representation of a THBWiki link target (`Page`, `Page#Anchor`, or `#Anchor`)
 * and canonical MediaWiki anchor normalization (supporting `%XX` URL encoding and `.XX`
 * MediaWiki dot-hex encoding).
 */
@Immutable
data class WikiTargetRef(
    val pageTitle: String,
    val fragment: String? = null
) {
    val isSamePageAnchor: Boolean get() = pageTitle.isBlank() && !fragment.isNullOrBlank()

    companion object {
        private val DOT_HEX_REGEX = Regex("""\.([0-9A-Fa-f]{2})""")

        fun parse(raw: String): WikiTargetRef {
            val trimmed = raw.trim()
            val hashIdx = trimmed.indexOf('#')
            if (hashIdx < 0) return WikiTargetRef(pageTitle = trimmed, fragment = null)
            val page = trimmed.substring(0, hashIdx).trim()
            val frag = trimmed.substring(hashIdx + 1).trim().takeIf { it.isNotEmpty() }
            return WikiTargetRef(pageTitle = page, fragment = frag)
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
    val htmlLevel: Int = level + 1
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
    val totalLinkCount: Int = links.size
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
    val thumbnailUrl: String? = null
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
sealed interface WikiInlineSpan {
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
        val colorHex: String? = null
    ) : WikiInlineSpan

    @Immutable
    data class Link(
        val text: String,
        val targetPage: String,
        val isExternal: Boolean = false,
        val externalUrl: String? = null,
        val isRedLink: Boolean = false,
        val bold: Boolean = false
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
        val linkTarget: String? = null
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
data class ListItemNode(
    val spans: List<WikiInlineSpan>,
    val children: List<ListItemNode> = emptyList(),
    val childrenOrdered: Boolean = false
)

@Immutable
data class GalleryImage(
    val thumbnailUrl: String,
    val fullUrl: String,
    val caption: String = "",
    val widthPx: Int? = null,
    val heightPx: Int? = null
)

@Immutable
data class InfoboxRow(
    val label: String,
    val valueSpans: List<WikiInlineSpan> = emptyList(),
    val isSectionHeader: Boolean = false,
    val valueBlocks: List<WikiBlock> = emptyList()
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
    val semanticTone: String? = null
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
    val sources: List<List<WikiInlineSpan>> = emptyList()
)

@Immutable
data class AlbumTrackItem(
    val trackNumber: String = "",
    val trackKind: String = "",
    val titleSpans: List<WikiInlineSpan> = emptyList(),
    val titlePlain: String = "",
    val duration: String = "",
    val fields: List<AlbumTrackField> = emptyList()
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
        val isHtmlHeading: Boolean = true
    ) : WikiBlock

    @Immutable
    data class Paragraph(
        val spans: List<WikiInlineSpan>,
        val alignCenter: Boolean = false
    ) : WikiBlock

    @Immutable
    data class Infobox(
        val title: String,
        val imageUrl: String?,
        val imageCaption: String = "",
        val rows: List<InfoboxRow>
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
        val items: List<ListItemNode>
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
        val rows: List<TranslationRow>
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
}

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
data class TranslationRow(
    val speakerSpans: List<WikiInlineSpan> = emptyList(),
    val jaLines: List<IndentedLine> = emptyList(),
    val zhLines: List<IndentedLine> = emptyList(),
    val isHeading: Boolean = false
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
    val coverUrl: String?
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
