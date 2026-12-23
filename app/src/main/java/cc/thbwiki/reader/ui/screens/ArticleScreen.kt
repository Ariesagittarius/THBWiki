package cc.thbwiki.reader.ui.screens

import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Festival
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.SupportingPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberSupportingPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlin.math.hypot
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.BilingualEntry
import cc.thbwiki.reader.data.model.CategoryMembersPage
import cc.thbwiki.reader.data.model.CommentThreadNode
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.buildCommentThreads
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.ListItemNode
import cc.thbwiki.reader.data.model.NavboxGroup
import cc.thbwiki.reader.data.model.WikiAnchorTarget
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiFootnote
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.model.WikiNamespace
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.repository.LoadedArticle
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.components.DialogueReaderContent
import cc.thbwiki.reader.ui.components.ExpressiveCategoryChip
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.FullscreenImageViewerDialog
import cc.thbwiki.reader.ui.components.InlineAudioPlayerBar
import cc.thbwiki.reader.ui.components.LyricsReaderContent
import cc.thbwiki.reader.ui.components.NamespacePill
import cc.thbwiki.reader.ui.components.OmakeReaderContent
import cc.thbwiki.reader.ui.components.TouhouStarSectionHeader
import cc.thbwiki.reader.ui.components.WikiBlockView
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.components.rememberSmoothBottomSheetNestedScroll
import cc.thbwiki.reader.ui.theme.ThemeColorSwatchRow
import coil.compose.AsyncImage
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import cc.thbwiki.reader.ui.components.claritySafeHazeBackdrop
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class CachedArticleSession(
    val article: LoadedArticle,
    val popularComments: List<FlowThreadComment>,
    val latestComments: List<FlowThreadComment>,
    val commentsLoaded: Boolean,
    val categoryMembers: CategoryMembersPage?,
    val revealedHeimuIds: Set<String>,
    val collapsedSectionIndices: Set<String>,
    val extractedHeroSeed: Color?,
    val firstVisibleItemIndex: Int,
    val firstVisibleItemScrollOffset: Int,
    val cachedAtMs: Long
)

/**
 * Bounded LRU in-memory session cache for recently visited full-page articles.
 * Keeps up to [MAX_ENTRIES] articles (default 8) warm with their complete parsed AST,
 * comments, collapsed section state, theme seed, and exact scroll position so back-navigation
 * between linked articles is instantaneous without unbounded memory growth.
 */
internal object ArticleSessionCache {
    private const val MAX_ENTRIES = 8
    private const val TTL_MS = 30L * 60L * 1000L // 30 minutes soft freshness window

    private val lock = Any()
    private val cache = object : LinkedHashMap<String, CachedArticleSession>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedArticleSession>?): Boolean {
            return size > MAX_ENTRIES
        }
    }

    private fun normalizeKey(title: String): String =
        WikiTargetRef.parse(title).pageTitle.trim().replace(' ', '_')

    fun get(title: String): CachedArticleSession? = synchronized(lock) {
        val key = normalizeKey(title)
        val entry = cache[key] ?: return null
        if (System.currentTimeMillis() - entry.cachedAtMs > TTL_MS) {
            cache.remove(key)
            return null
        }
        entry
    }

    fun put(title: String, session: CachedArticleSession) = synchronized(lock) {
        cache[normalizeKey(title)] = session
    }

    fun remove(title: String) {
        synchronized(lock) {
            cache.remove(normalizeKey(title))
        }
    }
}

@Composable
private fun ArticleEntranceReveal(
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

private data class PendingScrollTarget(
    val sectionIndex: String? = null,
    val anchor: String? = null,
    val title: String? = null,
    val requestId: Long = System.nanoTime()
)

private sealed interface SectionFeedItem {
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
}

private data class ArticleSearchEntry(
    val itemKey: String,
    val sectionIndex: String?,
    val lowercaseText: String
)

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

private fun extractBlockSearchText(block: WikiBlock, sb: StringBuilder = StringBuilder()): String {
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
        is WikiBlock.Divider -> Unit
    }
    return sb.toString()
}

private data class SamePageJumpNode(
    val label: String,
    val sectionIndex: String?,
    val anchor: String?,
    val returnScrollIndex: Int,
    val returnScrollOffset: Int
)

private data class BreadcrumbUiItem(
    val label: String,
    val isCurrent: Boolean,
    val isSamePage: Boolean = false,
    val onClick: () -> Unit
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArticleScreen(
    title: String,
    repository: WikiRepository,
    originLabel: String = "首页",
    breadcrumbs: List<String> = emptyList(),
    onReturnToOrigin: () -> Unit = {},
    onBreadcrumbClick: (Int) -> Unit = {},
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onPivotSemanticSearch: ((cc.thbwiki.reader.data.model.SmwPivotRequest) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val parsedRequestRef = remember(title) { WikiTargetRef.parse(title) }
    val cleanRequestTitle = parsedRequestRef.pageTitle.ifBlank { title.trim() }
    val cachedSession = remember(title) { ArticleSessionCache.get(title) }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (parsedRequestRef.fragment != null) 0 else (cachedSession?.firstVisibleItemIndex ?: 0),
        initialFirstVisibleItemScrollOffset = if (parsedRequestRef.fragment != null) 0 else (cachedSession?.firstVisibleItemScrollOffset ?: 0)
    )
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingScrollTarget by remember(title) {
        mutableStateOf(
            parsedRequestRef.fragment?.let { frag ->
                PendingScrollTarget(anchor = frag, title = frag)
            }
        )
    }

    val fontScale by repository.preferences.fontScale.collectAsState(initial = 1.0f)
    val themeSeedIndex by repository.preferences.themeSeedIndex.collectAsState(initial = 0)
    val themeMode by repository.preferences.themeMode.collectAsState(initial = 0)
    val linkOpenMode by repository.preferences.linkOpenMode.collectAsState(initial = 0)
    val linkModeFabEnabled by repository.preferences.linkModeFabEnabled.collectAsState(initial = false)
    val linkModeFabXFraction by repository.preferences.linkModeFabXFraction.collectAsState(initial = 1f)
    val linkModeFabYFraction by repository.preferences.linkModeFabYFraction.collectAsState(initial = 0.58f)
    val haptic = LocalHapticFeedback.current
    val headingWeightOffset by repository.preferences.headingWeightOffset.collectAsState(initial = 0)
    val bodyWeightOffset by repository.preferences.bodyWeightOffset.collectAsState(initial = 0)
    val immersiveThemeEnabled by repository.preferences.immersiveThemeEnabled.collectAsState(initial = false)
    var extractedHeroSeed by remember(title) { mutableStateOf<Color?>(cachedSession?.extractedHeroSeed) }

    var article by remember(title) { mutableStateOf<LoadedArticle?>(cachedSession?.article) }
    var showSemanticSheet by remember { mutableStateOf(false) }
    var isLoading by remember(title) { mutableStateOf(cachedSession == null) }
    var errorMsg by remember(title) { mutableStateOf<String?>(null) }

    var revealedHeimuIds by remember(title) { mutableStateOf<Set<String>>(cachedSession?.revealedHeimuIds ?: emptySet()) }
    var collapsedSectionIndices by remember(title) {
        mutableStateOf<Set<String>>(cachedSession?.collapsedSectionIndices ?: emptySet())
    }

    // In-page full-article search (lazy-indexed on Dispatchers.Default only when opened)
    var showSearchBar by remember(title) { mutableStateOf(false) }
    var searchQuery by remember(title) { mutableStateOf("") }
    var activeSearchHitIndex by remember(title) { mutableIntStateOf(0) }
    var searchEntries by remember(title) { mutableStateOf<List<ArticleSearchEntry>>(emptyList()) }
    var pendingSearchScrollKey by remember(title) { mutableStateOf<String?>(null) }

    // Inline FlowThread comments
    var popularComments by remember(title) { mutableStateOf<List<FlowThreadComment>>(cachedSession?.popularComments ?: emptyList()) }
    var latestComments by remember(title) { mutableStateOf<List<FlowThreadComment>>(cachedSession?.latestComments ?: emptyList()) }
    var commentsLoaded by remember(title) { mutableStateOf(cachedSession?.commentsLoaded ?: false) }
    var isLoadingComments by remember(title) { mutableStateOf(false) }

    // Category (NS 14) members & pagination
    var categoryMembers by remember(title) { mutableStateOf<CategoryMembersPage?>(cachedSession?.categoryMembers) }
    var isLoadingMoreCategory by remember(title) { mutableStateOf(false) }

    // Overlays
    var viewerImage by remember { mutableStateOf<GalleryImage?>(null) }
    var activeFootnote by remember { mutableStateOf<WikiFootnote?>(null) }
    var showTocSheet by remember { mutableStateOf(false) }
    var showCommentsSheet by remember { mutableStateOf(false) }
    var commentTabIndex by rememberSaveable(title) { mutableIntStateOf(0) }
    var showNavboxSheet by remember { mutableStateOf(false) }
    var showFontSheet by remember { mutableStateOf(false) }

    val resolvedTitle = article?.summary?.title ?: cleanRequestTitle
    val navboxes = article?.navboxes.orEmpty()
    val isDslArticle = article?.let {
        it.dialogueDoc != null || it.lyricsDoc != null || it.omakeDoc != null
    } == true
    val isFavorite by repository.observeIsFavorite(resolvedTitle).collectAsState(initial = false)
    val showBackToTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 2 } }
    val showStickyBar by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 280 }
    }

    fun handleFootnoteClick(fnId: String) {
        val footnotesMap = article?.footnotes.orEmpty()
        val decoded = WikiTargetRef.decodeFragment(fnId)
        val found = footnotesMap[decoded]
            ?: footnotesMap[fnId]
            ?: footnotesMap.entries.firstOrNull {
                it.key.equals(decoded, ignoreCase = true) || it.key.endsWith("_$decoded")
            }?.value
        if (found != null) {
            activeFootnote = found
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("未找到对应参考注释")
            }
        }
    }

    fun saveSessionSnapshot() {
        val data = article ?: return
        ArticleSessionCache.put(
            title = title,
            session = CachedArticleSession(
                article = data,
                popularComments = popularComments,
                latestComments = latestComments,
                commentsLoaded = commentsLoaded,
                categoryMembers = categoryMembers,
                revealedHeimuIds = revealedHeimuIds,
                collapsedSectionIndices = collapsedSectionIndices,
                extractedHeroSeed = extractedHeroSeed,
                firstVisibleItemIndex = listState.firstVisibleItemIndex,
                firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                cachedAtMs = System.currentTimeMillis()
            )
        )
    }

    fun loadCommentsIfNeeded(data: LoadedArticle) {
        if (!commentsLoaded && !isLoadingComments && data.summary.pageId > 0) {
            scope.launch {
                isLoadingComments = true
                val (pop, posts) = repository.loadComments(data.summary.pageId)
                popularComments = pop
                latestComments = posts
                commentsLoaded = true
                isLoadingComments = false
                saveSessionSnapshot()
            }
        }
    }

    fun findOwningTopSection(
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

    fun loadArticle(forceRefresh: Boolean = false) {
        if (forceRefresh) {
            ArticleSessionCache.remove(title)
            repository.evictArticleCache(title)
        }
        scope.launch {
            isLoading = true
            errorMsg = null
            collapsedSectionIndices = emptySet()
            searchEntries = emptyList()
            popularComments = emptyList()
            latestComments = emptyList()
            commentsLoaded = false
            runCatching {
                repository.loadArticle(title, forceRefresh = forceRefresh)
            }.onSuccess { data ->
                article = data
                categoryMembers = data.categoryMembers
                isLoading = false
                val targetAnchor = parsedRequestRef.fragment ?: data.initialAnchor
                if (!targetAnchor.isNullOrBlank()) {
                    pendingScrollTarget = PendingScrollTarget(anchor = targetAnchor, title = targetAnchor)
                }
                saveSessionSnapshot()
                loadCommentsIfNeeded(data)
            }.onFailure { e ->
                val friendly = cc.thbwiki.reader.data.network.NetworkErrorFormatter.format(e, "词条「$cleanRequestTitle」")
                errorMsg = "${friendly.title}\n${friendly.reason}\n${friendly.hint}"
                isLoading = false
            }
        }
    }

    LaunchedEffect(title) {
        val restored = article
        if (restored == null) {
            loadArticle()
        } else {
            // Restored instantly from bounded LRU session cache; only load comments if not yet fetched
            val targetAnchor = parsedRequestRef.fragment ?: restored.initialAnchor
            if (!targetAnchor.isNullOrBlank()) {
                pendingScrollTarget = PendingScrollTarget(anchor = targetAnchor, title = targetAnchor)
            }
            loadCommentsIfNeeded(restored)
        }
    }

    androidx.compose.runtime.DisposableEffect(title) {
        onDispose {
            saveSessionSnapshot()
        }
    }

    fun copyShortUrl() {
        val summary = article?.summary ?: return
        val url = summary.shortUrl ?: cc.thbwiki.reader.data.network.ThbWikiSiteConfig.articleUrl(summary.title)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("THBWiki 短网址", url))
        scope.launch {
            snackbarHostState.showSnackbar("已复制短网址：$url")
        }
    }

    fun shareCurrentArticle() {
        val summary = article?.summary ?: return
        val shareUrl = summary.shortUrl ?: cc.thbwiki.reader.data.network.ThbWikiSiteConfig.articleUrl(summary.title)
        val shareText = "${summary.displayTitle}\n$shareUrl"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, summary.displayTitle)
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        context.startActivity(Intent.createChooser(intent, "分享 THBWiki 词条"))
    }

    fun openExternalUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    fun downloadFile(url: String, displayName: String) {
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
                .addRequestHeader("User-Agent", cc.thbwiki.reader.data.network.ThbWikiSiteConfig.USER_AGENT)
                .addRequestHeader("Referer", cc.thbwiki.reader.data.network.ThbWikiSiteConfig.REFERER)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, cleanName)
            dm.enqueue(req)
            true
        }.getOrDefault(false)

        if (enqueued) {
            scope.launch { snackbarHostState.showSnackbar("已开始下载：$cleanName") }
        } else {
            openExternalUrl(url)
            scope.launch { snackbarHostState.showSnackbar("已在浏览器中打开下载：$cleanName") }
        }
    }

    // Full-page TOC & flattened block-level feed (with section collapse/expand support)
    val tocSections = remember(article) {
        val data = article ?: return@remember emptyList()
        data.sections.ifEmpty { data.parsedSections.map { it.section } }
    }

    val sectionFeedItems = remember(article, collapsedSectionIndices) {
        val parsedSections = article?.parsedSections.orEmpty()
        buildList {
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
                        add(SectionFeedItem.Block(sec.index, blkIdx, blk))
                    }
                }
            }
        }
    }

    // Build in-page search index off the main thread only when the user opens in-page search
    LaunchedEffect(showSearchBar, article) {
        val data = article
        if (!showSearchBar || data == null || isDslArticle) return@LaunchedEffect
        if (searchEntries.isNotEmpty()) return@LaunchedEffect
        searchEntries = withContext(Dispatchers.Default) {
            buildList {
                data.leadBlocks.forEachIndexed { idx, blk ->
                    val txt = extractBlockSearchText(blk).trim()
                    if (txt.isNotEmpty()) {
                        add(ArticleSearchEntry("lead_$idx", null, txt.lowercase()))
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
                        val txt = extractBlockSearchText(blk).trim()
                        if (txt.isNotEmpty()) {
                            add(ArticleSearchEntry("sec_${secIdx}_blk_$blkIdx", secIdx, txt.lowercase()))
                        }
                    }
                }
            }
        }
    }

    val trimmedSearchQuery = searchQuery.trim()
    val searchHits = remember(trimmedSearchQuery, searchEntries) {
        if (trimmedSearchQuery.isEmpty()) emptyList()
        else {
            val needle = trimmedSearchQuery.lowercase()
            searchEntries.filter { it.lowercaseText.contains(needle) }
        }
    }
    val safeSearchHitIdx = if (searchHits.isEmpty()) 0 else activeSearchHitIndex.coerceIn(0, searchHits.lastIndex)
    val activeSearchHitKey = if (showSearchBar && searchHits.isNotEmpty()) {
        searchHits[safeSearchHitIdx].itemKey
    } else null

    LaunchedEffect(trimmedSearchQuery, searchHits.size) {
        activeSearchHitIndex = 0
        if (showSearchBar && searchHits.isNotEmpty()) {
            val hit = searchHits.first()
            if (hit.sectionIndex != null && hit.sectionIndex in collapsedSectionIndices) {
                collapsedSectionIndices = collapsedSectionIndices - hit.sectionIndex
            }
            pendingSearchScrollKey = hit.itemKey
        }
    }

    fun navigateSearchHit(delta: Int) {
        if (searchHits.isEmpty()) return
        val next = (safeSearchHitIdx + delta + searchHits.size) % searchHits.size
        activeSearchHitIndex = next
        val hit = searchHits[next]
        if (hit.sectionIndex != null && hit.sectionIndex in collapsedSectionIndices) {
            collapsedSectionIndices = collapsedSectionIndices - hit.sectionIndex
        }
        pendingSearchScrollKey = hit.itemKey
    }

    var activeScrollJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val samePageHops = remember(title) { androidx.compose.runtime.mutableStateListOf<SamePageJumpNode>() }
    var isBreadcrumbDismissed by rememberSaveable(title) { mutableStateOf(false) }

    fun recordSamePageJump(label: String, sectionIndex: String?, anchor: String?) {
        val cleanLabel = label.trim().removePrefix("#")
        if (cleanLabel.isBlank()) return
        isBreadcrumbDismissed = false
        val last = samePageHops.lastOrNull()
        if (last?.label != cleanLabel) {
            samePageHops.add(
                SamePageJumpNode(
                    label = cleanLabel,
                    sectionIndex = sectionIndex?.takeIf { it.isNotBlank() },
                    anchor = anchor?.takeIf { it.isNotBlank() },
                    returnScrollIndex = listState.firstVisibleItemIndex,
                    returnScrollOffset = listState.firstVisibleItemScrollOffset
                )
            )
        }
    }

    fun scrollToSection(sectionIndex: String, anchor: String = "", targetTitle: String = "", recordJump: Boolean = true) {
        if (recordJump) {
            recordSamePageJump(
                label = targetTitle.ifBlank { anchor },
                sectionIndex = sectionIndex,
                anchor = anchor.ifBlank { targetTitle }
            )
        }
        pendingScrollTarget = PendingScrollTarget(
            sectionIndex = sectionIndex,
            anchor = anchor.ifBlank { targetTitle },
            title = targetTitle
        )
    }

    fun scrollToAnchor(anchor: String, recordJump: Boolean = true) {
        val clean = anchor.trim()
        if (clean.isNotEmpty()) {
            if (recordJump) {
                recordSamePageJump(label = clean, sectionIndex = null, anchor = clean)
            }
            pendingScrollTarget = PendingScrollTarget(anchor = clean, title = clean)
        }
    }

    fun restoreScrollPosition(index: Int, offset: Int) {
        pendingScrollTarget = null
        activeScrollJob?.cancel()
        activeScrollJob = scope.launch {
            androidx.compose.runtime.withFrameNanos { }
            listState.animateScrollToItem(index.coerceAtLeast(0), offset.coerceAtLeast(0))
        }
    }

    val effectiveArticleTrail = remember(breadcrumbs, title, article?.summary?.displayTitle) {
        if (breadcrumbs.isNotEmpty()) {
            breadcrumbs
        } else {
            listOf(article?.summary?.displayTitle ?: WikiTargetRef.parse(title).pageTitle.ifBlank { title })
        }
    }

    val displayBreadcrumbs = buildList {
        add(
            BreadcrumbUiItem(
                label = originLabel.ifBlank { "返回" },
                isCurrent = false,
                onClick = {
                    samePageHops.clear()
                    onReturnToOrigin()
                }
            )
        )
        effectiveArticleTrail.forEachIndexed { idx, articleLabel ->
            val isLastArticle = idx == effectiveArticleTrail.lastIndex
            val isCurrent = isLastArticle && samePageHops.isEmpty()
            add(
                BreadcrumbUiItem(
                    label = articleLabel,
                    isCurrent = isCurrent,
                    onClick = {
                        if (isLastArticle) {
                            val firstHop = samePageHops.firstOrNull()
                            samePageHops.clear()
                            if (firstHop != null) {
                                restoreScrollPosition(firstHop.returnScrollIndex, firstHop.returnScrollOffset)
                            }
                        } else {
                            samePageHops.clear()
                            onBreadcrumbClick(idx)
                        }
                    }
                )
            )
        }
        samePageHops.forEachIndexed { hopIdx, hop ->
            val isCurrent = hopIdx == samePageHops.lastIndex
            add(
                BreadcrumbUiItem(
                    label = "#${hop.label}",
                    isCurrent = isCurrent,
                    isSamePage = true,
                    onClick = {
                        if (!isCurrent) {
                            val nextHop = samePageHops.getOrNull(hopIdx + 1)
                            while (samePageHops.size > hopIdx + 1) {
                                samePageHops.removeAt(samePageHops.lastIndex)
                            }
                            if (nextHop != null) {
                                restoreScrollPosition(nextHop.returnScrollIndex, nextHop.returnScrollOffset)
                            } else if (!hop.sectionIndex.isNullOrBlank()) {
                                scrollToSection(hop.sectionIndex, hop.anchor.orEmpty(), hop.label, recordJump = false)
                            } else if (!hop.anchor.isNullOrBlank()) {
                                scrollToAnchor(hop.anchor, recordJump = false)
                            }
                        }
                    }
                )
            )
        }
    }
    val showBreadcrumbBar = !isBreadcrumbDismissed && displayBreadcrumbs.size >= 2

    fun handleWikiLinkClick(rawTarget: String) {
        val ref = WikiTargetRef.parse(rawTarget)
        val samePage = ref.isSamePageAnchor || (
            !ref.fragment.isNullOrBlank() && (
                ref.pageTitle.equals(resolvedTitle, ignoreCase = true) ||
                    ref.pageTitle.equals(cleanRequestTitle, ignoreCase = true)
                )
            )
        if (samePage && !ref.fragment.isNullOrBlank()) {
            scrollToAnchor(ref.fragment)
        } else {
            onOpenArticle(rawTarget)
        }
    }

    // Deterministic, pixel-exact TOC & #anchor scroll engine across the full-page LazyColumn feed
    LaunchedEffect(pendingScrollTarget, sectionFeedItems, article) {
        val target = pendingScrollTarget ?: return@LaunchedEffect
        val data = article ?: return@LaunchedEffect
        if (data.dialogueDoc != null || data.lyricsDoc != null || data.omakeDoc != null) {
            pendingScrollTarget = null
            return@LaunchedEffect
        }

        val normAnchor = target.anchor?.takeIf { it.isNotBlank() }?.let(WikiTargetRef::normalizeAnchor)
        val normTitle = target.title?.takeIf { it.isNotBlank() }?.let(WikiTargetRef::normalizeAnchor)
        val leadPrefix = 1 +
            (if (data.randomSourceCategory != null) 1 else 0) +
            (if (data.smwProperties.isNotEmpty()) 1 else 0)
        val sectionPrefix = leadPrefix + data.leadBlocks.size
        val topBarClearancePx = with(density) { -84.dp.roundToPx() }

        // Dispatch scroll on composable `scope` so clearing `pendingScrollTarget = null` never cancels animation
        fun dispatchScroll(targetIndex: Int) {
            pendingScrollTarget = null
            activeScrollJob?.cancel()
            activeScrollJob = scope.launch {
                androidx.compose.runtime.withFrameNanos { }
                listState.animateScrollToItem(targetIndex.coerceAtLeast(0), topBarClearancePx)
            }
        }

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
                collapsedSectionIndices = collapsedSectionIndices - targetSecIdx
                return@LaunchedEffect
            }
            val feedIdx = sectionFeedItems.indexOfFirst {
                it is SectionFeedItem.Header && it.section.index == targetSecIdx
            }
            if (feedIdx >= 0) {
                dispatchScroll(sectionPrefix + feedIdx)
                return@LaunchedEffect
            }
        }

        // 2. Match a heading inside lead blocks (section 0)
        if (normAnchor != null || normTitle != null) {
            val leadMatchIdx = data.leadBlocks.indexOfFirst { blk ->
                blk is WikiBlock.Heading && (
                    (normAnchor != null && (
                        WikiTargetRef.normalizeAnchor(blk.anchor) == normAnchor ||
                            WikiTargetRef.normalizeAnchor(blk.text) == normAnchor
                        )) ||
                        (normTitle != null && WikiTargetRef.normalizeAnchor(blk.text) == normTitle)
                    )
            }
            if (leadMatchIdx >= 0) {
                dispatchScroll(leadPrefix + leadMatchIdx)
                return@LaunchedEffect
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
            collapsedSectionIndices = collapsedSectionIndices - matchingParsedSec
            return@LaunchedEffect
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
            dispatchScroll(sectionPrefix + anyFeedIdx)
            return@LaunchedEffect
        }

        // 4. Match arbitrary DOM anchors (<table id="...">, <tr id="...">, {{anchor|...}}, headings inside collapsibles)
        val anchorTarget = normAnchor?.let { data.anchorTargets[it] }
            ?: normTitle?.let { data.anchorTargets[it] }
        if (anchorTarget != null) {
            when (anchorTarget) {
                is WikiAnchorTarget.LeadBlock -> {
                    dispatchScroll(leadPrefix + anchorTarget.blockIndex)
                    return@LaunchedEffect
                }
                is WikiAnchorTarget.SectionHeader -> {
                    if (anchorTarget.sectionIndex in collapsedSectionIndices) {
                        collapsedSectionIndices = collapsedSectionIndices - anchorTarget.sectionIndex
                        return@LaunchedEffect
                    }
                    val idx = sectionFeedItems.indexOfFirst {
                        it is SectionFeedItem.Header && it.section.index == anchorTarget.sectionIndex
                    }
                    if (idx >= 0) {
                        dispatchScroll(sectionPrefix + idx)
                        return@LaunchedEffect
                    }
                }
                is WikiAnchorTarget.SectionBlock -> {
                    if (anchorTarget.sectionIndex in collapsedSectionIndices) {
                        collapsedSectionIndices = collapsedSectionIndices - anchorTarget.sectionIndex
                        return@LaunchedEffect
                    }
                    val idx = sectionFeedItems.indexOfFirst {
                        it is SectionFeedItem.Block &&
                            it.sectionIndex == anchorTarget.sectionIndex &&
                            it.blockIndex == anchorTarget.blockIndex
                    }
                    if (idx >= 0) {
                        dispatchScroll(sectionPrefix + idx)
                        return@LaunchedEffect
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
                dispatchScroll(sectionPrefix + headerIdx)
                return@LaunchedEffect
            }
        }

        // 6. Full page is already parsed; clear unmatched target cleanly
        pendingScrollTarget = null
    }

    // Scroll to active in-page search hit (after any auto-expansion of collapsed sections)
    LaunchedEffect(pendingSearchScrollKey, sectionFeedItems, article) {
        val targetKey = pendingSearchScrollKey ?: return@LaunchedEffect
        val data = article ?: return@LaunchedEffect
        val leadPrefix = 1 +
            (if (data.randomSourceCategory != null) 1 else 0) +
            (if (data.smwProperties.isNotEmpty()) 1 else 0)
        val sectionPrefix = leadPrefix + data.leadBlocks.size
        val topBarClearancePx = with(density) { -112.dp.roundToPx() }

        val targetIndex = if (targetKey.startsWith("lead_")) {
            val leadIdx = targetKey.removePrefix("lead_").toIntOrNull()
            if (leadIdx != null && leadIdx in data.leadBlocks.indices) leadPrefix + leadIdx else -1
        } else {
            val feedIdx = sectionFeedItems.indexOfFirst { it.key == targetKey }
            if (feedIdx >= 0) sectionPrefix + feedIdx else -1
        }

        if (targetIndex >= 0) {
            pendingSearchScrollKey = null
            activeScrollJob?.cancel()
            activeScrollJob = scope.launch {
                androidx.compose.runtime.withFrameNanos { }
                listState.animateScrollToItem(targetIndex, topBarClearancePx)
            }
        }
    }

    fun scrollToComments() {
        val total = listState.layoutInfo.totalItemsCount
        if (total > 0) {
            scope.launch {
                listState.animateScrollToItem((total - 1).coerceAtLeast(0))
            }
        }
    }

    val heroImageForPalette = remember(article) {
        val url = article?.summary?.thumbnailUrl
        if (!url.isNullOrBlank() && !isAudioFilePath(url)) url else null
    }

    LaunchedEffect(immersiveThemeEnabled, heroImageForPalette) {
        if (!immersiveThemeEnabled || heroImageForPalette == null) {
            extractedHeroSeed = null
            return@LaunchedEffect
        }
        val color = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val loader = coil.ImageLoader(context)
                val req = coil.request.ImageRequest.Builder(context)
                    .data(heroImageForPalette)
                    .allowHardware(false)
                    .size(64)
                    .build()
                val res = loader.execute(req)
                val bmp = (res.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                bmp?.let { cc.thbwiki.reader.ui.theme.extractDominantAccentColor(it) }
            }.getOrNull()
        }
        extractedHeroSeed = color
    }

    var toolbarVisible by remember { mutableStateOf(true) }
    val articleToolbarNestedScroll = remember {
        object : NestedScrollConnection {
            private var accumulatedDelta = 0f
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy != 0f) {
                    if ((dy > 0f && accumulatedDelta < 0f) || (dy < 0f && accumulatedDelta > 0f)) {
                        accumulatedDelta = 0f
                    }
                    accumulatedDelta += dy
                    if (accumulatedDelta < -28f && toolbarVisible) {
                        toolbarVisible = false
                        accumulatedDelta = 0f
                    } else if (accumulatedDelta > 18f && !toolbarVisible) {
                        toolbarVisible = true
                        accumulatedDelta = 0f
                    }
                }
                return Offset.Zero
            }
        }
    }
    val toolbarProgress by animateFloatAsState(
        targetValue = if (toolbarVisible) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = 340f
        ),
        label = "articleToolbarReveal"
    )

    val isDarkTheme = cc.thbwiki.reader.ui.theme.LocalThbDarkTheme.current
    val toolbarHazeState = rememberHazeState()
    val toolbarGlassStyle = remember(isDarkTheme) {
        if (isDarkTheme) {
            HazeStyle(
                backgroundColor = Color(0xFF191619),
                tint = HazeTint(Color(0xFF1E1A1E).copy(alpha = 0.72f)),
                blurRadius = 24.dp,
                noiseFactor = 0.03f
            )
        } else {
            HazeStyle(
                backgroundColor = Color.White,
                tint = HazeTint(Color.White.copy(alpha = 0.62f)),
                blurRadius = 24.dp,
                noiseFactor = 0.03f
            )
        }
    }

    // Track whether the first-load editorial reveal has already played for this article title
    var revealedArticleTitle by remember(title) {
        mutableStateOf<String?>(if (cachedSession != null) title else null)
    }

    val adaptive = cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics()
    val supportingNavigator = rememberSupportingPaneScaffoldNavigator()
    var isSupportingPaneOpen by rememberSaveable { mutableStateOf(true) }
    var activeSupportingTab by rememberSaveable(title) { mutableIntStateOf(0) }
    val showDualPane = adaptive.showArticleSupportingPane && article != null
    val effectiveDirective = if (showDualPane && !isSupportingPaneOpen) {
        supportingNavigator.scaffoldDirective.copy(maxHorizontalPartitions = 1)
    } else {
        supportingNavigator.scaffoldDirective
    }

    cc.thbwiki.reader.ui.theme.ThbImmersiveArticleTheme(
        seedColor = if (immersiveThemeEnabled) extractedHeroSeed else null
    ) {
    SupportingPaneScaffold(
        directive = effectiveDirective,
        value = supportingNavigator.scaffoldValue,
        modifier = modifier.fillMaxSize(),
        mainPane = {
            AnimatedPane {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .nestedScroll(articleToolbarNestedScroll)
    ) {
        val loadStage = when {
            isLoading -> 0
            errorMsg != null -> 1
            article != null -> 2
            else -> 0
        }
        AnimatedContent(
            targetState = loadStage,
            transitionSpec = {
                if (targetState == 2) {
                    fadeIn(animationSpec = tween(380, easing = FastOutSlowInEasing)) togetherWith
                        (fadeOut(animationSpec = tween(220)) + scaleOut(targetScale = 0.92f, animationSpec = tween(220)))
                } else {
                    fadeIn(animationSpec = tween(240)) togetherWith fadeOut(animationSpec = tween(180))
                }
            },
            modifier = Modifier.fillMaxSize(),
            label = "articleLoadTransition"
        ) { stage ->
            Box(modifier = Modifier.fillMaxSize()) {
        when (stage) {
            0 -> {
                ExpressiveLoadingView(
                    message = "少女祈祷中…",
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            1 -> {
                val parts = (errorMsg ?: "加载失败").split("\n")
                val errTitle = parts.getOrNull(0).orEmpty().ifBlank { "词条加载失败" }
                val errReason = parts.getOrNull(1).orEmpty()
                val errHint = parts.getOrNull(2).orEmpty()
                Surface(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp)
                        .fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.42f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.28f))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = errTitle,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.error
                        )
                        if (errReason.isNotBlank()) {
                            Text(
                                text = errReason,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                        }
                        if (errHint.isNotBlank()) {
                            Text(
                                text = errHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        FilledTonalButton(onClick = { loadArticle(forceRefresh = true) }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("重新加载词条")
                        }
                    }
                }
            }

            2 -> {
                val data = article ?: return@Box
                val shouldAnimateEntrance = revealedArticleTitle != title
                LaunchedEffect(title) {
                    if (revealedArticleTitle != title) {
                        delay(520)
                        revealedArticleTitle = title
                    }
                }
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val sideReadingPad = if (
                        adaptive.isMediumOrWider &&
                        adaptive.articleMaxReadingWidth != androidx.compose.ui.unit.Dp.Unspecified
                    ) {
                        ((maxWidth - adaptive.articleMaxReadingWidth) / 2).coerceAtLeast(0.dp)
                    } else {
                        0.dp
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .hazeSource(state = toolbarHazeState),
                        contentPadding = PaddingValues(
                            start = sideReadingPad,
                            end = sideReadingPad,
                            top = 0.dp,
                            bottom = 116.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                    // 1. Seamless Edge-to-Edge Ceremonial Hero (Google Arts & Culture style, zero TopAppBar seam)
                    item(key = "hero_header") {
                        ArticleEntranceReveal(
                            key = "hero_$title",
                            animate = shouldAnimateEntrance,
                            delayMs = 0,
                            slidePx = 28f
                        ) {
                            ArticleTitleHeader(
                                data = data,
                                isFavorite = isFavorite,
                                onParentClick = onOpenArticle,
                                onToggleFavorite = {
                                    scope.launch {
                                        repository.toggleFavorite(data.summary, isFavorite)
                                        snackbarHostState.showSnackbar(
                                            if (isFavorite) "已从收藏夹移除" else "已加入收藏夹"
                                        )
                                    }
                                },
                                onShareClick = { shareCurrentArticle() },
                                onSemanticClick = if (onPivotSemanticSearch != null) {
                                    { showSemanticSheet = true }
                                } else null,
                                onDownloadFile = { url, name -> downloadFile(url, name) },
                                onImageClick = { viewerImage = it }
                            )
                        }
                    }

                        // 1.5 Generic MD3E Random-Draw Banner (e.g. 特殊:分类内随机/幻存神签角色页)
                        if (data.randomSourceCategory != null) {
                            item(key = "random_draw_banner_${data.summary.title}") {
                                val cat = data.randomSourceCategory
                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Casino,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (cat.isNotBlank()) "随机抽取 · $cat" else "随机词条",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Surface(
                                            onClick = { loadArticle(forceRefresh = true) },
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.tertiary
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Refresh,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onTertiary,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Text(
                                                    text = "再抽一次",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                    color = MaterialTheme.colorScheme.onTertiary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 2. SMW Structured Properties — Google Arts & Culture Icon + Key-Value Rows
                        if (data.smwProperties.isNotEmpty()) {
                            item(key = "smw_strip") {
                                ArticleEntranceReveal(
                                    key = "smw_$title",
                                    animate = shouldAnimateEntrance,
                                    delayMs = 75,
                                    slidePx = 22f
                                ) {
                                    ArticleFactInfoList(
                                        properties = data.smwProperties,
                                        onExternalLinkClick = { openExternalUrl(it) },
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        // 3. Content Body (DSL reader when DSL markers exist; otherwise full HTML AST)
                        // (TOC lives in the bottom HorizontalFloatingToolbar sheet, keeping the body clean)
                        when {
                            data.dialogueDoc != null -> {
                                item(key = "dsl_dialogue") {
                                    Box(modifier = Modifier.padding(horizontal = 18.dp)) {
                                        DialogueReaderContent(doc = data.dialogueDoc, fontScale = fontScale)
                                    }
                                }
                            }

                            data.lyricsDoc != null -> {
                                item(key = "dsl_lyrics") {
                                    Box(modifier = Modifier.padding(horizontal = 18.dp)) {
                                        LyricsReaderContent(doc = data.lyricsDoc, fontScale = fontScale)
                                    }
                                }
                            }

                            data.omakeDoc != null -> {
                                item(key = "dsl_omake") {
                                    Box(modifier = Modifier.padding(horizontal = 18.dp)) {
                                        OmakeReaderContent(doc = data.omakeDoc, fontScale = fontScale)
                                    }
                                }
                            }

                            else -> {
                                // Section 0 lead blocks (itemized with contentType for fast Compose recycling)
                                itemsIndexed(
                                    items = data.leadBlocks,
                                    key = { idx, _ -> "lead_$idx" },
                                    contentType = { _, blk -> blk::class }
                                ) { idx, block ->
                                    val isSearchHighlight = activeSearchHitKey == "lead_$idx"
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 18.dp)
                                            .then(
                                                if (isSearchHighlight) {
                                                    Modifier
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.28f))
                                                        .border(
                                                            1.dp,
                                                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f),
                                                            RoundedCornerShape(14.dp)
                                                        )
                                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                                } else {
                                                    Modifier
                                                }
                                            )
                                    ) {
                                        WikiBlockView(
                                            block = block,
                                            fontScale = fontScale,
                                            revealedHeimuIds = revealedHeimuIds,
                                            onToggleHeimu = { id ->
                                                revealedHeimuIds = if (id in revealedHeimuIds) {
                                                    revealedHeimuIds - id
                                                } else {
                                                    revealedHeimuIds + id
                                                }
                                            },
                                            onWikiLinkClick = ::handleWikiLinkClick,
                                            onRedLinkClick = { target ->
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("词条「$target」尚未在 THBWiki 创建")
                                                }
                                            },
                                            onExternalLinkClick = { openExternalUrl(it) },
                                            onFootnoteClick = ::handleFootnoteClick,
                                            onImageClick = { viewerImage = it }
                                        )
                                    }
                                }

                                // Continuous Full-Article Sections flattened to block-level LazyColumn items with contentType
                                items(
                                    items = sectionFeedItems,
                                    key = { it.key },
                                    contentType = { it.contentType }
                                ) { feedItem ->
                                    val isSearchHighlight = activeSearchHitKey == feedItem.key
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 18.dp)
                                            .then(
                                                if (isSearchHighlight) {
                                                    Modifier
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.28f))
                                                        .border(
                                                            1.dp,
                                                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f),
                                                            RoundedCornerShape(14.dp)
                                                        )
                                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                                } else {
                                                    Modifier
                                                }
                                            )
                                    ) {
                                        when (feedItem) {
                                            is SectionFeedItem.Header -> {
                                                if (feedItem.blockCount > 0) {
                                                    val chevronAngle by animateFloatAsState(
                                                        targetValue = if (feedItem.isCollapsed) -90f else 0f,
                                                        animationSpec = tween(180),
                                                        label = "sectionCollapseChevron"
                                                    )
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(12.dp))
                                                            .clickable {
                                                                val idx = feedItem.section.index
                                                                collapsedSectionIndices = if (idx in collapsedSectionIndices) {
                                                                    collapsedSectionIndices - idx
                                                                } else {
                                                                    collapsedSectionIndices + idx
                                                                }
                                                            },
                                                        verticalAlignment = Alignment.Bottom,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        TouhouStarSectionHeader(
                                                            title = feedItem.section.title,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        if (feedItem.isCollapsed) {
                                                            Surface(
                                                                shape = CircleShape,
                                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                                modifier = Modifier.padding(bottom = 8.dp)
                                                            ) {
                                                                Text(
                                                                    text = "已折叠",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                        }
                                                        Icon(
                                                            imageVector = Icons.Rounded.ExpandMore,
                                                            contentDescription = if (feedItem.isCollapsed) "展开章节" else "折叠章节",
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                                            modifier = Modifier
                                                                .padding(bottom = 8.dp)
                                                                .size(20.dp)
                                                                .rotate(chevronAngle)
                                                        )
                                                    }
                                                } else {
                                                    TouhouStarSectionHeader(title = feedItem.section.title)
                                                }
                                            }

                                            is SectionFeedItem.Block -> {
                                                WikiBlockView(
                                                    block = feedItem.block,
                                                    fontScale = fontScale,
                                                    revealedHeimuIds = revealedHeimuIds,
                                                    onToggleHeimu = { id ->
                                                        revealedHeimuIds = if (id in revealedHeimuIds) {
                                                            revealedHeimuIds - id
                                                        } else {
                                                            revealedHeimuIds + id
                                                        }
                                                    },
                                                    onWikiLinkClick = ::handleWikiLinkClick,
                                                    onRedLinkClick = { target ->
                                                        scope.launch {
                                                            snackbarHostState.showSnackbar("词条「$target」尚未在 THBWiki 创建")
                                                        }
                                                    },
                                                    onExternalLinkClick = { openExternalUrl(it) },
                                                    onFootnoteClick = ::handleFootnoteClick,
                                                    onImageClick = { viewerImage = it }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 4. Category (NS 14) Subcategories, Pages & Media Gallery
                        categoryMembers?.let { cm ->
                            if (cm.subcategories.isNotEmpty() || cm.pages.isNotEmpty() || cm.files.isNotEmpty()) {
                                item(key = "category_members_section") {
                                    CategoryMembersSection(
                                        categoryName = data.summary.displayTitle.removePrefix("分类:").removePrefix("Category:"),
                                        members = cm,
                                        isLoadingMore = isLoadingMoreCategory,
                                        onOpenArticle = onOpenArticle,
                                        onLoadMore = {
                                            val token = cm.nextContinue ?: return@CategoryMembersSection
                                            if (!isLoadingMoreCategory) {
                                                scope.launch {
                                                    isLoadingMoreCategory = true
                                                    runCatching {
                                                        repository.loadMoreCategoryMembers(data.summary.title, token)
                                                    }.onSuccess { more ->
                                                        categoryMembers = CategoryMembersPage(
                                                            subcategories = (cm.subcategories + more.subcategories).distinct(),
                                                            pages = (cm.pages + more.pages).distinct(),
                                                            files = (cm.files + more.files).distinctBy { it.title },
                                                            nextContinue = more.nextContinue
                                                        )
                                                    }
                                                    isLoadingMoreCategory = false
                                                }
                                            }
                                        },
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        // 5. Expressive Larger Categories Strip (tight vertical row spacing)
                        if (data.summary.categories.isNotEmpty()) {
                            item(key = "categories_footer") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    HorizontalDivider(
                                        thickness = 0.5.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                                    )
                                    Text(
                                        text = "分类",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        data.summary.categories.take(16).forEachIndexed { idx, cat ->
                                            ExpressiveCategoryChip(
                                                label = cat,
                                                useSecondary = idx % 2 == 0,
                                                onClick = { onOpenArticle("分类:$cat") }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }

                    // 7. Back-to-Top Floating Button (spring-animated!)
                    AnimatedVisibility(
                        visible = showBackToTop,
                        enter = scaleIn(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeIn(),
                        exit = scaleOut(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(end = 18.dp, bottom = (20f + 64f * toolbarProgress.coerceIn(0f, 1f)).dp)
                    ) {
                        SmallFloatingActionButton(
                            onClick = {
                                toolbarVisible = true
                                scope.launch { listState.animateScrollToItem(0) }
                            },
                            shape = CircleShape,
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        ) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "回到顶部")
                        }
                    }

                    // 8. Real-Time Gaussian-Blurred Frosted White Expressive Floating Toolbar (auto-hides on scroll down)
                    // Layered Box + dedicated matchParentSize haze backdrop strictly clipped to CircleShape
                    // so RenderNode blur and border never overflow pill corners on any Android OEM.
                    val toolbarHideOffsetPx = with(density) { 128.dp.toPx() }
                    val pillShape = CircleShape
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 14.dp)
                            .graphicsLayer {
                                val p = toolbarProgress.coerceIn(0f, 1f)
                                translationY = (1f - p) * toolbarHideOffsetPx
                                alpha = p
                            }
                            .clip(pillShape)
                            .border(
                                0.9.dp,
                                if (isDarkTheme) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.88f),
                                pillShape
                            )
                            .border(
                                0.5.dp,
                                if (isDarkTheme) Color.Black.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.08f),
                                pillShape
                            )
                    ) {
                        val toolbarIconTint = if (isDarkTheme) MaterialTheme.colorScheme.onSurface else Color(0xFF1F1A1D)
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clip(pillShape)
                                .claritySafeHazeBackdrop(
                                    state = toolbarHazeState,
                                    style = toolbarGlassStyle,
                                    fallbackScrim = if (isDarkTheme) Color(0xFF1C181C).copy(alpha = 0.92f) else Color.White.copy(alpha = 0.88f)
                                )
                        )
                        Row(
                            modifier = Modifier
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                                if (tocSections.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            if (showDualPane) {
                                                activeSupportingTab = 0
                                                isSupportingPaneOpen = true
                                            } else {
                                                showTocSheet = true
                                            }
                                        }
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.FormatListBulleted,
                                            contentDescription = "目录",
                                            tint = toolbarIconTint
                                        )
                                    }
                                }

                                if (!isDslArticle && (data.leadBlocks.isNotEmpty() || data.parsedSections.isNotEmpty())) {
                                    IconButton(
                                        onClick = {
                                            showSearchBar = !showSearchBar
                                            if (!showSearchBar) {
                                                searchQuery = ""
                                                activeSearchHitIndex = 0
                                            }
                                        }
                                    ) {
                                        Icon(
                                            Icons.Rounded.Search,
                                            contentDescription = "页内搜索",
                                            tint = if (showSearchBar) MaterialTheme.colorScheme.primary else toolbarIconTint
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            if (showDualPane) {
                                                activeSupportingTab = 2
                                                isSupportingPaneOpen = true
                                            } else {
                                                showCommentsSheet = true
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ChatBubbleOutline,
                                        contentDescription = "访客评论",
                                        tint = toolbarIconTint,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    val totalComments = latestComments.size.coerceAtLeast(popularComments.size)
                                    if (totalComments > 0) {
                                        Badge(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(top = 5.dp, end = 3.dp)
                                        ) {
                                            Text(
                                                text = if (totalComments > 99) "99+" else "$totalComments",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
                                            )
                                        }
                                    }
                                }

                                AnimatedVisibility(
                                    visible = navboxes.isNotEmpty() || showBreadcrumbBar,
                                    enter = fadeIn(animationSpec = tween(260)) +
                                        expandHorizontally(
                                            expandFrom = Alignment.CenterHorizontally,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMediumLow
                                            )
                                        ) +
                                        scaleIn(
                                            initialScale = 0.72f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessMediumLow
                                            )
                                        ),
                                    exit = fadeOut(animationSpec = tween(180)) +
                                        shrinkHorizontally(shrinkTowards = Alignment.CenterHorizontally) +
                                        scaleOut(targetScale = 0.72f)
                                ) {
                                    IconButton(
                                        onClick = {
                                            if (showDualPane) {
                                                activeSupportingTab = 1
                                                isSupportingPaneOpen = true
                                            } else {
                                                showNavboxSheet = true
                                            }
                                        }
                                    ) {
                                        Icon(
                                            Icons.Rounded.Explore,
                                            contentDescription = "相关导航",
                                            tint = toolbarIconTint
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            repository.toggleFavorite(data.summary, isFavorite)
                                            snackbarHostState.showSnackbar(
                                                if (isFavorite) "已从收藏夹移除" else "已加入收藏夹"
                                            )
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (isFavorite) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                        contentDescription = "收藏",
                                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else toolbarIconTint
                                    )
                                }

                                IconButton(onClick = { showFontSheet = true }) {
                                    Icon(
                                        Icons.Rounded.FormatSize,
                                        contentDescription = "字号设置",
                                        tint = toolbarIconTint
                                    )
                                }
                            }
                    }
                }
            }
            }
        }

        // Sticky translucent top bar fades in smoothly only after scrolling past the hero
        AnimatedVisibility(
            visible = showStickyBar && article != null && !showSearchBar,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 64.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = article?.summary?.displayTitle ?: title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (showDualPane) {
                        IconButton(onClick = { isSupportingPaneOpen = !isSupportingPaneOpen }) {
                            Icon(
                                imageVector = Icons.Rounded.ViewSidebar,
                                contentDescription = if (isSupportingPaneOpen) "收起侧边栏" else "展开侧边栏",
                                tint = if (isSupportingPaneOpen) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = !linkModeFabEnabled,
                        enter = fadeIn(tween(200)) +
                            scaleIn(tween(220, easing = FastOutSlowInEasing), initialScale = 0.72f) +
                            expandHorizontally(tween(220, easing = FastOutSlowInEasing)),
                        exit = fadeOut(tween(150)) +
                            scaleOut(tween(180, easing = FastOutSlowInEasing), targetScale = 0.72f) +
                            shrinkHorizontally(tween(200, easing = FastOutSlowInEasing))
                    ) {
                        val isSamePageMode = linkOpenMode == 1
                        val iconTint by animateColorAsState(
                            targetValue = if (isSamePageMode) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            animationSpec = tween(180),
                            label = "topBarLinkModeTint"
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .combinedClickable(
                                    onClick = {
                                        val nextMode = if (isSamePageMode) 0 else 1
                                        scope.launch {
                                            repository.preferences.setLinkOpenMode(nextMode)
                                            snackbarHostState.currentSnackbarData?.dismiss()
                                            snackbarHostState.showSnackbar(
                                                if (nextMode == 1) "在原页面打开" else "在新页面打开"
                                            )
                                        }
                                    },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        scope.launch {
                                            repository.preferences.setLinkModeFabEnabled(true)
                                            snackbarHostState.currentSnackbarData?.dismiss()
                                            snackbarHostState.showSnackbar("已转为可拖动悬浮按钮（长按可归位顶栏）")
                                        }
                                    }
                                )
                        ) {
                            AnimatedContent(
                                targetState = isSamePageMode,
                                transitionSpec = {
                                    (fadeIn(tween(160)) + scaleIn(tween(180), initialScale = 0.75f))
                                        .togetherWith(fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.75f))
                                },
                                label = "topBarLinkModeIcon"
                            ) { samePage ->
                                Icon(
                                    imageVector = if (samePage) Icons.Rounded.SwapHoriz else Icons.Rounded.Layers,
                                    contentDescription = if (samePage) "原页面打开（点击切换，长按转为悬浮按钮）" else "新页面打开（点击切换，长按转为悬浮按钮）",
                                    tint = iconTint,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                    IconButton(onClick = { shareCurrentArticle() }) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "分享词条",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Floating Circular Back Button (Google Arts & Culture style — never cuts the hero!)
        Surface(
            onClick = onBack,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            shadowElevation = 4.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 14.dp, top = 8.dp)
                .size(42.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Floating In-Page Search Bar (full-page instant search across all sections)
        AnimatedVisibility(
            visible = showSearchBar && article != null,
            enter = fadeIn(tween(180)) + expandVertically(expandFrom = Alignment.Top),
            exit = fadeOut(tween(140)) + shrinkVertically(shrinkTowards = Alignment.Top),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(start = 64.dp, end = 14.dp, top = 6.dp)
        ) {
            val searchFocusRequester = remember { FocusRequester() }
            LaunchedEffect(showSearchBar) {
                if (showSearchBar) {
                    runCatching { searchFocusRequester.requestFocus() }
                }
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.97f),
                shadowElevation = 6.dp,
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "页内搜索…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFocusRequester)
                        )
                    }
                    if (trimmedSearchQuery.isNotEmpty()) {
                        Text(
                            text = if (searchHits.isEmpty()) "0/0" else "${safeSearchHitIdx + 1}/${searchHits.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (searchHits.isEmpty()) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                        IconButton(
                            onClick = { navigateSearchHit(-1) },
                            enabled = searchHits.isNotEmpty(),
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowUp,
                                contentDescription = "上一个匹配",
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = { navigateSearchHit(1) },
                            enabled = searchHits.isNotEmpty(),
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "下一个匹配",
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            showSearchBar = false
                            searchQuery = ""
                            activeSearchHitIndex = 0
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭页内搜索",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Draggable Mini Floating Action Button for Link Open Mode (detached from TopBar)
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val containerW = with(density) { maxWidth.toPx() }
            val containerH = with(density) { maxHeight.toPx() }
            val fabSizeDp = 42.dp
            val fabSizePx = with(density) { fabSizeDp.toPx() }
            val edgeMarginPx = with(density) { 12.dp.toPx() }
            val minY = with(density) { 96.dp.toPx() }
            val maxY = (containerH - fabSizePx - with(density) { 132.dp.toPx() }).coerceAtLeast(minY)
            val minX = edgeMarginPx
            val maxX = (containerW - fabSizePx - edgeMarginPx).coerceAtLeast(minX)
            val dragSlopPx = with(density) { 6.dp.toPx() }

            fun rubberBand(value: Float, minVal: Float, maxVal: Float): Float = when {
                value < minVal -> minVal - (minVal - value) * 0.28f
                value > maxVal -> maxVal + (value - maxVal) * 0.28f
                else -> value
            }

            var fabX by remember {
                mutableFloatStateOf((minX + (maxX - minX) * linkModeFabXFraction).coerceIn(minX, maxX))
            }
            var fabY by remember {
                mutableFloatStateOf((minY + (maxY - minY) * linkModeFabYFraction).coerceIn(minY, maxY))
            }
            var isPressedFab by remember { mutableStateOf(false) }
            var isDraggingFab by remember { mutableStateOf(false) }
            var dragTiltTarget by remember { mutableFloatStateOf(0f) }
            var iconNudgeTargetX by remember { mutableFloatStateOf(0f) }
            var iconNudgeTargetY by remember { mutableFloatStateOf(0f) }
            var settleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

            LaunchedEffect(linkModeFabEnabled, linkModeFabXFraction, linkModeFabYFraction, maxX, maxY) {
                if (!isDraggingFab && settleJob?.isActive != true) {
                    fabX = (minX + (maxX - minX) * linkModeFabXFraction).coerceIn(minX, maxX)
                    fabY = (minY + (maxY - minY) * linkModeFabYFraction).coerceIn(minY, maxY)
                }
            }

            val dragScale by animateFloatAsState(
                targetValue = when {
                    isDraggingFab -> 1.13f
                    isPressedFab -> 0.93f
                    else -> 1f
                },
                animationSpec = spring(dampingRatio = 0.68f, stiffness = 560f),
                label = "linkFabDragScale"
            )
            val dragShadow by animateDpAsState(
                targetValue = if (isDraggingFab) 14.dp else if (isPressedFab) 4.dp else 7.dp,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
                label = "linkFabShadow"
            )
            val dragTilt by animateFloatAsState(
                targetValue = dragTiltTarget,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = 480f),
                label = "linkFabTilt"
            )
            val iconNudgeX by animateFloatAsState(
                targetValue = iconNudgeTargetX,
                animationSpec = spring(dampingRatio = 0.65f, stiffness = 520f),
                label = "linkFabIconNudgeX"
            )
            val iconNudgeY by animateFloatAsState(
                targetValue = iconNudgeTargetY,
                animationSpec = spring(dampingRatio = 0.65f, stiffness = 520f),
                label = "linkFabIconNudgeY"
            )

            val isSamePageMode = linkOpenMode == 1
            val fabContainerColor by animateColorAsState(
                targetValue = if (isSamePageMode) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                animationSpec = tween(200),
                label = "linkFabContainerColor"
            )
            val fabContentColor by animateColorAsState(
                targetValue = if (isSamePageMode) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                animationSpec = tween(200),
                label = "linkFabContentColor"
            )

            val currentIsSamePage by rememberUpdatedState(isSamePageMode)

            AnimatedVisibility(
                visible = linkModeFabEnabled,
                enter = fadeIn(tween(220)) +
                    scaleIn(spring(dampingRatio = 0.72f, stiffness = 420f), initialScale = 0.55f),
                exit = fadeOut(tween(160)) +
                    scaleOut(tween(180, easing = FastOutSlowInEasing), targetScale = 0.55f),
                modifier = Modifier.offset {
                    IntOffset(fabX.roundToInt(), fabY.roundToInt())
                }
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = fabContainerColor,
                    shadowElevation = dragShadow,
                    modifier = Modifier
                        .size(fabSizeDp)
                        .graphicsLayer {
                            scaleX = dragScale
                            scaleY = dragScale
                            rotationZ = dragTilt
                        }
                        .pointerInput(minX, maxX, minY, maxY) {
                            val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                settleJob?.cancel()
                                settleJob = null
                                isPressedFab = true

                                val velocityTracker = VelocityTracker()
                                velocityTracker.addPosition(
                                    down.uptimeMillis,
                                    Offset(fabX + down.position.x, fabY + down.position.y)
                                )

                                var totalDx = 0f
                                var totalDy = 0f
                                var unclampedX = fabX
                                var unclampedY = fabY
                                var dragging = false
                                var longPressTriggered = false

                                val longPressJob = scope.launch {
                                    kotlinx.coroutines.delay(longPressTimeoutMs)
                                    if (!dragging) {
                                        longPressTriggered = true
                                        isPressedFab = false
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        repository.preferences.setLinkModeFabEnabled(false)
                                        snackbarHostState.currentSnackbarData?.dismiss()
                                        snackbarHostState.showSnackbar("已归位至顶栏分享按钮左侧")
                                    }
                                }

                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                            ?: break
                                        if (!change.pressed) {
                                            change.consume()
                                            break
                                        }
                                        if (longPressTriggered) {
                                            change.consume()
                                            continue
                                        }

                                        val delta = change.positionChange()
                                        if (delta != Offset.Zero) {
                                            totalDx += delta.x
                                            totalDy += delta.y
                                            if (!dragging && hypot(totalDx.toDouble(), totalDy.toDouble()) >= dragSlopPx) {
                                                dragging = true
                                                isDraggingFab = true
                                                longPressJob.cancel()
                                                unclampedX = fabX
                                                unclampedY = fabY
                                            }
                                            if (dragging) {
                                                change.consume()
                                                unclampedX += delta.x
                                                unclampedY += delta.y
                                                // Synchronous 1:1 update with soft rubber-band past safe bounds
                                                fabX = rubberBand(unclampedX, minX, maxX)
                                                fabY = rubberBand(unclampedY, minY, maxY)
                                                velocityTracker.addPosition(
                                                    change.uptimeMillis,
                                                    Offset(fabX + change.position.x, fabY + change.position.y)
                                                )
                                                dragTiltTarget = (delta.x * 0.42f).coerceIn(-11f, 11f)
                                                iconNudgeTargetX = (delta.x * 0.28f).coerceIn(-6f, 6f)
                                                iconNudgeTargetY = (delta.y * 0.28f).coerceIn(-6f, 6f)
                                            }
                                        }
                                    }
                                } finally {
                                    longPressJob.cancel()
                                    isPressedFab = false
                                    isDraggingFab = false
                                    dragTiltTarget = 0f
                                    iconNudgeTargetX = 0f
                                    iconNudgeTargetY = 0f
                                }

                                if (longPressTriggered) return@awaitEachGesture

                                if (!dragging) {
                                    // Clean tap -> toggle link open mode
                                    val nextMode = if (currentIsSamePage) 0 else 1
                                    scope.launch {
                                        repository.preferences.setLinkOpenMode(nextMode)
                                        snackbarHostState.currentSnackbarData?.dismiss()
                                        snackbarHostState.showSnackbar(
                                            if (nextMode == 1) "在原页面打开" else "在新页面打开"
                                        )
                                    }
                                } else {
                                    // Free placement with natural inertial glide + soft boundary spring settle
                                    val velocity = velocityTracker.calculateVelocity()
                                    val vx = velocity.x.coerceIn(-2800f, 2800f)
                                    val vy = velocity.y.coerceIn(-2800f, 2800f)
                                    val startX = fabX
                                    val startY = fabY
                                    settleJob = scope.launch {
                                        val decaySpec = exponentialDecay<Float>(frictionMultiplier = 4.6f)
                                        val animX = Animatable(startX)
                                        val animY = Animatable(startY)
                                        kotlinx.coroutines.coroutineScope {
                                            launch {
                                                if (startX in minX..maxX && kotlin.math.abs(vx) > 90f) {
                                                    animX.updateBounds(minX, maxX)
                                                    animX.animateDecay(vx, decaySpec) { fabX = value }
                                                } else if (startX !in minX..maxX) {
                                                    animX.animateTo(
                                                        startX.coerceIn(minX, maxX),
                                                        spring(dampingRatio = 0.72f, stiffness = 460f)
                                                    ) { fabX = value }
                                                }
                                            }
                                            launch {
                                                if (startY in minY..maxY && kotlin.math.abs(vy) > 90f) {
                                                    animY.updateBounds(minY, maxY)
                                                    animY.animateDecay(vy, decaySpec) { fabY = value }
                                                } else if (startY !in minY..maxY) {
                                                    animY.animateTo(
                                                        startY.coerceIn(minY, maxY),
                                                        spring(dampingRatio = 0.72f, stiffness = 460f)
                                                    ) { fabY = value }
                                                }
                                            }
                                        }
                                        val finalX = fabX.coerceIn(minX, maxX)
                                        val finalY = fabY.coerceIn(minY, maxY)
                                        fabX = finalX
                                        fabY = finalY
                                        val xFrac = if (maxX > minX) (finalX - minX) / (maxX - minX) else 1f
                                        val yFrac = if (maxY > minY) (finalY - minY) / (maxY - minY) else 0.58f
                                        repository.preferences.setLinkModeFabPosition(xFrac, yFrac)
                                    }
                                }
                            }
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AnimatedContent(
                            targetState = isSamePageMode,
                            transitionSpec = {
                                (fadeIn(tween(160)) + scaleIn(tween(180), initialScale = 0.72f))
                                    .togetherWith(fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.72f))
                            },
                            label = "linkFabIcon"
                        ) { samePage ->
                            Icon(
                                imageVector = if (samePage) Icons.Rounded.SwapHoriz else Icons.Rounded.Layers,
                                contentDescription = if (samePage) "原页面打开（点击切换，拖动移位，长按归位）" else "新页面打开（点击切换，拖动移位，长按归位）",
                                tint = fabContentColor,
                                modifier = Modifier
                                    .size(20.dp)
                                    .graphicsLayer {
                                        translationX = iconNudgeX
                                        translationY = iconNudgeY
                                    }
                            )
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 86.dp)
        )

        if (showSemanticSheet && onPivotSemanticSearch != null) {
            cc.thbwiki.reader.ui.components.ArticleSemanticSheet(
                articleTitle = article?.summary?.title ?: cleanRequestTitle,
                repository = repository,
                onDismiss = { showSemanticSheet = false },
                onPivotSearch = { req ->
                    showSemanticSheet = false
                    onPivotSemanticSearch(req)
                }
            )
        }
    }
            }
        },
        supportingPane = {
            if (showDualPane) {
                AnimatedPane {
                    ArticleSupportingPane(
                        title = title,
                        tocSections = tocSections,
                        navboxes = navboxes,
                        breadcrumbs = if (showBreadcrumbBar) displayBreadcrumbs else emptyList(),
                        onDismissBreadcrumbs = {
                            isBreadcrumbDismissed = true
                            samePageHops.clear()
                        },
                        popularComments = popularComments,
                        latestComments = latestComments,
                        isLoadingComments = isLoadingComments,
                        commentTabIndex = commentTabIndex,
                        onCommentTabIndexChange = { commentTabIndex = it },
                        activeTab = activeSupportingTab,
                        onActiveTabChange = { activeSupportingTab = it },
                        onSectionClick = { index, anchor, secTitle ->
                            scrollToSection(index, anchor, secTitle)
                        },
                        onOpenArticle = onOpenArticle,
                        onClosePane = { isSupportingPaneOpen = false }
                    )
                }
            }
        }
    )

    // --- Overlays & Bottom Sheets ---

    viewerImage?.let { img ->
        FullscreenImageViewerDialog(image = img, onDismiss = { viewerImage = null })
    }

    activeFootnote?.let { fn ->
        ModalBottomSheet(onDismissRequest = { activeFootnote = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 12.dp)
                    .navigationBarsPadding()
            ) {
                Text(
                    text = "参考注释 [${fn.label}]",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(10.dp))
                if (fn.spans.isNotEmpty()) {
                    WikiRichText(
                        spans = fn.spans,
                        style = MaterialTheme.typography.bodyMedium,
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = { id ->
                            revealedHeimuIds = if (id in revealedHeimuIds) {
                                revealedHeimuIds - id
                            } else {
                                revealedHeimuIds + id
                            }
                        },
                        onWikiLinkClick = { target ->
                            activeFootnote = null
                            handleWikiLinkClick(target)
                        },
                        onRedLinkClick = { target ->
                            activeFootnote = null
                            scope.launch {
                                snackbarHostState.showSnackbar("词条「$target」尚未在 THBWiki 创建")
                            }
                        },
                        onExternalLinkClick = { openExternalUrl(it) }
                    )
                } else {
                    Text(
                        text = fn.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showTocSheet && tocSections.isNotEmpty()) {
        val minTocLevel = tocSections.minOfOrNull { it.level } ?: 1
        ModalBottomSheet(onDismissRequest = { showTocSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .navigationBarsPadding()
            ) {
                Text(
                    text = "章节目录",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(12.dp))
                LazyColumn(
                    modifier = Modifier.nestedScroll(rememberSmoothBottomSheetNestedScroll()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    itemsIndexed(tocSections) { idx, sec ->
                        val depth = (sec.level - minTocLevel).coerceIn(0, 3)
                        val isTop = depth == 0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    showTocSheet = false
                                    scrollToSection(sec.index, sec.anchor, sec.title)
                                }
                                .padding(
                                    start = (12 + depth * 18).dp,
                                    end = 12.dp,
                                    top = if (isTop) 11.dp else 8.dp,
                                    bottom = if (isTop) 11.dp else 8.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = sec.number.ifBlank { "${idx + 1}" },
                                style = if (isTop) {
                                    MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                } else {
                                    MaterialTheme.typography.labelMedium
                                },
                                color = if (isTop) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.tertiary
                                }
                            )
                            Text(
                                text = sec.title,
                                style = if (isTop) {
                                    MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
                                } else {
                                    MaterialTheme.typography.bodyMedium
                                },
                                color = if (isTop) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    showTocSheet = false
                                    showCommentsSheet = true
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "☆",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.width(34.dp)
                            )
                            Text(
                                text = "访客评论",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNavboxSheet) {
        ModalBottomSheet(onDismissRequest = { showNavboxSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .navigationBarsPadding()
            ) {
                if (showBreadcrumbBar) {
                    Text(
                        text = "跳转路径",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(8.dp))
                    ArticleBreadcrumbTrail(
                        items = displayBreadcrumbs.map { crumb ->
                            crumb.copy(
                                onClick = {
                                    showNavboxSheet = false
                                    crumb.onClick()
                                }
                            )
                        },
                        onDismiss = {
                            isBreadcrumbDismissed = true
                            samePageHops.clear()
                            if (navboxes.isEmpty()) {
                                showNavboxSheet = false
                            }
                        },
                        contentPadding = PaddingValues(0.dp)
                    )
                    if (navboxes.isNotEmpty()) {
                        HorizontalDivider(
                            thickness = 0.6.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                            modifier = Modifier.padding(vertical = 14.dp)
                        )
                    } else {
                        Spacer(Modifier.height(20.dp))
                    }
                }
                if (navboxes.isNotEmpty()) {
                    Text(
                        text = "相关词条导航",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Spacer(Modifier.height(12.dp))
                    LazyColumn(
                        modifier = Modifier.nestedScroll(rememberSmoothBottomSheetNestedScroll()),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(bottom = 28.dp)
                    ) {
                        items(navboxes) { group ->
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = group.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    verticalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    group.links.forEachIndexed { idx, link ->
                                        ExpressiveCategoryChip(
                                            label = link.title,
                                            useSecondary = idx % 2 == 0,
                                            onClick = {
                                                showNavboxSheet = false
                                                if (!link.isRedLink) onOpenArticle(link.targetPage)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCommentsSheet) {
        ModalBottomSheet(onDismissRequest = { showCommentsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "访客评论",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f)
                    )
                    if (popularComments.isNotEmpty() && latestComments.isNotEmpty()) {
                        val tabs = listOf("热门", "最新")
                        SingleChoiceSegmentedButtonRow {
                            tabs.forEachIndexed { idx, label ->
                                SegmentedButton(
                                    selected = commentTabIndex == idx,
                                    onClick = { commentTabIndex = idx },
                                    shape = SegmentedButtonDefaults.itemShape(idx, tabs.size),
                                    label = {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))

                val showingPopular = when {
                    popularComments.isEmpty() -> false
                    latestComments.isEmpty() -> true
                    else -> commentTabIndex == 0
                }
                val shownThreads = remember(popularComments, latestComments, showingPopular) {
                    if (showingPopular) {
                        buildCommentThreads(popularComments, extraRepliesPool = latestComments)
                    } else {
                        buildCommentThreads(latestComments)
                    }
                }
                var expandedThreadIds by remember(title, showingPopular) {
                    mutableStateOf(emptySet<String>())
                }

                when {
                    isLoadingComments -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            LoadingIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    shownThreads.isEmpty() -> {
                        Text(
                            text = "暂无评论",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 28.dp)
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.nestedScroll(rememberSmoothBottomSheetNestedScroll()),
                            contentPadding = PaddingValues(bottom = 28.dp)
                        ) {
                            itemsIndexed(shownThreads, key = { idx, t -> "${t.comment.id}_$idx" }) { idx, thread ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        thickness = 0.6.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                                    )
                                }
                                val isExpanded = thread.comment.id in expandedThreadIds
                                CommentThreadItem(
                                    thread = thread,
                                    isExpanded = isExpanded,
                                    onToggleExpand = {
                                        expandedThreadIds = if (isExpanded) {
                                            expandedThreadIds - thread.comment.id
                                        } else {
                                            expandedThreadIds + thread.comment.id
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFontSheet) {
        ModalBottomSheet(onDismissRequest = { showFontSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column {
                    Text(
                        text = "字号 ${(fontScale * 100).toInt()}%",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    Slider(
                        value = fontScale,
                        onValueChange = { newVal ->
                            scope.launch { repository.preferences.setFontScale(newVal) }
                        },
                        valueRange = 0.85f..1.35f,
                        steps = 9
                    )
                }
                cc.thbwiki.reader.ui.theme.FontWeightMappingCard(
                    headingOffset = headingWeightOffset,
                    bodyOffset = bodyWeightOffset,
                    onHeadingOffsetChange = { offset ->
                        scope.launch { repository.preferences.setHeadingWeightOffset(offset) }
                    },
                    onBodyOffsetChange = { offset ->
                        scope.launch { repository.preferences.setBodyWeightOffset(offset) }
                    }
                )
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                cc.thbwiki.reader.ui.theme.ThemeModeSelectorCard(
                    selectedMode = themeMode,
                    onSelect = { mode ->
                        scope.launch { repository.preferences.setThemeMode(mode) }
                    }
                )
                ThemeColorSwatchRow(
                    selectedIndex = themeSeedIndex,
                    onSelect = { idx ->
                        scope.launch { repository.preferences.setThemeSeedIndex(idx) }
                    },
                    modifier = Modifier.padding(vertical = 6.dp)
                )
                cc.thbwiki.reader.ui.theme.ImmersiveThemeToggleRow(
                    enabled = immersiveThemeEnabled,
                    onToggle = { enabled ->
                        scope.launch { repository.preferences.setImmersiveThemeEnabled(enabled) }
                    },
                    modifier = Modifier.padding(top = 4.dp)
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
    }
}

@Composable
private fun ArticleTitleHeader(
    data: LoadedArticle,
    isFavorite: Boolean,
    onParentClick: (String) -> Unit,
    onToggleFavorite: () -> Unit,
    onShareClick: () -> Unit,
    onSemanticClick: (() -> Unit)? = null,
    onDownloadFile: (String, String) -> Unit,
    onImageClick: (GalleryImage) -> Unit
) {
    val summary = data.summary
    val parentPage = remember(summary.title) {
        if (summary.title.contains("/")) summary.title.substringBeforeLast("/") else null
    }
    val isFilePage = data.namespace.id == 6 ||
        summary.title.startsWith("文件:") ||
        summary.title.startsWith("File:", ignoreCase = true)
    val fileDownloadUrl = if (isFilePage) {
        summary.originalImageUrl ?: summary.thumbnailUrl
    } else null
    val isAudio = isAudioFilePath(summary.title) || isAudioFilePath(fileDownloadUrl)
    val showArtwork = !summary.thumbnailUrl.isNullOrBlank() && !isAudio && !isAudioFilePath(summary.thumbnailUrl)
    val cleanFileName = summary.title.removePrefix("文件:").removePrefix("File:").trim()
    val isShortTagDesc = summary.description.isNotBlank() &&
        summary.description.length <= 14 &&
        !summary.description.any { it in "。！？，.!?,;；|" }

    val primary = MaterialTheme.colorScheme.primary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val tertiaryContainer = MaterialTheme.colorScheme.tertiaryContainer
    val bg = MaterialTheme.colorScheme.background

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to primaryContainer.copy(alpha = 0.62f),
                    0.55f to tertiaryContainer.copy(alpha = 0.24f),
                    1.0f to bg
                )
            )
    ) {
        // Subtle atmospheric backdrop art behind the exhibition card
        if (showArtwork) {
            AsyncImage(
                model = summary.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .alpha(0.11f)
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.68f to bg.copy(alpha = 0.72f),
                            1.0f to bg
                        )
                    )
            )
        } else {
            Canvas(modifier = Modifier.matchParentSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(primary.copy(alpha = 0.16f), Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.22f),
                        radius = size.width * 0.58f
                    ),
                    radius = size.width * 0.58f,
                    center = Offset(size.width * 0.85f, size.height * 0.22f)
                )
            }
        }

        // Ceremonial Floating Exhibition Card (Google Arts & Culture style)
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = bg.copy(alpha = 0.96f),
            shadowElevation = 3.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 18.dp, end = 18.dp, top = 56.dp, bottom = 10.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Framed artwork window when raster thumbnail exists
                if (showArtwork && !summary.thumbnailUrl.isNullOrBlank()) {
                    val full = summary.originalImageUrl ?: summary.thumbnailUrl
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(196.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .clickable {
                                onImageClick(
                                    GalleryImage(
                                        thumbnailUrl = summary.thumbnailUrl,
                                        fullUrl = full,
                                        caption = summary.displayTitle
                                    )
                                )
                            }
                    ) {
                        AsyncImage(
                            model = summary.thumbnailUrl,
                            contentDescription = summary.displayTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // High-weight Google Sans + Noto Sans SC title
                Text(
                    text = summary.displayTitle,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Bold,
                        lineHeight = 34.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                // Parent breadcrumb / namespace / short tag badge / redirect subtitle
                if (parentPage != null || !summary.redirectedFrom.isNullOrBlank() || data.namespace.id != 0 || isShortTagDesc) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (data.namespace.id != 0) {
                            NamespacePill(data.namespace.id)
                        }
                        if (isShortTagDesc) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = summary.description,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }
                        if (parentPage != null) {
                            Surface(
                                onClick = { onParentClick(parentPage) },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 6.dp, end = 11.dp, top = 4.dp, bottom = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                        contentDescription = null,
                                        tint = primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = parentPage,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    if (!summary.redirectedFrom.isNullOrBlank()) {
                        Text(
                            text = "重定向自 ${summary.redirectedFrom}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Minimalist Bookmark + Share (+ Download for File pages!) pill buttons
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = onToggleFavorite,
                        shape = CircleShape,
                        color = if (isFavorite) MaterialTheme.colorScheme.primaryContainer else bg,
                        border = BorderStroke(
                            1.dp,
                            if (isFavorite) primary.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .width(60.dp)
                            .height(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                contentDescription = "收藏",
                                tint = if (isFavorite) primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Surface(
                        onClick = onShareClick,
                        shape = CircleShape,
                        color = bg,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .width(60.dp)
                            .height(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "分享",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (onSemanticClick != null) {
                        Surface(
                            onClick = onSemanticClick,
                            shape = CircleShape,
                            color = bg,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .width(60.dp)
                                .height(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = "语义属性与同类反查",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    if (!fileDownloadUrl.isNullOrBlank()) {
                        Surface(
                            onClick = { onDownloadFile(fileDownloadUrl, cleanFileName) },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.height(42.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "下载文件",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "下载文件",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                    }
                }

                // Inline native audio player for audio File: pages (e.g. 文件:hr13 06.mp3)
                if (isAudio && !fileDownloadUrl.isNullOrBlank()) {
                    InlineAudioPlayerBar(
                        track = WikiBlock.AudioTrack(
                            title = cleanFileName,
                            subtitle = summary.description,
                            fileName = cleanFileName,
                            audioUrl = fileDownloadUrl
                        )
                    )
                }

                // Full sentence Lead Description (skip when already shown as a short tag badge)
                if (summary.description.isNotBlank() && !isShortTagDesc) {
                    Text(
                        text = summary.description,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 23.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

private fun isAudioFilePath(text: String?): Boolean {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryMembersSection(
    categoryName: String,
    members: CategoryMembersPage,
    isLoadingMore: Boolean,
    onOpenArticle: (String) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        if (members.subcategories.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "子分类（${members.subcategories.size}）",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    members.subcategories.forEach { sub ->
                        ExpressiveCategoryChip(
                            label = sub.removePrefix("分类:").removePrefix("Category:"),
                            useSecondary = false,
                            onClick = { onOpenArticle(sub) }
                        )
                    }
                }
            }
        }

        if (members.pages.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "分类「$categoryName」中的页面（${members.pages.size}${if (members.nextContinue != null) "+" else ""}）",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    members.pages.forEachIndexed { idx, pageTitle ->
                        ExpressiveCategoryChip(
                            label = pageTitle,
                            useSecondary = idx % 2 == 0,
                            onClick = { onOpenArticle(pageTitle) }
                        )
                    }
                }
            }
        }

        if (members.files.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "分类「$categoryName」中的媒体文件（${members.files.size}）",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.secondary
                )
                members.files.chunked(3).forEach { rowFiles ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowFiles.forEach { file ->
                            val cleanName = file.title.removePrefix("文件:").removePrefix("File:")
                            Surface(
                                onClick = { onOpenArticle(file.title) },
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column {
                                    if (!file.thumbnailUrl.isNullOrBlank() && !isAudioFilePath(file.title)) {
                                        AsyncImage(
                                            model = file.thumbnailUrl,
                                            contentDescription = cleanName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(92.dp)
                                                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(92.dp)
                                                .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Download,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(28.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = cleanName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                        repeat(3 - rowFiles.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        if (members.nextContinue != null) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    onClick = { if (!isLoadingMore) onLoadMore() },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = if (isLoadingMore) "少女祈祷中…" else "加载更多词条",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ArticleFactInfoList(
    properties: List<cc.thbwiki.reader.data.model.SmwProperty>,
    onExternalLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    // Filter out internal/raw SMW noise (e.g., #6## file refs, 0 duration, search keys)
    val cleanedProps = remember(properties) {
        properties.mapNotNull { prop ->
            val k = prop.key.trim()
            if (k.isBlank() ||
                k.startsWith("测试") ||
                k == "搜索键" ||
                k == "有无子对象" ||
                k == "属性分隔符" ||
                k == "属性定义" ||
                k == "重定向标题" ||
                k == "封面图片" ||
                k == "展会LOGO" ||
                k == "事件图标" ||
                k == "事件颜色"
            ) {
                return@mapNotNull null
            }
            val cleanVals = prop.values.map { raw ->
                raw.replace(Regex("#\\d+##.*$"), "").trim()
            }.filter { v ->
                v.isNotBlank() &&
                    !(k.contains("时长") && (v == "0" || v == "00:00" || v == "0:00"))
            }
            if (cleanVals.isEmpty()) null else prop.copy(values = cleanVals)
        }
    }
    if (cleanedProps.isEmpty()) return

    var expanded by rememberSaveable { mutableStateOf(false) }
    val initialProps = remember(cleanedProps) { cleanedProps.take(4) }
    val extraProps = remember(cleanedProps) { if (cleanedProps.size > 4) cleanedProps.drop(4) else emptyList() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "factInfoChevron"
    )

    @Composable
    fun FactInfoRow(prop: cc.thbwiki.reader.data.model.SmwProperty) {
        val icon = semanticSmwIconForKey(prop.key)
        val joined = prop.values.joinToString(" · ")
        val extractedUrl = remember(joined) {
            Regex("https?://\\S+").find(joined)?.value
        }
        val displayText = remember(joined, extractedUrl) {
            if (extractedUrl != null) {
                val labelPart = joined.replace(extractedUrl, "").trim().trim('·', '-', ' ')
                if (labelPart.isNotBlank()) "$labelPart ↗" else extractedUrl.removePrefix("https://").removePrefix("http://")
            } else {
                joined
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (extractedUrl != null) {
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onExternalLinkClick(extractedUrl) }
                            .padding(vertical = 2.dp)
                    } else {
                        Modifier
                    }
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val useTertiaryIcon = prop.key.contains("日期") ||
                prop.key.contains("时间") ||
                prop.key.contains("时长") ||
                prop.key.contains("数") ||
                prop.key.contains("曲") ||
                prop.key.contains("链接") ||
                prop.key.contains("官网") ||
                extractedUrl != null
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (useTertiaryIcon) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = prop.key,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (extractedUrl != null) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = if (extractedUrl != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        initialProps.forEach { prop ->
            FactInfoRow(prop)
        }
        if (extraProps.isNotEmpty()) {
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(
                    animationSpec = spring(
                        dampingRatio = 0.84f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) + fadeIn(tween(240)),
                exit = shrinkVertically(
                    animationSpec = spring(
                        dampingRatio = 0.88f,
                        stiffness = Spring.StiffnessMedium
                    )
                ) + fadeOut(tween(180))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    extraProps.forEach { prop ->
                        FactInfoRow(prop)
                    }
                }
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { expanded = !expanded }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (expanded) "收起信息" else "展开全部 ${cleanedProps.size} 项信息",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(chevronRotation)
                )
            }
        }
    }
}

/**
 * Comprehensive semantic icon mapper covering all 218 official THBWiki SMW properties.
 */
private fun semanticSmwIconForKey(key: String): androidx.compose.ui.graphics.vector.ImageVector = when {
    // Web / Shop / Links
    key.contains("通贩") || key.contains("代购") -> Icons.Rounded.ShoppingBag
    key.contains("官网") || key.contains("主页") || key.contains("homepage") -> Icons.Rounded.Language
    key.contains("页面") || key.contains("链接") || key.contains("网址") -> Icons.Rounded.Link
    // Prices
    key.contains("售价") || key.contains("价格") || key.contains("价") -> Icons.Rounded.LocalOffer
    // Duration / Time / Dates / Years
    key.contains("时长") -> Icons.Rounded.Timer
    key.contains("年份") || key.contains("日期") || key.contains("开始") || key.contains("结束") -> Icons.Rounded.CalendarToday
    key.contains("时间") -> Icons.Rounded.Schedule
    // Events / Conventions / Booths / Venues
    key.contains("展会") || key.contains("LIVE") || key.contains("音乐会") -> Icons.Rounded.Festival
    key.contains("摊位") -> Icons.Rounded.Storefront
    key.contains("活动") || key.contains("事件") -> Icons.Rounded.Event
    key.contains("地点") || key.contains("地区") || key.contains("城市") || key.contains("所在地") -> Icons.Rounded.Place
    // Music / Albums / Tracks
    key.contains("专辑名称") || key.contains("专辑碟数") || key.contains("碟号") || key.contains("曲目专辑") || key.contains("光盘") || key.contains("软盘") -> Icons.Rounded.Album
    key.contains("音轨") || key.contains("曲目") -> Icons.AutoMirrored.Rounded.QueueMusic
    key.contains("风格") || key.contains("流派") -> Icons.Rounded.GraphicEq
    key.contains("原曲") || key.contains("作曲") || key.contains("编曲") || key.contains("演奏") || key.contains("MIDI") || key.contains("音乐") -> Icons.Rounded.MusicNote
    key.contains("演唱") || key.contains("翻唱") || key.contains("配音") -> Icons.Rounded.Mic
    key.contains("选材") || key.contains("来源") || key.contains("首发") || key.contains("初发布") || key.contains("初登场") || key.contains("出现作品") -> Icons.Rounded.LibraryMusic
    // Creators / Circles / People / Roles
    key.contains("画师") || key.contains("原画") || key.contains("原型师") -> Icons.Rounded.Brush
    key.contains("作词") || key.contains("剧本") || key.contains("歌词") -> Icons.Rounded.EditNote
    key.contains("社团") || key.contains("制作方") || key.contains("出品方") || key.contains("发售方") || key.contains("主办方") -> Icons.Rounded.Groups
    key.contains("角色") || key.contains("登场人物") -> Icons.Rounded.Face
    key.contains("人物") || key.contains("人员") || key.contains("性别") || key.contains("职位") -> Icons.Rounded.Person
    // Translations / Languages / Names
    key.contains("译名") || key.contains("语言") || key.contains("日文") || key.contains("英文") || key.contains("中文") -> Icons.Rounded.Translate
    key.contains("名称") || key.contains("别名") || key.contains("真名") || key.contains("曾用名") || key.contains("name") -> Icons.Rounded.Badge
    // Games / Software / Platforms
    key.contains("游戏") || key.contains("体验版") || key.contains("PlayDoujin") -> Icons.Rounded.SportsEsports
    key.contains("平台") || key.contains("软件") -> Icons.Rounded.Devices
    // Books / Print / Pages / Dimensions
    key.contains("同人志") || key.contains("单行本") || key.contains("出版社") || key.contains("页数") -> Icons.AutoMirrored.Rounded.MenuBook
    key.contains("尺寸") -> Icons.Rounded.Straighten
    // Video
    key.contains("视频") -> Icons.Rounded.Videocam
    // Numbers / Serials / Catalog IDs / Counts
    key.contains("编号") || key.contains("序号") || key.contains("届数") -> Icons.Rounded.Tag
    key.contains("数") -> Icons.Rounded.Numbers
    // Rating / Age / Status / Fortune / Special
    key.contains("年龄") || key.contains("分级") -> Icons.Rounded.Shield
    key.contains("神签") || key.contains("运势") || key.contains("限定") || key.contains("ZUN") -> Icons.Rounded.AutoAwesome
    key.contains("类型") || key.contains("类别") || key.contains("属性") || key.contains("系列") || key.contains("模型") || key.contains("周边") -> Icons.Rounded.Category
    key.contains("状态") || key.contains("发行") || key.contains("有无") -> Icons.Rounded.ConfirmationNumber
    key.contains("备注") || key.contains("概要") || key.contains("描述") -> Icons.Rounded.EditNote
    // Clean neutral fallback (never a wall of heavy red (i) circles)
    else -> Icons.Rounded.BookmarkBorder
}

@Composable
private fun CommentThreadItem(
    thread: CommentThreadNode,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val allReplies = remember(thread) { thread.flattenReplies() }
    val previewLimit = 3
    val visibleReplies = if (isExpanded || allReplies.size <= previewLimit) {
        allReplies
    } else {
        allReplies.take(previewLimit)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .padding(vertical = 4.dp)
    ) {
        CommentNodeRow(
            node = thread,
            isRoot = true,
            replyCount = thread.totalReplyCount
        )

        visibleReplies.forEach { reply ->
            CommentNodeRow(
                node = reply,
                isRoot = false,
                replyCount = 0
            )
        }

        if (allReplies.size > previewLimit) {
            val remaining = allReplies.size - previewLimit
            Row(
                modifier = Modifier
                    .padding(start = 34.dp, top = 2.dp, bottom = 8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isExpanded) "收起回复" else "展开其余 $remaining 条回复",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(16.dp)
                        .rotate(if (isExpanded) 180f else 0f)
                )
            }
        }
    }
}

@Composable
private fun CommentNodeRow(
    node: CommentThreadNode,
    isRoot: Boolean,
    replyCount: Int
) {
    val comment = node.comment
    val dateStr = remember(comment.timestamp) {
        if (comment.timestamp <= 0L) "" else {
            val ms = if (comment.timestamp < 10_000_000_000L) comment.timestamp * 1000L else comment.timestamp
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(ms))
        }
    }

    val visualDepth = node.depth.coerceAtMost(3)
    val startIndent = when (visualDepth) {
        0 -> 0.dp
        1 -> 28.dp
        2 -> 46.dp
        else -> 62.dp
    }
    val guideColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    val avatarSize = if (isRoot) 34.dp else 24.dp
    val avatarBg = when {
        isRoot -> MaterialTheme.colorScheme.primaryContainer
        visualDepth == 1 -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer
    }
    val avatarFg = when {
        isRoot -> MaterialTheme.colorScheme.onPrimaryContainer
        visualDepth == 1 -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onTertiaryContainer
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (!isRoot) {
                    Modifier.drawBehind {
                        val lineX = (startIndent - 12.dp).toPx().coerceAtLeast(4f)
                        drawLine(
                            color = guideColor,
                            start = Offset(lineX, 0f),
                            end = Offset(lineX, size.height),
                            strokeWidth = 1.5.dp.toPx()
                        )
                    }
                } else {
                    Modifier
                }
            )
            .padding(start = startIndent)
    ) {
        if (!isRoot) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = if (isRoot) 10.dp else 8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(avatarSize)
                    .clip(CircleShape)
                    .background(avatarBg),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = comment.username.take(1).uppercase(),
                    style = if (isRoot) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall,
                    color = avatarFg,
                    fontWeight = FontWeight.Bold
                )
                AsyncImage(
                    model = comment.avatarUrl,
                    contentDescription = comment.username,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.width(if (isRoot) 12.dp else 8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = comment.username,
                            style = if (isRoot) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (node.depth >= 2 && !node.replyToUsername.isNullOrBlank()) {
                            Text(
                                text = " ▸ ",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "@${node.replyToUsername}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (comment.likeCount > 0) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.ThumbUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "${comment.likeCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = comment.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    lineHeight = 20.sp
                )
                if (dateStr.isNotBlank() || (isRoot && replyCount > 0)) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (dateStr.isNotBlank()) {
                            Text(
                                text = dateStr,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isRoot && replyCount > 0) {
                            Text(
                                text = "$replyCount 条回复",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Official Material 3 Adaptive Supporting Pane for Expanded/Large screens (>= 840dp).
 * Renders persistent, side-by-side TOC / Navboxes / Comments without obstructing the article body.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArticleSupportingPane(
    title: String,
    tocSections: List<WikiSection>,
    navboxes: List<NavboxGroup>,
    breadcrumbs: List<BreadcrumbUiItem>,
    onDismissBreadcrumbs: () -> Unit,
    popularComments: List<FlowThreadComment>,
    latestComments: List<FlowThreadComment>,
    isLoadingComments: Boolean,
    commentTabIndex: Int,
    onCommentTabIndexChange: (Int) -> Unit,
    activeTab: Int,
    onActiveTabChange: (Int) -> Unit,
    onSectionClick: (index: String, anchor: String, title: String) -> Unit,
    onOpenArticle: (String) -> Unit,
    onClosePane: () -> Unit
) {
    val totalComments = latestComments.size.coerceAtLeast(popularComments.size)
    val tabLabels = listOf(
        "目录",
        "导航",
        if (totalComments > 0) "评论 $totalComments" else "评论"
    )
    val safeTab = activeTab.coerceIn(0, tabLabels.lastIndex)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxSize()
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            VerticalDivider(
                thickness = 0.8.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                        tabLabels.forEachIndexed { idx, label ->
                            SegmentedButton(
                                selected = safeTab == idx,
                                onClick = { onActiveTabChange(idx) },
                                shape = SegmentedButtonDefaults.itemShape(idx, tabLabels.size),
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                    IconButton(
                        onClick = onClosePane,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "收起侧边栏",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                when (safeTab) {
                    0 -> {
                        if (tocSections.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "本词条暂无章节目录",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            val minTocLevel = tocSections.minOfOrNull { it.level } ?: 1
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                contentPadding = PaddingValues(bottom = 24.dp)
                            ) {
                                itemsIndexed(tocSections) { idx, sec ->
                                    val depth = (sec.level - minTocLevel).coerceIn(0, 3)
                                    val isTop = depth == 0
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                onSectionClick(sec.index, sec.anchor, sec.title)
                                            }
                                            .padding(
                                                start = (10 + depth * 14).dp,
                                                end = 10.dp,
                                                top = if (isTop) 9.dp else 7.dp,
                                                bottom = if (isTop) 9.dp else 7.dp
                                            ),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = sec.number.ifBlank { "${idx + 1}" },
                                            style = if (isTop) {
                                                MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                            } else {
                                                MaterialTheme.typography.labelSmall
                                            },
                                            color = if (isTop) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.tertiary
                                            }
                                        )
                                        Text(
                                            text = sec.title,
                                            style = if (isTop) {
                                                MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                                            } else {
                                                MaterialTheme.typography.bodySmall
                                            },
                                            color = if (isTop) {
                                                MaterialTheme.colorScheme.onSurface
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        if (navboxes.isEmpty() && breadcrumbs.size < 2) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "本词条暂无关联导航",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                contentPadding = PaddingValues(bottom = 24.dp)
                            ) {
                                if (breadcrumbs.size >= 2) {
                                    item(key = "supporting_breadcrumbs") {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = "跳转路径",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            ArticleBreadcrumbTrail(
                                                items = breadcrumbs,
                                                onDismiss = onDismissBreadcrumbs,
                                                compact = true,
                                                contentPadding = PaddingValues(0.dp)
                                            )
                                            if (navboxes.isNotEmpty()) {
                                                HorizontalDivider(
                                                    thickness = 0.6.dp,
                                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                                    modifier = Modifier.padding(top = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                items(navboxes) { group ->
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = group.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            group.links.forEachIndexed { idx, link ->
                                                ExpressiveCategoryChip(
                                                    label = link.title,
                                                    useSecondary = idx % 2 == 0,
                                                    onClick = {
                                                        if (!link.isRedLink) onOpenArticle(link.targetPage)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        if (popularComments.isNotEmpty() && latestComments.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                horizontalArrangement = Arrangement.End
                            ) {
                                val subTabs = listOf("热门", "最新")
                                SingleChoiceSegmentedButtonRow {
                                    subTabs.forEachIndexed { idx, label ->
                                        SegmentedButton(
                                            selected = commentTabIndex == idx,
                                            onClick = { onCommentTabIndexChange(idx) },
                                            shape = SegmentedButtonDefaults.itemShape(idx, subTabs.size),
                                            label = {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        val showingPopular = when {
                            popularComments.isEmpty() -> false
                            latestComments.isEmpty() -> true
                            else -> commentTabIndex == 0
                        }
                        val shownThreads = remember(popularComments, latestComments, showingPopular) {
                            if (showingPopular) {
                                buildCommentThreads(popularComments, extraRepliesPool = latestComments)
                            } else {
                                buildCommentThreads(latestComments)
                            }
                        }
                        var expandedThreadIds by remember(title, showingPopular) {
                            mutableStateOf(emptySet<String>())
                        }

                        when {
                            isLoadingComments -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 36.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    LoadingIndicator(color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            shownThreads.isEmpty() -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "暂无访客评论",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            else -> {
                                LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                                    itemsIndexed(shownThreads, key = { idx, t -> "${t.comment.id}_$idx" }) { idx, thread ->
                                        if (idx > 0) {
                                            HorizontalDivider(
                                                thickness = 0.6.dp,
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                                            )
                                        }
                                        val isExpanded = thread.comment.id in expandedThreadIds
                                        CommentThreadItem(
                                            thread = thread,
                                            isExpanded = isExpanded,
                                            onToggleExpand = {
                                                expandedThreadIds = if (isExpanded) {
                                                    expandedThreadIds - thread.comment.id
                                                } else {
                                                    expandedThreadIds + thread.comment.id
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Lightweight Material 3 Expressive navigation breadcrumb trail for cross-page & same-page jumps.
 * Built strictly from standard Compose / Material 3 components (Row + LazyRow + CircleShape Surface + ChevronRight + Close).
 */
@Composable
private fun ArticleBreadcrumbTrail(
    items: List<BreadcrumbUiItem>,
    onDismiss: () -> Unit,
    compact: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp),
    modifier: Modifier = Modifier
) {
    if (items.size < 2) return
    val rowState = rememberLazyListState()
    LaunchedEffect(items.size, items.lastOrNull()?.label) {
        val lastIdx = (items.size - 1).coerceAtLeast(0)
        rowState.animateScrollToItem(lastIdx)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        LazyRow(
            state = rowState,
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            itemsIndexed(
                items = items,
                key = { idx, item -> "${idx}_${item.label}" }
            ) { idx, item ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (idx > 0) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                            modifier = Modifier.size(if (compact) 14.dp else 15.dp)
                        )
                    }
                    if (item.isCurrent) {
                        Surface(
                            shape = CircleShape,
                            color = if (item.isSamePage) {
                                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.86f)
                            } else {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.84f)
                            }
                        ) {
                            Text(
                                text = item.label,
                                style = if (compact) {
                                    MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium)
                                } else {
                                    MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium)
                                },
                                color = if (item.isSamePage) {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .widthIn(max = if (compact) 120.dp else 136.dp)
                                    .padding(
                                        horizontal = if (compact) 9.dp else 11.dp,
                                        vertical = if (compact) 4.dp else 5.dp
                                    )
                            )
                        }
                    } else {
                        Surface(
                            onClick = item.onClick,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                width = 0.6.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                        ) {
                            Text(
                                text = item.label,
                                style = if (compact) {
                                    MaterialTheme.typography.labelSmall
                                } else {
                                    MaterialTheme.typography.labelMedium
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .widthIn(max = if (compact) 104.dp else 118.dp)
                                    .padding(
                                        horizontal = if (compact) 9.dp else 11.dp,
                                        vertical = if (compact) 4.dp else 5.dp
                                    )
                            )
                        }
                    }
                }
            }
        }
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(if (compact) 28.dp else 32.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "关闭路径面板",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size(if (compact) 15.dp else 16.dp)
            )
        }
    }
}
