package cc.thbwiki.reader.ui.screens.article

import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Environment
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import cc.thbwiki.reader.data.model.BilingualEntry
import cc.thbwiki.reader.data.model.FlowPostItem
import cc.thbwiki.reader.data.model.ListItemNode
import cc.thbwiki.reader.data.model.WikiAnchorTarget
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.repository.LoadedArticle
import cc.thbwiki.reader.ui.components.templates.DataTableChunkSplitter
import cc.thbwiki.reader.ui.components.templates.DataTableColumnLayoutCalculator
import cc.thbwiki.reader.ui.components.templates.DataTableSortState
import cc.thbwiki.reader.ui.navigation.ExternalBrowserLauncher
import cc.thbwiki.reader.ui.theme.extractDominantAccentColor
import coil.ImageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal data class PendingScrollTarget(
    val sectionIndex: String? = null,
    val anchor: String? = null,
    val title: String? = null,
    val requestId: Long = System.nanoTime()
)

internal sealed interface LeadFeedItem {
    val key: String
    val contentType: Any
    val blockIndex: Int

    data class Block(
        override val blockIndex: Int,
        val block: WikiBlock
    ) : LeadFeedItem {
        override val key: String = "lead_$blockIndex"
        override val contentType: Any = block::class
    }

    data class TableChunk(
        override val blockIndex: Int,
        val chunkIndex: Int,
        val tableKey: String,
        val chunkTable: WikiBlock.DataTable,
        val precomputedColumnWidthsDp: List<Float>,
        val sortState: DataTableSortState = DataTableSortState()
    ) : LeadFeedItem {
        override val key: String = "lead_${blockIndex}_tbl_$chunkIndex"
        override val contentType: Any = "data_table_chunk"
    }
}

internal sealed interface SectionFeedItem {
    val key: String
    val contentType: Any

    data class Header(
        val section: WikiSection,
        val isCollapsed: Boolean,
        val blockCount: Int
    ) : SectionFeedItem {
        override val key: String = "sec_hdr_${section.index}"
        override val contentType: Any = "section_header"
    }

    data class Block(
        val sectionIndex: String,
        val blockIndex: Int,
        val block: WikiBlock
    ) : SectionFeedItem {
        override val key: String = "sec_${sectionIndex}_blk_$blockIndex"
        override val contentType: Any = block::class
    }

    data class TableChunk(
        val sectionIndex: String,
        val blockIndex: Int,
        val chunkIndex: Int,
        val tableKey: String,
        val chunkTable: WikiBlock.DataTable,
        val precomputedColumnWidthsDp: List<Float>,
        val sortState: DataTableSortState = DataTableSortState()
    ) : SectionFeedItem {
        override val key: String = "sec_${sectionIndex}_blk_${blockIndex}_tbl_$chunkIndex"
        override val contentType: Any = "data_table_chunk"
    }
}

internal data class ArticleSearchEntry(
    val itemKey: String,
    val sectionIndex: String?,
    val lowercaseText: String
)

internal data class SamePageJumpNode(
    val label: String,
    val sectionIndex: String?,
    val anchor: String?,
    val returnScrollIndex: Int,
    val returnScrollOffset: Int
)

internal data class BreadcrumbUiItem(
    val label: String,
    val isCurrent: Boolean,
    val isSamePage: Boolean = false,
    val onClick: () -> Unit
)

internal sealed interface PendingScrollResolution {
    data class ExpandSection(val sectionIndex: String) : PendingScrollResolution
    data class ScrollTo(val targetIndex: Int) : PendingScrollResolution
    data object Clear : PendingScrollResolution
}

@Composable
internal fun ArticleEntranceReveal(
    key: Any,
    animate: Boolean,
    delayMs: Int = 0,
    slidePx: Float = 24f,
    content: @Composable () -> Unit
) {
    val progress = remember(key) { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(key, animate) {
        if (animate && progress.value < 1f) {
            if (delayMs > 0) delay(delayMs.toLong())
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)
            )
        }
    }
    Box(
        modifier = Modifier.graphicsLayer {
            val p = progress.value
            alpha = p
            translationY = (1f - p) * slidePx
            val s = 0.985f + 0.015f * p
            scaleX = s
            scaleY = s
        }
    ) {
        content()
    }
}

private fun extractSpansSearchText(spans: List<WikiInlineSpan>, sb: StringBuilder) {
    for (span in spans) {
        when (span) {
            is WikiInlineSpan.Text -> sb.append(span.text)
            is WikiInlineSpan.Link -> sb.append(span.text)
            is WikiInlineSpan.Heimu -> sb.append(span.text)
            is WikiInlineSpan.Ruby -> {
                sb.append(span.base)
                if (span.annotation.isNotBlank()) sb.append(' ').append(span.annotation)
            }
            is WikiInlineSpan.SourceScope -> extractSpansSearchText(span.children, sb)
            is WikiInlineSpan.SourceBadge -> sb.append(span.label)
            is WikiInlineSpan.KeyCap -> sb.append(span.text)
            is WikiInlineSpan.MathFormula -> sb.append(span.displayText)
            is WikiInlineSpan.Tooltip -> sb.append(span.text).append(' ').append(span.hint)
            is WikiInlineSpan.InlineImage -> if (span.alt.isNotBlank()) sb.append(span.alt)
            is WikiInlineSpan.FootnoteRef -> Unit
        }
        sb.append(' ')
    }
}

private fun extractListItemsSearchText(items: List<ListItemNode>, sb: StringBuilder) {
    for (item in items) {
        extractSpansSearchText(item.spans, sb)
        if (item.children.isNotEmpty()) extractListItemsSearchText(item.children, sb)
    }
}

internal fun extractBlockSearchText(block: WikiBlock, sb: StringBuilder = StringBuilder()): String {
    when (block) {
        is WikiBlock.Heading -> sb.append(block.text)
        is WikiBlock.Paragraph -> extractSpansSearchText(block.spans, sb)
        is WikiBlock.Infobox -> {
            sb.append(block.title).append(' ').append(block.imageCaption).append(' ')
            block.rows.forEach { row ->
                sb.append(row.label).append(' ')
                extractSpansSearchText(row.valueSpans, sb)
                row.valueBlocks.forEach { extractBlockSearchText(it, sb) }
            }
        }
        is WikiBlock.VolumeInfoCatalog -> {
            block.volumes.forEach { v ->
                sb.append(v.title).append(' ')
                v.specs.forEach { sb.append(it.label).append(' ').append(it.value).append(' ') }
                v.rows.forEach { r ->
                    sb.append(r.label).append(' ').append(r.dateText).append(' ')
                    extractSpansSearchText(r.primarySpans, sb)
                    extractSpansSearchText(r.priceSpans, sb)
                    extractSpansSearchText(r.subHeaderSpans, sb)
                }
            }
        }
        is WikiBlock.DataTable -> {
            sb.append(block.caption).append(' ')
            block.headers.forEach { c ->
                extractSpansSearchText(c.spans, sb)
                extractListItemsSearchText(c.listItems, sb)
                c.blocks.forEach { extractBlockSearchText(it, sb) }
            }
            block.rows.forEach { row ->
                row.forEach { c ->
                    extractSpansSearchText(c.spans, sb)
                    extractListItemsSearchText(c.listItems, sb)
                    c.blocks.forEach { extractBlockSearchText(it, sb) }
                }
            }
        }
        is WikiBlock.Collapsible -> {
            sb.append(block.title).append(' ')
            extractSpansSearchText(block.titleSpans, sb)
            block.blocks.forEach { extractBlockSearchText(it, sb) }
        }
        is WikiBlock.Tabber -> {
            block.tabs.forEach { t ->
                sb.append(t.title).append(' ')
                t.blocks.forEach { extractBlockSearchText(it, sb) }
            }
        }
        is WikiBlock.Gallery -> {
            extractSpansSearchText(block.captionSpans, sb)
            block.items.forEach { sb.append(it.caption).append(' ') }
        }
        is WikiBlock.ImageFigure -> sb.append(block.image.caption)
        is WikiBlock.ListBlock -> extractListItemsSearchText(block.items, sb)
        is WikiBlock.DefinitionList -> {
            block.items.forEach { item ->
                extractSpansSearchText(item.termSpans, sb)
                extractSpansSearchText(item.descriptionSpans, sb)
                item.descriptionBlocks.forEach { extractBlockSearchText(it, sb) }
            }
        }
        is WikiBlock.Quote -> {
            extractSpansSearchText(block.spans, sb)
            extractSpansSearchText(block.attributionSpans, sb)
        }
        is WikiBlock.Poem -> extractSpansSearchText(block.spans, sb)
        is WikiBlock.Omikuji -> {
            sb.append(block.numberText).append(' ').append(block.statusText).append(' ')
            sb.append(block.characterTitle).append(' ').append(block.characterName).append(' ')
            sb.append(block.characterAbility).append(' ')
            block.remarkLines.forEach { sb.append(it).append(' ') }
            block.noteGroups.forEach { grp -> grp.forEach { extractSpansSearchText(it, sb) } }
            extractSpansSearchText(block.commentHeaderSpans, sb)
            block.commentParagraphs.forEach { extractSpansSearchText(it, sb) }
        }
        is WikiBlock.BilingualBanner -> {
            extractSpansSearchText(block.jaSpans, sb)
            extractSpansSearchText(block.zhSpans, sb)
        }
        is WikiBlock.MediaShowcase -> {
            extractSpansSearchText(block.captionSpans, sb)
            extractSpansSearchText(block.descriptionSpans, sb)
        }
        is WikiBlock.Callout -> {
            sb.append(block.title).append(' ').append(block.text).append(' ')
            extractSpansSearchText(block.spans, sb)
        }
        is WikiBlock.StatChart -> {
            sb.append(block.title).append(' ')
            block.points.forEach { sb.append(it.label).append(' ') }
        }
        is WikiBlock.BilingualSection -> {
            block.entries.forEach { e ->
                when (e) {
                    is BilingualEntry.Heading -> sb.append(e.ja).append(' ').append(e.zh).append(' ')
                    is BilingualEntry.Paragraph -> sb.append(e.ja).append(' ').append(e.zh).append(' ')
                    is BilingualEntry.BoxedNote -> sb.append(e.ja).append(' ').append(e.zh).append(' ')
                    is BilingualEntry.Media -> sb.append(e.captionJa).append(' ').append(e.captionZh).append(' ')
                    is BilingualEntry.StageDirection -> sb.append(e.text).append(' ')
                    is BilingualEntry.Dialogue -> sb.append(e.speaker).append(' ').append(e.ja).append(' ').append(e.zh).append(' ')
                }
            }
        }
        is WikiBlock.VideoCard -> {
            sb.append(block.title).append(' ')
            block.links.forEach { sb.append(it.label).append(' ') }
        }
        is WikiBlock.WorkCard -> {
            sb.append(block.title).append(' ')
            block.propLines.forEach { extractSpansSearchText(it, sb) }
        }
        is WikiBlock.CharacterDirectory -> {
            sb.append(block.title).append(' ')
            block.entries.forEach { e ->
                sb.append(e.name).append(' ').append(e.jpName).append(' ').append(e.enName)
                    .append(' ').append(e.nicknames).append(' ').append(e.description).append(' ')
            }
        }
        is WikiBlock.NavboxCard -> {
            sb.append(block.group.title).append(' ')
            block.group.links.forEach { sb.append(it.title).append(' ') }
        }
        is WikiBlock.AudioTrack -> sb.append(block.title).append(' ').append(block.subtitle)
        is WikiBlock.AlbumTracklist -> {
            sb.append(block.title).append(' ')
            block.tracks.forEach { tr ->
                sb.append(tr.trackNumber).append(' ').append(tr.titlePlain).append(' ')
                extractSpansSearchText(tr.titleSpans, sb)
                tr.fields.forEach { f ->
                    sb.append(f.label).append(' ')
                    extractSpansSearchText(f.spans, sb)
                    f.ogTracks.forEach { extractSpansSearchText(it, sb) }
                    f.sources.forEach { extractSpansSearchText(it, sb) }
                }
            }
        }
        is WikiBlock.LyricsTrackInfo -> {
            sb.append(block.headerTitle).append(' ')
            (block.primaryTracks + block.otherVersions).forEach { entry ->
                sb.append(entry.titlePlain).append(' ').append(entry.duration).append(' ')
                sb.append(entry.releaseDate).append(' ')
                extractSpansSearchText(entry.albumSpans, sb)
                entry.fields.forEach { f ->
                    sb.append(f.label).append(' ')
                    extractSpansSearchText(f.spans, sb)
                }
            }
        }
        is WikiBlock.MusicRoomSection -> {
            block.tracks.forEach { t ->
                sb.append(t.categoryText).append(' ').append(t.titleJa).append(' ')
                sb.append(t.titleZh).append(' ').append(t.composer).append(' ')
                sb.append(t.sourceLabel).append(' ').append(t.commentJa).append(' ').append(t.commentZh).append(' ')
            }
        }
        is WikiBlock.DialogueTurn -> {
            sb.append(block.speaker).append(' ')
            if (block.tag.isNotBlank()) sb.append(block.tag).append(' ')
            extractSpansSearchText(block.spans, sb)
        }
        is WikiBlock.StageCue -> sb.append(block.text)
        is WikiBlock.PagePager -> {
            block.resolvedPrevLinks.forEach { sb.append(it.title).append(' ') }
            sb.append(block.centerTitle.orEmpty()).append(' ')
            block.resolvedNextLinks.forEach { sb.append(it.title).append(' ') }
        }
        is WikiBlock.TranslationTable -> {
            block.rows.forEach { r ->
                extractSpansSearchText(r.speakerSpans, sb)
                r.jaLines.forEach { extractSpansSearchText(it.spans, sb) }
                r.zhLines.forEach { extractSpansSearchText(it.spans, sb) }
            }
        }
        is WikiBlock.DisambiguationPage -> {
            sb.append(block.leadPrompt).append(' ')
            block.entries.forEach { sb.append(it.title).append(' ').append(it.description).append(' ') }
        }
        is WikiBlock.LyricsSheet -> {
            sb.append(block.title).append(' ')
            block.lines.forEach { l ->
                extractSpansSearchText(l.originalSpans, sb)
                extractSpansSearchText(l.translationSpans, sb)
            }
        }
        is WikiBlock.StaffList -> {
            block.entries.forEach { e ->
                extractSpansSearchText(e.nameSpans, sb)
                sb.append(e.roleOrTracks).append(' ')
            }
        }
        is WikiBlock.MultiImageRow -> {
            sb.append(block.header).append(' ').append(block.footer).append(' ')
            block.items.forEach { sb.append(it.caption).append(' ') }
        }
        is WikiBlock.NovelSection -> {
            block.paragraphs.forEach { extractSpansSearchText(it.spans, sb) }
        }
        is WikiBlock.MusicRoomCitation -> {
            sb.append(block.category).append(' ').append(block.titleZh).append(' ')
            sb.append(block.titleJa).append(' ').append(block.composer).append(' ')
            sb.append(block.commentJa).append(' ').append(block.commentZh)
        }
        is WikiBlock.CodeBlock -> sb.append(block.language).append(' ').append(block.code)
        is WikiBlock.CategoryTree -> {
            sb.append(block.notice).append(' ')
            block.nodes.forEach { sb.append(it.title).append(' ') }
        }
        is WikiBlock.StoreLinks -> {
            sb.append(block.title).append(' ')
            block.channels.forEach { ch ->
                sb.append(ch.label).append(' ')
                extractSpansSearchText(ch.spans, sb)
            }
        }
        is WikiBlock.SystemRequirements -> {
            sb.append(block.title).append(' ').append(block.subtitle).append(' ')
            block.specs.forEach { sp ->
                sb.append(sp.label).append(' ')
                extractSpansSearchText(sp.valueSpans, sb)
            }
            block.notes.forEach { extractSpansSearchText(it, sb) }
        }
        is WikiBlock.BoothDirectory -> {
            sb.append(block.title).append(' ')
            block.booths.forEach { b ->
                sb.append(b.code).append(' ').append(b.circlePlainName).append(' ')
                extractSpansSearchText(b.noteSpans, sb)
            }
        }
        is WikiBlock.DisambigHatnote -> {
            extractSpansSearchText(block.leadSpans, sb)
            block.detailBlocks.forEach { extractBlockSearchText(it, sb) }
        }
        is WikiBlock.ScrollableImage -> sb.append(block.image.caption)
        is WikiBlock.GraphicalTimeline -> {
            sb.append(block.titlePlain).append(' ')
            block.bars.forEach { if (it.labelPlain.isNotBlank()) sb.append(it.labelPlain).append(' ') }
            block.legendItems.forEach { sb.append(it.labelPlain).append(' ') }
            block.annotations.forEach { sb.append(it.plainText).append(' ') }
            extractSpansSearchText(block.captionSpans, sb)
        }
        is WikiBlock.FlowDiscussion -> {
            block.boardHeaderBlocks.forEach { extractBlockSearchText(it, sb) }
            fun appendPost(post: FlowPostItem) {
                sb.append(post.authorName).append(' ')
                post.authorAchievementTitle?.let { sb.append(it).append(' ') }
                post.moderationNote?.let { sb.append(it).append(' ') }
                post.bodyBlocks.forEach { extractBlockSearchText(it, sb) }
                post.replies.forEach(::appendPost)
            }
            block.topics.forEach { topic ->
                sb.append(topic.title).append(' ')
                topic.moderationNotice?.let { sb.append(it).append(' ') }
                topic.summaryBlocks.forEach { extractBlockSearchText(it, sb) }
                topic.posts.forEach(::appendPost)
            }
        }
        is WikiBlock.ThbCalendar -> sb.append("日历 活动日程 ")
        is WikiBlock.Thd2HeroCard -> {
            sb.append(block.name).append(' ')
            block.attributes.forEach { sb.append(it.label).append(' ').append(it.baseValue).append(it.growthValue).append(' ') }
            block.scalingRows.forEach { r ->
                sb.append(r.label).append(' ')
                r.values.forEach { sb.append(it).append(' ') }
            }
            block.baseStats.forEach { sb.append(it.label).append(' ').append(it.value).append(' ') }
        }
        is WikiBlock.Thd2SkillCard -> {
            sb.append(block.name).append(' ').append(block.hotkey).append(' ')
            block.meta.forEach { sb.append(it.label).append(' ').append(it.value).append(' ') }
            extractSpansSearchText(block.descriptionSpans, sb)
            block.parameters.forEach { p ->
                sb.append(p.label).append(' ')
                extractSpansSearchText(p.valueSpans, sb)
            }
            block.metrics.forEach { sb.append(it.label).append(' ').append(it.value).append(' ') }
            sb.append(block.flavorText).append(' ')
            extractSpansSearchText(block.notesSpans, sb)
        }
        is WikiBlock.Thd2TalentTree -> {
            sb.append(block.title).append(' ')
            block.tiers.forEach { t ->
                sb.append(t.level).append(' ')
                extractSpansSearchText(t.leftSpans, sb)
                extractSpansSearchText(t.rightSpans, sb)
            }
        }
        is WikiBlock.Thd2SkillBuild -> {
            block.rows.forEach { r ->
                sb.append(r.skillLabel).append(' ')
                r.levels.forEach { sb.append(it).append(' ') }
            }
        }
        is WikiBlock.ItemIconStrip -> {
            block.items.forEach { sb.append(it.name).append(' ') }
        }
        is WikiBlock.PluginBlock -> if (block.searchSummary.isNotBlank()) sb.append(block.searchSummary).append(' ')
        is WikiBlock.Divider -> Unit
    }
    return sb.toString()
}

internal fun buildLeadFeedItems(
    article: LoadedArticle?,
    tableSortStates: Map<String, DataTableSortState> = emptyMap()
): List<LeadFeedItem> {
    val leadBlocks = article?.leadBlocks.orEmpty()
    if (leadBlocks.isEmpty()) return emptyList()
    return buildList(leadBlocks.size) {
        leadBlocks.forEachIndexed { blkIdx, blk ->
            if (blk is WikiBlock.DataTable && DataTableChunkSplitter.shouldSplit(blk)) {
                val precomputedWidths = DataTableColumnLayoutCalculator.estimateNaturalColumnWidthsDp(blk)
                val tableKey = "lead_blk_$blkIdx"
                val sortState = tableSortStates[tableKey] ?: DataTableSortState()
                val chunks = DataTableChunkSplitter.splitForLazyFeed(blk, sortState)
                chunks.forEachIndexed { chunkIdx, chunkTable ->
                    add(
                        LeadFeedItem.TableChunk(
                            blockIndex = blkIdx,
                            chunkIndex = chunkIdx,
                            tableKey = tableKey,
                            chunkTable = chunkTable,
                            precomputedColumnWidthsDp = precomputedWidths,
                            sortState = sortState
                        )
                    )
                }
            } else {
                add(LeadFeedItem.Block(blockIndex = blkIdx, block = blk))
            }
        }
    }
}

internal fun buildSectionFeedItems(
    article: LoadedArticle?,
    collapsedSectionIndices: Set<String>,
    tableSortStates: Map<String, DataTableSortState> = emptyMap()
): List<SectionFeedItem> {
    val parsedSections = article?.parsedSections.orEmpty()
    return buildList {
        parsedSections.forEach { parsedSec ->
            val sec = parsedSec.section
            val isCollapsed = sec.index in collapsedSectionIndices
            add(
                SectionFeedItem.Header(
                    section = sec,
                    isCollapsed = isCollapsed,
                    blockCount = parsedSec.blocks.size
                )
            )
            if (!isCollapsed) {
                parsedSec.blocks.forEachIndexed { blkIdx, blk ->
                    if (blk is WikiBlock.DataTable && DataTableChunkSplitter.shouldSplit(blk)) {
                        val precomputedWidths = DataTableColumnLayoutCalculator.estimateNaturalColumnWidthsDp(blk)
                        val tableKey = "sec_${sec.index}_blk_$blkIdx"
                        val sortState = tableSortStates[tableKey] ?: DataTableSortState()
                        val chunks = DataTableChunkSplitter.splitForLazyFeed(blk, sortState)
                        chunks.forEachIndexed { chunkIdx, chunkTable ->
                            add(
                                SectionFeedItem.TableChunk(
                                    sectionIndex = sec.index,
                                    blockIndex = blkIdx,
                                    chunkIndex = chunkIdx,
                                    tableKey = tableKey,
                                    chunkTable = chunkTable,
                                    precomputedColumnWidthsDp = precomputedWidths,
                                    sortState = sortState
                                )
                            )
                        }
                    } else {
                        add(SectionFeedItem.Block(sec.index, blkIdx, blk))
                    }
                }
            }
        }
    }
}

internal fun buildFeedKeyToTocIndex(
    tocSections: List<WikiSection>,
    sectionFeedItems: List<SectionFeedItem>
): Map<String, Int> {
    if (tocSections.isEmpty() || sectionFeedItems.isEmpty()) return emptyMap()
    val map = LinkedHashMap<String, Int>(sectionFeedItems.size)
    var currentTocIdx = -1
    for (feedItem in sectionFeedItems) {
        when (feedItem) {
            is SectionFeedItem.Header -> {
                val matched = tocSections.indexOfFirst { sec ->
                    (sec.index.isNotBlank() && sec.index == feedItem.section.index) ||
                        (sec.anchor.isNotBlank() && sec.anchor == feedItem.section.anchor) ||
                        sec.title.equals(feedItem.section.title, ignoreCase = true)
                }
                if (matched >= 0) currentTocIdx = matched
            }
            is SectionFeedItem.Block -> {
                val blk = feedItem.block
                if (blk is WikiBlock.Heading && blk.text.isNotBlank()) {
                    val searchStart = (currentTocIdx + 1).coerceAtLeast(0)
                    val matchedForward = (searchStart until tocSections.size).firstOrNull { i ->
                        val sec = tocSections[i]
                        (blk.anchor.isNotBlank() && sec.anchor.equals(blk.anchor, ignoreCase = true)) ||
                            sec.title.trim().equals(blk.text.trim(), ignoreCase = true)
                    }
                    if (matchedForward != null) {
                        currentTocIdx = matchedForward
                    }
                }
            }
            is SectionFeedItem.TableChunk -> Unit
        }
        if (currentTocIdx >= 0) {
            map[feedItem.key] = currentTocIdx
        }
    }
    return map
}

internal fun buildArticleSearchEntries(
    data: LoadedArticle,
    tableSortStates: Map<String, DataTableSortState> = emptyMap()
): List<ArticleSearchEntry> {
    return buildList {
        data.leadBlocks.forEachIndexed { idx, blk ->
            if (blk is WikiBlock.DataTable && DataTableChunkSplitter.shouldSplit(blk)) {
                val sortState = tableSortStates["lead_blk_$idx"] ?: DataTableSortState()
                val chunks = DataTableChunkSplitter.splitForLazyFeed(blk, sortState)
                chunks.forEachIndexed { chunkIdx, chunkTable ->
                    val txt = extractBlockSearchText(chunkTable).trim()
                    if (txt.isNotEmpty()) {
                        add(ArticleSearchEntry("lead_${idx}_tbl_$chunkIdx", null, txt.lowercase()))
                    }
                }
            } else {
                val txt = extractBlockSearchText(blk).trim()
                if (txt.isNotEmpty()) {
                    add(ArticleSearchEntry("lead_$idx", null, txt.lowercase()))
                }
            }
        }
        data.parsedSections.forEach { parsedSec ->
            val secIdx = parsedSec.section.index
            if (parsedSec.section.title.isNotBlank()) {
                add(
                    ArticleSearchEntry(
                        itemKey = "sec_hdr_$secIdx",
                        sectionIndex = secIdx,
                        lowercaseText = parsedSec.section.title.lowercase()
                    )
                )
            }
            parsedSec.blocks.forEachIndexed { blkIdx, blk ->
                if (blk is WikiBlock.DataTable && DataTableChunkSplitter.shouldSplit(blk)) {
                    val sortState = tableSortStates["sec_${secIdx}_blk_$blkIdx"] ?: DataTableSortState()
                    val chunks = DataTableChunkSplitter.splitForLazyFeed(blk, sortState)
                    chunks.forEachIndexed { chunkIdx, chunkTable ->
                        val txt = extractBlockSearchText(chunkTable).trim()
                        if (txt.isNotEmpty()) {
                            add(ArticleSearchEntry("sec_${secIdx}_blk_${blkIdx}_tbl_$chunkIdx", secIdx, txt.lowercase()))
                        }
                    }
                } else {
                    val txt = extractBlockSearchText(blk).trim()
                    if (txt.isNotEmpty()) {
                        add(ArticleSearchEntry("sec_${secIdx}_blk_$blkIdx", secIdx, txt.lowercase()))
                    }
                }
            }
        }
    }
}

internal fun findOwningTopSection(
    data: LoadedArticle,
    sectionIndex: String? = null,
    anchor: String? = null,
    targetTitle: String? = null
): WikiSection? {
    val allSecs = data.sections
    if (allSecs.isEmpty()) return null
    val topSecs = data.parsedSections.map { it.section }.ifEmpty {
        val minLv = allSecs.minOf { it.level }
        allSecs.filter { it.level == minLv }.ifEmpty { allSecs }
    }
    val topIdxSet = topSecs.map { it.index }.toSet()

    val normAnchor = anchor?.takeIf { it.isNotBlank() }?.let(WikiTargetRef::normalizeAnchor)
    val normTitle = targetTitle?.takeIf { it.isNotBlank() }?.let(WikiTargetRef::normalizeAnchor)

    val matchedFullIdx = when {
        !sectionIndex.isNullOrBlank() -> allSecs.indexOfFirst { it.index == sectionIndex }
        normAnchor != null -> allSecs.indexOfFirst { s ->
            WikiTargetRef.normalizeAnchor(s.anchor) == normAnchor ||
                WikiTargetRef.normalizeAnchor(s.title) == normAnchor
        }.takeIf { it >= 0 } ?: if (normTitle != null) {
            allSecs.indexOfFirst { s -> WikiTargetRef.normalizeAnchor(s.title) == normTitle }
        } else -1
        normTitle != null -> allSecs.indexOfFirst { s ->
            WikiTargetRef.normalizeAnchor(s.title) == normTitle
        }
        else -> -1
    }
    if (matchedFullIdx < 0) return null
    for (i in matchedFullIdx downTo 0) {
        if (allSecs[i].index in topIdxSet) {
            return topSecs.firstOrNull { it.index == allSecs[i].index }
        }
    }
    return topSecs.firstOrNull()
}

internal fun computeLeadPrefix(
    data: LoadedArticle,
    isSandboxBannerVisible: Boolean
): Int = 1 +
    (if (data.isOfflineSnapshot) 1 else 0) +
    (if (data.revisionSnapshot != null) 1 else 0) +
    (if (isSandboxBannerVisible) 1 else 0) +
    (if (data.randomSourceCategory != null) 1 else 0) +
    (if (data.smwProperties.isNotEmpty()) 1 else 0)

internal fun resolvePendingScrollTarget(
    target: PendingScrollTarget,
    data: LoadedArticle,
    sectionFeedItems: List<SectionFeedItem>,
    collapsedSectionIndices: Set<String>,
    isSandboxBannerVisible: Boolean,
    leadFeedItems: List<LeadFeedItem> = buildLeadFeedItems(data)
): PendingScrollResolution {
    if (data.dialogueDoc != null || data.lyricsDoc != null || data.omakeDoc != null) {
        return PendingScrollResolution.Clear
    }

    val normAnchor = target.anchor?.takeIf { it.isNotBlank() }?.let(WikiTargetRef::normalizeAnchor)
    val normTitle = target.title?.takeIf { it.isNotBlank() }?.let(WikiTargetRef::normalizeAnchor)
    val leadPrefix = computeLeadPrefix(data, isSandboxBannerVisible)
    val sectionPrefix = leadPrefix + leadFeedItems.size

    val ownerTopSec = findOwningTopSection(
        data = data,
        sectionIndex = target.sectionIndex,
        anchor = target.anchor,
        targetTitle = target.title
    )

    // 1. Direct top-level section match (by explicit sectionIndex or top-level anchor/title)
    val isExplicitTopSec = !target.sectionIndex.isNullOrBlank() &&
        data.parsedSections.any { it.section.index == target.sectionIndex }
    val isAnchorTopSec = target.sectionIndex.isNullOrBlank() && ownerTopSec != null && (
        (normAnchor != null && (
            WikiTargetRef.normalizeAnchor(ownerTopSec.anchor) == normAnchor ||
                WikiTargetRef.normalizeAnchor(ownerTopSec.title) == normAnchor
            )) ||
            (normTitle != null && WikiTargetRef.normalizeAnchor(ownerTopSec.title) == normTitle)
        )

    if (isExplicitTopSec || isAnchorTopSec) {
        val targetSecIdx = if (isExplicitTopSec) target.sectionIndex else ownerTopSec?.index
        if (targetSecIdx != null && targetSecIdx in collapsedSectionIndices) {
            return PendingScrollResolution.ExpandSection(targetSecIdx)
        }
        val feedIdx = sectionFeedItems.indexOfFirst {
            it is SectionFeedItem.Header && it.section.index == targetSecIdx
        }
        if (feedIdx >= 0) {
            return PendingScrollResolution.ScrollTo(sectionPrefix + feedIdx)
        }
    }

    // 2. Match a heading inside lead blocks (section 0)
    if (normAnchor != null || normTitle != null) {
        val leadMatchIdx = leadFeedItems.indexOfFirst { item ->
            val blk = (item as? LeadFeedItem.Block)?.block
            blk is WikiBlock.Heading && (
                (normAnchor != null && (
                    WikiTargetRef.normalizeAnchor(blk.anchor) == normAnchor ||
                        WikiTargetRef.normalizeAnchor(blk.text) == normAnchor
                    )) ||
                    (normTitle != null && WikiTargetRef.normalizeAnchor(blk.text) == normTitle)
                )
        }
        if (leadMatchIdx >= 0) {
            return PendingScrollResolution.ScrollTo(leadPrefix + leadMatchIdx)
        }
    }

    // 3. Match a sub-heading (h3/h4/h5/h6) across full parsed sections (auto-expanding if collapsed)
    fun matchesHeading(blk: WikiBlock): Boolean {
        if (blk !is WikiBlock.Heading) return false
        val blkAnchor = WikiTargetRef.normalizeAnchor(blk.anchor)
        val blkText = WikiTargetRef.normalizeAnchor(blk.text)
        return (normAnchor != null && (blkAnchor == normAnchor || blkText == normAnchor)) ||
            (normTitle != null && blkText == normTitle)
    }

    val matchingParsedSec = if (ownerTopSec != null &&
        data.parsedSections.any { it.section.index == ownerTopSec.index && it.blocks.any(::matchesHeading) }
    ) {
        ownerTopSec.index
    } else {
        data.parsedSections.firstOrNull { it.blocks.any(::matchesHeading) }?.section?.index
    }
    if (matchingParsedSec != null && matchingParsedSec in collapsedSectionIndices) {
        return PendingScrollResolution.ExpandSection(matchingParsedSec)
    }

    val scopedFeedIdx = if (ownerTopSec != null) {
        sectionFeedItems.indexOfFirst { item ->
            item is SectionFeedItem.Block &&
                item.sectionIndex == ownerTopSec.index &&
                matchesHeading(item.block)
        }
    } else -1

    val anyFeedIdx = if (scopedFeedIdx >= 0) {
        scopedFeedIdx
    } else {
        sectionFeedItems.indexOfFirst { item ->
            item is SectionFeedItem.Block && matchesHeading(item.block)
        }
    }

    if (anyFeedIdx >= 0) {
        return PendingScrollResolution.ScrollTo(sectionPrefix + anyFeedIdx)
    }

    // 4. Match arbitrary DOM anchors (<table id="...">, <tr id="...">, {{anchor|...}}, headings inside collapsibles)
    val anchorTarget = normAnchor?.let { data.anchorTargets[it] }
        ?: normTitle?.let { data.anchorTargets[it] }
    if (anchorTarget != null) {
        when (anchorTarget) {
            is WikiAnchorTarget.LeadBlock -> {
                val leadIdx = leadFeedItems.indexOfFirst { it.blockIndex == anchorTarget.blockIndex }
                if (leadIdx >= 0) {
                    return PendingScrollResolution.ScrollTo(leadPrefix + leadIdx)
                }
            }
            is WikiAnchorTarget.SectionHeader -> {
                if (anchorTarget.sectionIndex in collapsedSectionIndices) {
                    return PendingScrollResolution.ExpandSection(anchorTarget.sectionIndex)
                }
                val idx = sectionFeedItems.indexOfFirst {
                    it is SectionFeedItem.Header && it.section.index == anchorTarget.sectionIndex
                }
                if (idx >= 0) {
                    return PendingScrollResolution.ScrollTo(sectionPrefix + idx)
                }
            }
            is WikiAnchorTarget.SectionBlock -> {
                if (anchorTarget.sectionIndex in collapsedSectionIndices) {
                    return PendingScrollResolution.ExpandSection(anchorTarget.sectionIndex)
                }
                val idx = sectionFeedItems.indexOfFirst {
                    (it is SectionFeedItem.Block &&
                        it.sectionIndex == anchorTarget.sectionIndex &&
                        it.blockIndex == anchorTarget.blockIndex) ||
                        (it is SectionFeedItem.TableChunk &&
                            it.sectionIndex == anchorTarget.sectionIndex &&
                            it.blockIndex == anchorTarget.blockIndex)
                }
                if (idx >= 0) {
                    return PendingScrollResolution.ScrollTo(sectionPrefix + idx)
                }
            }
        }
    }

    // 5. Fallback to owning top-level section header if present
    if (ownerTopSec != null) {
        val headerIdx = sectionFeedItems.indexOfFirst {
            it is SectionFeedItem.Header && it.section.index == ownerTopSec.index
        }
        if (headerIdx >= 0) {
            return PendingScrollResolution.ScrollTo(sectionPrefix + headerIdx)
        }
    }

    // 6. Full page is already parsed; clear unmatched target cleanly
    return PendingScrollResolution.Clear
}

internal fun resolveSearchScrollIndex(
    targetKey: String,
    data: LoadedArticle,
    sectionFeedItems: List<SectionFeedItem>,
    isSandboxBannerVisible: Boolean,
    leadFeedItems: List<LeadFeedItem> = buildLeadFeedItems(data)
): Int {
    val leadPrefix = computeLeadPrefix(data, isSandboxBannerVisible)
    val sectionPrefix = leadPrefix + leadFeedItems.size

    return if (targetKey.startsWith("lead_")) {
        val exactIdx = leadFeedItems.indexOfFirst { it.key == targetKey }
        if (exactIdx >= 0) {
            leadPrefix + exactIdx
        } else {
            val leadBlkIdx = targetKey.removePrefix("lead_").toIntOrNull()
            val blkMatchIdx = if (leadBlkIdx != null) {
                leadFeedItems.indexOfFirst { it.blockIndex == leadBlkIdx }
            } else -1
            if (blkMatchIdx >= 0) leadPrefix + blkMatchIdx else -1
        }
    } else {
        val exactIdx = sectionFeedItems.indexOfFirst { it.key == targetKey }
        if (exactIdx >= 0) {
            sectionPrefix + exactIdx
        } else {
            val prefixMatchIdx = sectionFeedItems.indexOfFirst {
                it is SectionFeedItem.TableChunk && it.key.startsWith("${targetKey}_tbl_")
            }
            if (prefixMatchIdx >= 0) sectionPrefix + prefixMatchIdx else -1
        }
    }
}

internal fun isSandboxArticleTitle(title: String): Boolean {
    val normalized = title.trim().replace('_', ' ')
    return normalized.equals("沙盒", ignoreCase = true) ||
        normalized.equals("THBWiki:沙盒", ignoreCase = true) ||
        normalized.endsWith("/沙盒", ignoreCase = true) ||
        normalized.endsWith(":沙盒", ignoreCase = true)
}

internal fun isAudioFilePath(text: String?): Boolean {
    if (text.isNullOrBlank()) return false
    val lower = text.substringBefore("?").lowercase()
    return lower.endsWith(".mp3") ||
        lower.endsWith(".ogg") ||
        lower.endsWith(".wav") ||
        lower.endsWith(".m4a") ||
        lower.endsWith(".flac") ||
        lower.endsWith(".aac") ||
        lower.endsWith(".opus") ||
        lower.endsWith(".mid") ||
        lower.endsWith(".midi")
}

internal fun copyArticleShortUrlToClipboard(
    context: Context,
    summary: WikiPageSummary,
    parsedRequestRef: WikiTargetRef
): String {
    val url = if (parsedRequestRef.hasQueryParams) {
        ThbWikiSiteConfig.articleUrl(summary.title, parsedRequestRef.queryParams)
    } else {
        summary.shortUrl ?: ThbWikiSiteConfig.articleUrl(summary.title)
    }
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("THBWiki 网址", url))
    return url
}

internal fun shareArticleViaChooser(
    context: Context,
    summary: WikiPageSummary,
    parsedRequestRef: WikiTargetRef
) {
    val shareUrl = if (parsedRequestRef.hasQueryParams) {
        ThbWikiSiteConfig.articleUrl(summary.title, parsedRequestRef.queryParams)
    } else {
        summary.shortUrl ?: ThbWikiSiteConfig.articleUrl(summary.title)
    }
    val shareText = "${summary.displayTitle}\n$shareUrl"
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, summary.displayTitle)
        putExtra(Intent.EXTRA_TEXT, shareText)
    }
    context.startActivity(Intent.createChooser(intent, "分享 THBWiki 词条"))
}

internal fun enqueueArticleFileDownload(
    context: Context,
    url: String,
    displayName: String
): Pair<Boolean, String> {
    val cleanName = displayName
        .removePrefix("文件:")
        .removePrefix("File:")
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .ifBlank { "thbwiki_file" }
    val enqueued = runCatching {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            ?: return@runCatching false
        val req = DownloadManager.Request(Uri.parse(url))
            .setTitle(cleanName)
            .setDescription("来自 THBWiki")
            .addRequestHeader("User-Agent", ThbWikiSiteConfig.USER_AGENT)
            .addRequestHeader("Referer", ThbWikiSiteConfig.REFERER)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, cleanName)
        dm.enqueue(req)
        true
    }.getOrDefault(false)

    if (!enqueued) {
        ExternalBrowserLauncher.openInExternalBrowser(context, url)
    }
    return enqueued to cleanName
}

internal suspend fun extractArticleHeroAccentColor(
    context: Context,
    imageUrl: String
): Color? = withContext(Dispatchers.IO) {
    runCatching {
        val loader = ImageLoader(context)
        val req = ImageRequest.Builder(context)
            .data(imageUrl)
            .allowHardware(false)
            .size(64)
            .build()
        val res = loader.execute(req)
        val bmp = (res.drawable as? BitmapDrawable)?.bitmap
        bmp?.let { extractDominantAccentColor(it) }
    }.getOrNull()
}
