package cc.thbwiki.reader.data.parser.templates

import cc.thbwiki.reader.data.directory.eventworks.EventWorksDirectoryPlugin
import cc.thbwiki.reader.data.model.NavboxGroup
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.parser.templates.album.StaffListParser
import cc.thbwiki.reader.data.parser.templates.categorytree.CategoryTreeParser
import cc.thbwiki.reader.data.parser.templates.code.CodeBlockParser
import cc.thbwiki.reader.data.parser.templates.collapsible.CollapsibleParser
import cc.thbwiki.reader.data.parser.templates.dialogue.DialogueCardParser
import cc.thbwiki.reader.data.parser.templates.directory.CharacterDirectoryParser
import cc.thbwiki.reader.data.parser.templates.disambiguation.DisambigHatnoteParser
import cc.thbwiki.reader.data.parser.templates.flow.FlowDiscussionParser
import cc.thbwiki.reader.data.parser.templates.media.MediaEmbedParser
import cc.thbwiki.reader.data.parser.templates.multiimage.MultiImageParser
import cc.thbwiki.reader.data.parser.templates.musicroom.MusicRoomCitationParser
import cc.thbwiki.reader.data.parser.templates.navbox.NavboxParser
import cc.thbwiki.reader.data.parser.templates.neta.NetaCardParser
import cc.thbwiki.reader.data.parser.templates.notice.NoticeBannerParser
import cc.thbwiki.reader.data.parser.templates.novel.NovelTextParser
import cc.thbwiki.reader.data.parser.templates.omikuji.OmikujiParser
import cc.thbwiki.reader.data.parser.templates.poem.PoemParser
import cc.thbwiki.reader.data.parser.templates.quote.QuoteTemplateParser
import cc.thbwiki.reader.data.parser.templates.tabber.TabberParser
import cc.thbwiki.reader.data.parser.templates.timeline.GraphicalTimelineParser
import cc.thbwiki.reader.data.parser.templates.translationtable.TranslationTableParser
import cc.thbwiki.reader.data.parser.templates.workcard.WorkCardParser
import cc.thbwiki.reader.ui.components.plugins.SandboxWebGamePlugin
import org.jsoup.nodes.Element

/**
 * Mutable dispatch context passed to container/element-level [BlockTemplateHandler]s during
 * DOM traversal in [cc.thbwiki.reader.data.parser.WikiHtmlParser].
 */
class BlockDispatchContext(
    val templateContext: TemplateParseContext,
    val chartsById: Map<String, WikiBlock.StatChart>,
    val consumedChartIds: MutableSet<String>,
    val navboxesOut: MutableList<NavboxGroup>,
    val resultBlocks: MutableList<WikiBlock>,
    val pagePlugins: Map<String, WikiBlock> = emptyMap()
)

/**
 * Outcome returned by a [BlockTemplateHandler] after inspecting a matched DOM element.
 */
sealed interface BlockDispatchOutcome {
    /** Handler did not claim the element; continue evaluating lower-priority handlers / HTML tags. */
    data object Pass : BlockDispatchOutcome

    /** Handler claimed the element and intentionally produced zero blocks (e.g. ignored/mobile duplicate). */
    data object Ignore : BlockDispatchOutcome

    /** Handler suppressed visible output (e.g. `.hide-header`), while asking [WikiHtmlParser] to keep its anchors. */
    data object CollectAnchorsOnly : BlockDispatchOutcome

    /** Handler asks [WikiHtmlParser] to unwrap and recursively parse `element.children()`. */
    data object UnwrapChildren : BlockDispatchOutcome

    /** Handler mutated [BlockDispatchContext.resultBlocks] directly (e.g. merging into previous block). */
    data object HandledInPlace : BlockDispatchOutcome

    /** Handler produced one or more blocks to append to the output stream. */
    data class Handled(val blocks: List<WikiBlock>) : BlockDispatchOutcome
}

/**
 * Contract for a self-contained container/element-level THBWiki template parser.
 * Mirrors [TableTemplateHandler] so both table and non-table templates share a unified,
 * priority-ordered, contract-first registration pipeline.
 */
interface BlockTemplateHandler {
    val id: String
    val priority: Int
    fun matches(el: Element, ctx: BlockDispatchContext): Boolean
    fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome
}

/**
 * Central priority-ordered registry of container/element-level THBWiki template handlers.
 *
 * Replaces 25+ hardcoded template branches previously inlined inside `WikiHtmlParser.parseElementsInto`,
 * enabling deterministic Pass 1 (`template-*` / `data-thb-*`) contract routing alongside legacy
 * Pass 2 class/DOM heuristics.
 */
object BlockTemplateRegistry {

    private val handlers: List<BlockTemplateHandler> = listOf(
        ContractIgnoreBlockHandler,
        HiddenHeadingBlockHandler,
        ContractLayoutUnwrapBlockHandler,
        PagePluginPlaceholderBlockHandler,
        StatChartBlockHandler,
        AgeGateBlockHandler,
        SandboxWebGamePlugin.blockHandler,
        EventWorksDirectoryPlugin.blockHandler,
        FlowDiscussionBlockHandler,
        WebInteractiveFallbackBlockHandler,
        CharacterDirectoryBlockHandler,
        GraphicalTimelineBlockHandler,
        WorkCardBlockHandler,
        NetaCardBlockHandler,
        MultiImageBlockHandler,
        NovelTextBlockHandler,
        MusicRoomCitationBlockHandler,
        StaffListBlockHandler,
        NavFrameBlockHandler,
        CodeHighlightBlockHandler,
        CategoryTreeBlockHandler,
        DisambigHatnoteBlockHandler,
        MediaEmbedBlockHandler,
        NavboxBlockHandler,
        OmikujiBlockHandler,
        TabberBlockHandler,
        CollapsibleBlockHandler,
        GalleryBlockHandler,
        ThumbFigureBlockHandler,
        DialogueCardBlockHandler,
        AudioBlockHandler,
        PoemBlockHandler,
        NoticeContainerBlockHandler,
        QuoteDivBlockHandler,
        RawTranslationContainerBlockHandler
    ).sortedByDescending { it.priority }

    fun registeredIds(): List<String> = handlers.map { it.id }

    fun dispatch(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        for (handler in handlers) {
            if (handler.matches(el, ctx)) {
                val outcome = handler.parse(el, ctx)
                if (outcome !is BlockDispatchOutcome.Pass) {
                    return outcome
                }
            }
        }
        return BlockDispatchOutcome.Pass
    }
}

private object ContractIgnoreBlockHandler : BlockTemplateHandler {
    override val id = "contract_ignore"
    override val priority = 200

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        TemplateContract.isIgnored(el)

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome =
        BlockDispatchOutcome.Ignore
}

private object HiddenHeadingBlockHandler : BlockTemplateHandler {
    override val id = "hidden_heading"
    override val priority = 198

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.hasClass("hide-header") ||
            el.hasClass(TemplateContract.CLASS_HIDDEN_HEADING) ||
            TemplateContract.blockType(el) == "hidden-heading"

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome =
        BlockDispatchOutcome.CollectAnchorsOnly
}

private object ContractLayoutUnwrapBlockHandler : BlockTemplateHandler {
    override val id = "contract_layout_unwrap"
    override val priority = 195

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        !el.tagName().equals("table", ignoreCase = true) && TemplateContract.isLayoutUnwrap(el)

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome =
        BlockDispatchOutcome.UnwrapChildren
}

private object PagePluginPlaceholderBlockHandler : BlockTemplateHandler {
    override val id = "page_directory_plugin"
    override val priority = 190

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        ctx.pagePlugins.isNotEmpty() && el.hasAttr(PageDirectoryPluginRegistry.ATTR_PLACEHOLDER)

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val key = el.attr(PageDirectoryPluginRegistry.ATTR_PLACEHOLDER)
        val block = ctx.pagePlugins[key] ?: return BlockDispatchOutcome.Ignore
        return BlockDispatchOutcome.Handled(listOf(block))
    }
}

private object StatChartBlockHandler : BlockTemplateHandler {
    override val id = "stat_chart"
    override val priority = 180

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        ctx.chartsById.isNotEmpty() && (
            el.id() in ctx.chartsById ||
                el.hasClass("srf-jqplot") ||
                el.className().contains("srf-jqplot")
            )

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val matchedIds = LinkedHashSet<String>()
        if (el.id() in ctx.chartsById) matchedIds += el.id()
        el.select("[id]").forEach { desc ->
            val cid = desc.id()
            if (cid in ctx.chartsById) matchedIds += cid
        }
        val out = mutableListOf<WikiBlock>()
        matchedIds.forEach { cid ->
            if (ctx.consumedChartIds.add(cid)) {
                ctx.chartsById[cid]?.let { out += it }
            }
        }
        return BlockDispatchOutcome.Handled(out)
    }
}

private object AgeGateBlockHandler : BlockTemplateHandler {
    override val id = "age_gate"
    override val priority = 176

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.id().equals("comfirm-access", ignoreCase = true) ||
            el.id().equals("confirm-access", ignoreCase = true) ||
            el.hasClass(TemplateContract.CLASS_AGE_GATE) ||
            TemplateContract.blockType(el) == "age-gate"

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val cond = el.attr(TemplateContract.ATTR_RATING_COND).trim()
        val rawText = el.text().replace(Regex("\\s+"), " ").trim()
        val message = when {
            rawText.isNotBlank() && cond.isNotBlank() && !rawText.contains(cond) ->
                "分级限制（$cond）：$rawText"
            rawText.isNotBlank() -> rawText
            cond.isNotBlank() -> "本页面包含受限内容（$cond），请确认符合阅读条件后继续浏览。"
            else -> "本页面包含年龄或内容取用限制提示，请确认后继续浏览。"
        }
        return BlockDispatchOutcome.Handled(
            listOf(
                WikiBlock.Callout(
                    title = "内容取用限制提示",
                    text = message,
                    tone = "danger"
                )
            )
        )
    }
}

private object WebInteractiveFallbackBlockHandler : BlockTemplateHandler {
    override val id = "web_interactive_fallback"
    override val priority = 172

    private fun isCalendarWidget(el: Element): Boolean =
        el.hasClass("app-calendar") ||
            el.hasClass(TemplateContract.CLASS_WIDGET_CALENDAR) ||
            el.selectFirst("> .app-calendar") != null

    /**
     * Returns true when [el] exposes clickable internal wiki links carrying custom `#urlget`
     * query parameters that are natively rendered & refreshed in-place by the client.
     */
    private fun hasNativeUrlGetLinks(el: Element, ctx: BlockDispatchContext): Boolean =
        el.select("a[href]").any { anchor ->
            val target = ctx.templateContext.extractWikiTarget(anchor) ?: return@any false
            WikiTargetRef.parse(target).hasQueryParams
        }

    private fun hasAnyClickableWikiLink(el: Element, ctx: BlockDispatchContext): Boolean =
        el.select("a[href]").any { anchor ->
            ctx.templateContext.extractWikiTarget(anchor) != null
        }

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean {
        if (isCalendarWidget(el)) return true

        val explicitWebOnly = TemplateContract.isWebOnly(el)
        val isLegacyFilterOnly = !explicitWebOnly && el.id().equals("filter", ignoreCase = true)
        if (!explicitWebOnly && !isLegacyFilterOnly) return false

        // Do not intercept `#urlget`-driven interactive panels (e.g. tag/event filter tables) that
        // already work natively in-app via custom query parameter passthrough.
        if (hasNativeUrlGetLinks(el, ctx)) return false

        // Legacy `#filter` containers without `.template-web-only` / `data-thb-fallback` that still
        // contain normal clickable wiki links (e.g. static filter tables) are excluded from Navbox
        // via `TemplateContract.isExcludedFromNavbox`, and should render normally instead of being
        // hidden behind a browser-only callout.
        if (isLegacyFilterOnly && hasAnyClickableWikiLink(el, ctx)) return false

        return true
    }

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        if (isCalendarWidget(el)) {
            return BlockDispatchOutcome.Handled(listOf(WikiBlock.ThbCalendar))
        }
        val isFilter = TemplateContract.isFilterWidget(el)
        val title = when {
            isFilter -> "网页交互筛选面板"
            else -> "网页交互组件"
        }
        val body = when {
            isFilter -> "此处为站内动态筛选面板，如需按标签交互筛选，请点击右上角菜单「在浏览器中打开」。"
            else -> "此处为依赖网页脚本运行的交互式组件，请点击右上角菜单「在浏览器中打开」体验完整功能。"
        }
        return BlockDispatchOutcome.Handled(
            listOf(
                WikiBlock.Callout(
                    title = title,
                    text = body,
                    tone = "info"
                )
            )
        )
    }
}

private object CharacterDirectoryBlockHandler : BlockTemplateHandler {
    override val id = "character_directory"
    override val priority = 170

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.id() == "chara-list" || el.hasClass("chara-list") || TemplateContract.blockType(el) == "roster"

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val block = CharacterDirectoryParser.parse(el, ctx.templateContext)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object GraphicalTimelineBlockHandler : BlockTemplateHandler {
    override val id = "graphical_timeline"
    override val priority = 168

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        GraphicalTimelineParser.matches(el)

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val block = GraphicalTimelineParser.parse(el, ctx.templateContext)
            ?: return BlockDispatchOutcome.Pass
        return BlockDispatchOutcome.Handled(listOf(block))
    }
}

private object FlowDiscussionBlockHandler : BlockTemplateHandler {
    override val id = "flow_discussion"
    override val priority = 174

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        FlowDiscussionParser.matches(el)

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val block = FlowDiscussionParser.parse(el, ctx.templateContext)
            ?: return BlockDispatchOutcome.Pass
        return BlockDispatchOutcome.Handled(listOf(block))
    }
}

private object WorkCardBlockHandler : BlockTemplateHandler {
    override val id = "work_card"
    override val priority = 165

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.hasClass("simple_work") ||
            el.hasClass("detail_work") ||
            el.hasClass(TemplateContract.CLASS_WORK_CARD) ||
            TemplateContract.blockType(el) == "work-card"

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val block = WorkCardParser.parse(el, ctx.templateContext)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object NetaCardBlockHandler : BlockTemplateHandler {
    override val id = "neta_card"
    override val priority = 162

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.hasClass("neta-card") ||
            el.hasClass(TemplateContract.CLASS_NETA_CARD) ||
            TemplateContract.blockType(el) == "neta-card"

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val block = NetaCardParser.parse(el, ctx.templateContext)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object MultiImageBlockHandler : BlockTemplateHandler {
    override val id = "multi_image"
    override val priority = 160

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.hasClass("multi-image")

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val block = MultiImageParser.parse(el, ctx.templateContext)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object NovelTextBlockHandler : BlockTemplateHandler {
    override val id = "novel_text"
    override val priority = 155

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.hasClass("novel-text")

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        NovelTextParser.parseSingle(el, ctx.templateContext)?.let {
            NovelTextParser.appendToBlocks(it, ctx.resultBlocks)
        }
        return BlockDispatchOutcome.HandledInPlace
    }
}

private object MusicRoomCitationBlockHandler : BlockTemplateHandler {
    override val id = "musicroom_citation"
    override val priority = 150

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.hasClass("musicroom-citation")

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val block = MusicRoomCitationParser.parse(el, ctx.templateContext)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object StaffListBlockHandler : BlockTemplateHandler {
    override val id = "staff_list"
    override val priority = 145

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.hasClass("stafflist-wrapper") ||
            (el.tagName().equals("table", ignoreCase = true) && el.hasClass("stafflist"))

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val block = StaffListParser.parse(el, ctx.templateContext)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object NavFrameBlockHandler : BlockTemplateHandler {
    override val id = "nav_frame"
    override val priority = 140

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.hasClass("NavFrame")

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val block = CollapsibleParser.parseNavFrame(el, ctx.templateContext)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object CodeHighlightBlockHandler : BlockTemplateHandler {
    override val id = "code_highlight"
    override val priority = 135

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.hasClass("mw-highlight")

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val block = CodeBlockParser.parse(el)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object CategoryTreeBlockHandler : BlockTemplateHandler {
    override val id = "category_tree"
    override val priority = 130

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.hasClass("CategoryTreeTag")

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val block = CategoryTreeParser.parse(el, ctx.templateContext)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object DisambigHatnoteBlockHandler : BlockTemplateHandler {
    override val id = "disambig_hatnote"
    override val priority = 125

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        DisambigHatnoteParser.matches(el)

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val block = DisambigHatnoteParser.parse(el, ctx.templateContext)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object MediaEmbedBlockHandler : BlockTemplateHandler {
    override val id = "media_embed"
    override val priority = 120

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean {
        val tag = el.tagName().lowercase()
        if (MediaEmbedParser.isDirectEmbedElement(el)) return true
        return MediaEmbedParser.containsEmbedChild(el) &&
            (tag == "p" || el.select("p, h2, h3, h4").isEmpty())
    }

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val (vLinks, vThumb) = MediaEmbedParser.extractVideoLinks(el)
        if (vLinks.isEmpty()) {
            return if (MediaEmbedParser.isDirectEmbedElement(el)) {
                BlockDispatchOutcome.Handled(emptyList())
            } else {
                BlockDispatchOutcome.Pass
            }
        }
        val prev = ctx.resultBlocks.lastOrNull()
        if (prev is WikiBlock.VideoCard) {
            ctx.resultBlocks[ctx.resultBlocks.lastIndex] = prev.copy(
                thumbnailUrl = prev.thumbnailUrl ?: vThumb,
                links = (prev.links + vLinks).distinctBy { it.watchUrl }
                    .sortedBy { if (it.platform == "哔哩哔哩") 0 else 1 }
            )
        } else {
            ctx.resultBlocks += WikiBlock.VideoCard(
                title = "附带视频",
                thumbnailUrl = vThumb,
                links = vLinks.sortedBy { if (it.platform == "哔哩哔哩") 0 else 1 }
            )
        }
        return BlockDispatchOutcome.HandledInPlace
    }
}

private object NavboxBlockHandler : BlockTemplateHandler {
    override val id = "navbox"
    override val priority = 115

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.hasClass("navbox") && !TemplateContract.isExcludedFromNavbox(el)

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val group = NavboxParser.parse(el, ctx.templateContext)
        return if (group != null) {
            ctx.navboxesOut += group
            BlockDispatchOutcome.Handled(listOf(WikiBlock.NavboxCard(group)))
        } else {
            BlockDispatchOutcome.Handled(emptyList())
        }
    }
}

private object OmikujiBlockHandler : BlockTemplateHandler {
    override val id = "omikuji"
    override val priority = 110

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.hasClass("omikuji-container") || TemplateContract.blockType(el) == "omikuji"

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val block = OmikujiParser.parse(el, ctx.templateContext)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object TabberBlockHandler : BlockTemplateHandler {
    override val id = "tabber"
    override val priority = 105

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.hasClass("tabber")

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val block = TabberParser.parse(el, ctx.templateContext)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object CollapsibleBlockHandler : BlockTemplateHandler {
    override val id = "collapsible_container"
    override val priority = 100

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        !el.tagName().equals("table", ignoreCase = true) &&
            (el.hasClass("mw-collapsible") || el.hasClass(TemplateContract.CLASS_COLLAPSIBLE))

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val block = CollapsibleParser.parse(el, ctx.templateContext)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object GalleryBlockHandler : BlockTemplateHandler {
    override val id = "gallery"
    override val priority = 95

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.hasClass("gallery") || el.selectFirst("> ul.gallery") != null

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val galleryEl = if (el.hasClass("gallery")) el else el.selectFirst("> ul.gallery")!!
        val block = MediaEmbedParser.parseGallery(galleryEl, ctx.templateContext)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object ThumbFigureBlockHandler : BlockTemplateHandler {
    override val id = "thumb_figure"
    override val priority = 90

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.hasClass("thumb") ||
            el.hasClass(TemplateContract.CLASS_VERTICAL_GALLERY) ||
            el.tagName().equals("figure", ignoreCase = true)

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val block = MediaEmbedParser.parseThumb(el, ctx.templateContext)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object DialogueCardBlockHandler : BlockTemplateHandler {
    override val id = "dialogue_card"
    override val priority = 85

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.hasClass("dialogue-card") || el.hasClass("dialogue-status") || el.hasClass("dialogue-text")

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        if (el.hasClass("dialogue-card")) {
            val block = DialogueCardParser.parse(el, ctx.templateContext)
            return BlockDispatchOutcome.Handled(listOfNotNull(block))
        }
        val cue = el.text().trim()
        val block = if (cue.isNotBlank()) {
            WikiBlock.StageCue(text = cue, isBgm = cue.startsWith("BGM", ignoreCase = true))
        } else null
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object AudioBlockHandler : BlockTemplateHandler {
    override val id = "audio_track"
    override val priority = 80

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.tagName().equals("audio", ignoreCase = true) ||
            el.hasClass(TemplateContract.CLASS_AUDIO)

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val audioEl = if (el.tagName().equals("audio", ignoreCase = true)) {
            el
        } else {
            el.selectFirst("audio[src], audio source[src]")?.let { found ->
                if (found.tagName().equals("source", ignoreCase = true)) found.parent() ?: found else found
            } ?: return BlockDispatchOutcome.UnwrapChildren
        }
        val container = if (el.tagName().equals("audio", ignoreCase = true)) null else el
        val block = MediaEmbedParser.extractAudioTrack(audioEl, container)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object PoemBlockHandler : BlockTemplateHandler {
    override val id = "poem"
    override val priority = 75

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean =
        el.hasClass("tt-zhh") || el.hasClass("tt-jah") || el.hasClass("poem")

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        if (el.hasClass("tt-zhh") || el.hasClass("tt-jah")) {
            val block = PoemParser.parse(el, ctx.templateContext, isHeading = true)
            return BlockDispatchOutcome.Handled(listOfNotNull(block))
        }
        val audioEl = el.selectFirst("audio[src], audio source[src]")
        if (audioEl != null) {
            return BlockDispatchOutcome.Handled(listOfNotNull(MediaEmbedParser.extractAudioTrack(audioEl, el)))
        }
        // When `<div class="poem">` contains structured block children (lists, tables, headings, pre),
        // fall through to standard block recursion so paragraphs and lists stay cleanly separated.
        if (el.selectFirst("> ul, > ol, > dl, > table, > h1, > h2, > h3, > h4, > h5, > h6, > pre") != null) {
            return BlockDispatchOutcome.Pass
        }
        val block = PoemParser.parse(el, ctx.templateContext)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object NoticeContainerBlockHandler : BlockTemplateHandler {
    override val id = "notice_container"
    override val priority = 65

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean {
        val tag = el.tagName().lowercase()
        return (tag == "div" || tag == "section") && NoticeBannerParser.isNoticeContainer(el)
    }

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val block = NoticeBannerParser.parse(el, ctx.templateContext)
        return BlockDispatchOutcome.Handled(listOfNotNull(block))
    }
}

private object QuoteDivBlockHandler : BlockTemplateHandler {
    override val id = "quote_container"
    override val priority = 60

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean {
        val tag = el.tagName().lowercase()
        return (tag == "div" || tag == "section") && QuoteTemplateParser.isQuoteDivContainer(el)
    }

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val quote = QuoteTemplateParser.parseDiv(el, ctx.templateContext)
        return if (quote != null) {
            BlockDispatchOutcome.Handled(listOf(quote))
        } else {
            BlockDispatchOutcome.UnwrapChildren
        }
    }
}

private object RawTranslationContainerBlockHandler : BlockTemplateHandler {
    override val id = "raw_translation_container"
    override val priority = 55

    override fun matches(el: Element, ctx: BlockDispatchContext): Boolean {
        val tag = el.tagName().lowercase()
        return (tag == "div" || tag == "section") && TranslationTableParser.looksLikeRawTranslationContainer(el)
    }

    override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
        val parsed = TranslationTableParser.parseRawContainer(el, ctx.templateContext)
        return if (parsed.isNotEmpty()) {
            BlockDispatchOutcome.Handled(parsed)
        } else {
            BlockDispatchOutcome.UnwrapChildren
        }
    }
}
