package cc.thbwiki.reader.data.parser

import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.HomePortalData
import cc.thbwiki.reader.data.model.ListItemNode
import cc.thbwiki.reader.data.model.NavboxGroup
import cc.thbwiki.reader.data.model.ParsedHtmlResult
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import cc.thbwiki.reader.data.parser.templates.TemplateParserRegistry
import cc.thbwiki.reader.data.parser.templates.album.StaffListParser
import cc.thbwiki.reader.data.parser.templates.bilingual.BilingualDslParser
import cc.thbwiki.reader.data.parser.templates.categorytree.CategoryTreeParser
import cc.thbwiki.reader.data.parser.templates.code.CodeBlockParser
import cc.thbwiki.reader.data.parser.templates.collapsible.CollapsibleParser
import cc.thbwiki.reader.data.parser.templates.datatable.DataTableParser
import cc.thbwiki.reader.data.parser.templates.dialogue.DialogueCardParser
import cc.thbwiki.reader.data.parser.templates.directory.CharacterDirectoryParser
import cc.thbwiki.reader.data.parser.templates.disambiguation.DisambigHatnoteParser
import cc.thbwiki.reader.data.parser.templates.math.MathFormulaParser
import cc.thbwiki.reader.data.parser.templates.media.MediaEmbedParser
import cc.thbwiki.reader.data.parser.templates.multiimage.MultiImageParser
import cc.thbwiki.reader.data.parser.templates.musicroom.MusicRoomCitationParser
import cc.thbwiki.reader.data.parser.templates.musicroom.MusicRoomDslParser
import cc.thbwiki.reader.data.parser.templates.navbox.NavboxParser
import cc.thbwiki.reader.data.parser.templates.notice.NoticeBannerParser
import cc.thbwiki.reader.data.parser.templates.novel.NovelTextParser
import cc.thbwiki.reader.data.parser.templates.omikuji.OmikujiParser
import cc.thbwiki.reader.data.parser.templates.poem.PoemParser
import cc.thbwiki.reader.data.parser.templates.portal.HomePortalParser
import cc.thbwiki.reader.data.parser.templates.quote.QuoteTemplateParser
import cc.thbwiki.reader.data.parser.templates.source.SourceCitationParser
import cc.thbwiki.reader.data.parser.templates.style.CssColorParser
import cc.thbwiki.reader.data.parser.templates.tabber.TabberParser
import cc.thbwiki.reader.data.parser.templates.translationtable.TranslationTableParser
import cc.thbwiki.reader.data.parser.templates.workcard.WorkCardParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.net.URLDecoder

object WikiHtmlParser {

    private var heimuCounter = 0

    private val templateContext: TemplateParseContext = object : TemplateParseContext {
        override fun parseInlineNodes(nodes: List<Node>): List<WikiInlineSpan> =
            this@WikiHtmlParser.parseInlineNodes(nodes)

        override fun trimLeadingTrailingBlankLines(spans: List<WikiInlineSpan>): List<WikiInlineSpan> =
            this@WikiHtmlParser.trimLeadingTrailingBlankLines(spans)

        override fun extractBestImageUrl(img: Element): String? =
            this@WikiHtmlParser.extractBestImageUrl(img)

        override fun deriveFullImageUrl(url: String): String =
            this@WikiHtmlParser.deriveFullImageUrl(url)

        override fun extractWikiTarget(anchor: Element): String? =
            this@WikiHtmlParser.extractWikiTarget(anchor)

        override fun normalizeUrl(raw: String): String =
            this@WikiHtmlParser.normalizeUrl(raw).orEmpty()

        override fun extractLinePreservingText(el: Element): String =
            this@WikiHtmlParser.extractLinePreservingText(el)

        override fun cleanMusicRoomComment(raw: String): String =
            this@WikiHtmlParser.cleanMusicRoomComment(raw)

        override fun parseAllContentImagesIn(el: Element): List<GalleryImage> =
            this@WikiHtmlParser.parseAllContentImagesIn(el)

        override fun parseListElement(listEl: Element): List<ListItemNode> =
            this@WikiHtmlParser.parseListElement(listEl)

        override fun parseContainerBlocks(container: Element): List<WikiBlock> =
            this@WikiHtmlParser.parseContainer(container, mutableListOf())
    }

    suspend fun parse(html: String, sectionKey: String = ""): ParsedHtmlResult = withContext(Dispatchers.Default) {
        parseSync(html, sectionKey)
    }

    fun parseSync(html: String, sectionKey: String = ""): ParsedHtmlResult {
        if (html.isBlank()) {
            return ParsedHtmlResult(emptyList(), emptyList(), emptyMap())
        }
        val doc = Jsoup.parseBodyFragment(html)
        val root = doc.selectFirst(".mw-parser-output") ?: doc.body()

        // 1. Document-level footnote extraction & per-section normalization (with rich inline spans for math & links)
        val footnotes = FootnotePostProcessor.extractAndNormalize(root, sectionKey) { nodes ->
            trimLeadingTrailingBlankLines(parseInlineNodes(nodes))
        }

        // 2. Remove pure noise nodes (keep .navbox so we convert it into inline NavboxCard,
        // and keep THBWiki source-scope spans .bg-color-* and .Template-Fact source badges!)
        root.select("#toc, .toc, .disambig-description, script, style, .mw-editsection, .magnify, .mw-empty-elt").remove()
        // Remove hidden SEO / metadata elements (style="display:none") while keeping collapsible/tab panels
        root.select("[style]").forEach { el ->
            val st = el.attr("style").replace(" ", "").lowercase()
            if (st.contains("display:none")) {
                val keepHidden = el.hasClass("mw-collapsible-content") ||
                    el.hasClass("tabbertab") ||
                    el.hasClass("tabber-panel") ||
                    el.hasClass("bili-video-placeholder")
                if (!keepHidden) el.remove()
            }
        }
        root.select(".noprint").forEach { el ->
            val cls = el.className()
            val isSourceNode = el.hasClass("Template-Fact") ||
                cls.contains("bg-color-") ||
                el.selectFirst(".Template-Fact, [class*=\"bg-color-\"]") != null
            if (!isSourceNode) el.remove()
        }

        val navboxes = mutableListOf<NavboxGroup>()
        val blocks = when {
            MusicRoomDslParser.matches(root) -> MusicRoomDslParser.parse(root, navboxes, templateContext)
            BilingualDslParser.matches(root) -> BilingualDslParser.parse(root, navboxes, templateContext)
            else -> parseContainer(root, navboxes)
        }
        return ParsedHtmlResult(
            blocks = blocks,
            navboxes = navboxes,
            footnotes = footnotes
        )
    }

    private fun parseMusicRoomTable(table: Element): WikiBlock.MusicRoomSection? {
        val trs = table.select("> tbody > tr, > tr")
        return TemplateParserRegistry.dispatchTable(table, trs, templateContext) as? WikiBlock.MusicRoomSection
    }

    private fun extractLinePreservingText(el: Element): String {
        val sb = StringBuilder()
        fun walk(node: Node) {
            when (node) {
                is TextNode -> sb.append(node.wholeText)
                is Element -> {
                    val t = node.tagName().lowercase()
                    if (t == "br") {
                        sb.append('\n')
                    } else {
                        if (t == "p" && sb.isNotEmpty() && !sb.endsWith("\n")) sb.append('\n')
                        node.childNodes().forEach(::walk)
                        if (t == "p" && !sb.endsWith("\n")) sb.append('\n')
                    }
                }
            }
        }
        walk(el)
        return sb.toString()
    }

    private fun cleanMusicRoomComment(raw: String): String {
        val lines = raw.replace("\r\n", "\n")
            .split('\n')
            .map { line ->
                line.trimStart(' ', '\t', '\u00A0', '\u3000')
                    .trimEnd(' ', '\t', '\u00A0', '\u3000')
                    .replace(Regex("[ \\t\\u00A0\\u3000]{3,}"), "  ")
            }
        val collapsed = mutableListOf<String>()
        var lastBlank = true
        for (line in lines) {
            if (line.isBlank()) {
                if (!lastBlank) {
                    collapsed += ""
                    lastBlank = true
                }
            } else {
                collapsed += line
                lastBlank = false
            }
        }
        while (collapsed.isNotEmpty() && collapsed.last().isBlank()) {
            collapsed.removeAt(collapsed.lastIndex)
        }
        return collapsed.joinToString("\n")
    }


    private fun parseContainer(container: Element, navboxesOut: MutableList<NavboxGroup>): List<WikiBlock> {
        val result = mutableListOf<WikiBlock>()
        for (child in container.children()) {
            val tag = child.tagName().lowercase()
            when {
                // THBWiki official character roster Vue widget (<div id="chara-list" class="chara-list">)
                child.id() == "chara-list" || child.hasClass("chara-list") -> {
                    CharacterDirectoryParser.parse(child, templateContext)?.let { result += it }
                }

                // THBWiki circle work list card (<div class="simple_work">) -> compact horizontal WorkCard
                child.hasClass("simple_work") -> {
                    WorkCardParser.parse(child, templateContext)?.let { result += it }
                }

                // THBWiki side-by-side image comparison (`模板:并列图像`, <div class="multi-image">)
                child.hasClass("multi-image") -> {
                    MultiImageParser.parse(child, templateContext)?.let { result += it }
                }

                // THBWiki official light-novel prose (`模板:引用小说`, <div class="novel-text">)
                child.hasClass("novel-text") -> {
                    NovelTextParser.parseSingle(child, templateContext)?.let {
                        NovelTextParser.appendToBlocks(it, result)
                    }
                }

                // THBWiki Music Room inline citation (`模板:音乐室引用`, <div class="musicroom-citation">)
                child.hasClass("musicroom-citation") -> {
                    MusicRoomCitationParser.parse(child, templateContext)?.let { result += it }
                }

                // THBWiki doujin album staff roster (<div class="stafflist-wrapper"> / <table class="stafflist">)
                child.hasClass("stafflist-wrapper") || (tag == "table" && child.hasClass("stafflist")) -> {
                    StaffListParser.parse(child, templateContext)?.let { result += it }
                }

                // Legacy collapsible NavFrame
                child.hasClass("NavFrame") -> {
                    CollapsibleParser.parseNavFrame(child, templateContext)?.let { result += it }
                }

                // MediaWiki SyntaxHighlight (<div class="mw-highlight mw-highlight-lang-*">)
                child.hasClass("mw-highlight") -> {
                    CodeBlockParser.parse(child)?.let { result += it }
                }

                // MediaWiki CategoryTree (<div class="CategoryTreeTag">)
                child.hasClass("CategoryTreeTag") -> {
                    CategoryTreeParser.parse(child, templateContext)?.let { result += it }
                }

                // Top-of-article disambiguation hatnote (模板:消歧义 / <div class="disambig-box">)
                child.hasClass("disambig-box") -> {
                    DisambigHatnoteParser.parse(child, templateContext)?.let { result += it }
                }

                // Ornamental horizontal rule (<hr />)
                tag == "hr" -> {
                    result += WikiBlock.Divider
                }

                // Embedded YouTube / Bilibili / SoundCloud / Niconico / NetEase / Vimeo containers
                child.hasClass("bilibili-video-container") ||
                    (child.selectFirst("iframe[src*=youtube], iframe[src*=soundcloud], iframe[src*=nicovideo], iframe[src*=music.163.com], iframe[src*=vimeo], .bilibili-video-container") != null &&
                        (tag == "p" || child.select("p, h2, h3, h4").isEmpty())) -> {
                    val (vLinks, vThumb) = MediaEmbedParser.extractVideoLinks(child)
                    if (vLinks.isNotEmpty()) {
                        val prev = result.lastOrNull()
                        if (prev is WikiBlock.VideoCard) {
                            result[result.lastIndex] = prev.copy(
                                thumbnailUrl = prev.thumbnailUrl ?: vThumb,
                                links = (prev.links + vLinks).distinctBy { it.watchUrl }
                                    .sortedBy { if (it.platform == "哔哩哔哩") 0 else 1 }
                            )
                        } else {
                            result += WikiBlock.VideoCard(
                                title = "附带视频",
                                thumbnailUrl = vThumb,
                                links = vLinks.sortedBy { if (it.platform == "哔哩哔哩") 0 else 1 }
                            )
                        }
                    }
                }

                // Navbox -> inline expandable NavboxCard + register in navboxesOut
                child.hasClass("navbox") -> {
                    extractNavboxGroup(child)?.let { group ->
                        navboxesOut += group
                        result += WikiBlock.NavboxCard(group)
                    }
                }

                child.hasClass("omikuji-container") -> {
                    OmikujiParser.parse(child, templateContext)?.let { result += it }
                }

                child.hasClass("tabber") -> {
                    TabberParser.parse(child, templateContext)?.let { result += it }
                }

                child.hasClass("mw-collapsible") && tag != "table" -> {
                    CollapsibleParser.parse(child, templateContext)?.let { result += it }
                }

                child.hasClass("gallery") || child.selectFirst("> ul.gallery") != null -> {
                    val galleryEl = if (child.hasClass("gallery")) child else child.selectFirst("> ul.gallery")!!
                    MediaEmbedParser.parseGallery(galleryEl, templateContext)?.let { result += it }
                }

                child.hasClass("thumb") || tag == "figure" -> {
                    MediaEmbedParser.parseThumb(child, templateContext)?.let { result += it }
                }

                // THBWiki HTML Dialogue cards & stage cues (NS 508 rendered via template)
                child.hasClass("dialogue-card") -> {
                    DialogueCardParser.parse(child, templateContext)?.let { result += it }
                }

                child.hasClass("dialogue-status") || child.hasClass("dialogue-text") -> {
                    val cue = child.text().trim()
                    if (cue.isNotBlank()) {
                        result += WikiBlock.StageCue(
                            text = cue,
                            isBgm = cue.startsWith("BGM", ignoreCase = true)
                        )
                    }
                }

                // Standalone <audio> element
                tag == "audio" -> {
                    MediaEmbedParser.extractAudioTrack(child, null)?.let { result += it }
                }

                child.hasClass("tt-zhh") || child.hasClass("tt-jah") -> {
                    PoemParser.parse(child, templateContext, isHeading = true)?.let { result += it }
                }

                child.hasClass("poem") -> {
                    val audioEl = child.selectFirst("audio[src], audio source[src]")
                    if (audioEl != null) {
                        MediaEmbedParser.extractAudioTrack(audioEl, child)?.let { result += it }
                    } else {
                        PoemParser.parse(child, templateContext)?.let { result += it }
                    }
                }

                tag in setOf("h2", "h3", "h4", "h5", "h6") -> {
                    val level = tag.substring(1).toIntOrNull() ?: 2
                    val headline = child.selectFirst(".mw-headline")
                    val text = (headline ?: child).text().trim()
                    val anchor = headline?.id()?.takeIf { it.isNotBlank() } ?: child.id().orEmpty()
                    if (text.isNotBlank()) {
                        result += WikiBlock.Heading(level = level, text = text, anchor = anchor)
                    }
                }

                tag == "p" -> {
                    val audioEl = child.selectFirst("audio[src], audio source[src]")
                    if (audioEl != null) {
                        MediaEmbedParser.extractAudioTrack(audioEl, child)?.let { result += it }
                    } else {
                        val imgs = parseAllContentImagesIn(child)
                        if (imgs.size == 1) {
                            result += WikiBlock.ImageFigure(imgs.first())
                        } else if (imgs.size > 1) {
                            result += WikiBlock.Gallery(imgs)
                        }
                        val spans = trimLeadingTrailingBlankLines(parseInlineNodes(child.childNodes()))
                        if (spans.isNotEmpty()) {
                            val centered = child.attr("style").contains("text-align: center", ignoreCase = true) ||
                                child.attr("style").contains("text-align:center", ignoreCase = true) ||
                                child.attr("align").equals("center", ignoreCase = true)
                            result += WikiBlock.Paragraph(spans, alignCenter = centered)
                        }
                    }
                }

                tag == "blockquote" -> {
                    QuoteTemplateParser.parseBlockquote(child, templateContext)?.let { result += it }
                }

                tag == "pre" -> {
                    val spans = if (child.children().isEmpty()) {
                        val rawText = child.wholeText().replace("\r\n", "\n").trim('\n')
                        if (rawText.isNotBlank()) listOf(WikiInlineSpan.Text(rawText)) else emptyList()
                    } else {
                        val preSpans = mutableListOf<WikiInlineSpan>()
                        for (node in child.childNodes()) {
                            when (node) {
                                is TextNode -> {
                                    val t = node.wholeText.replace("\r\n", "\n")
                                    if (t.isNotEmpty()) preSpans += WikiInlineSpan.Text(t)
                                }
                                is Element -> {
                                    preSpans += parseInlineNodes(listOf(node))
                                }
                            }
                        }
                        trimLeadingTrailingBlankLines(preSpans)
                    }
                    if (spans.isNotEmpty()) {
                        result += WikiBlock.Quote(spans)
                    }
                }

                // Lists (including ol.references for 注释!)
                tag == "ul" || tag == "ol" -> {
                    if (child.hasClass("gallery")) {
                        MediaEmbedParser.parseGallery(child, templateContext)?.let { result += it }
                    } else {
                        val items = parseListElement(child)
                        if (items.isNotEmpty()) {
                            result += WikiBlock.ListBlock(ordered = tag == "ol", items = items)
                        }
                    }
                }

                tag == "dl" -> {
                    child.select("> dt, > dd").forEach { item ->
                        val spans = trimLeadingTrailingBlankLines(parseInlineNodes(item.childNodes()))
                        if (spans.isNotEmpty()) {
                            result += if (item.tagName().equals("dt", true)) {
                                WikiBlock.Heading(level = 4, text = item.text().trim())
                            } else {
                                WikiBlock.Quote(spans)
                            }
                        }
                    }
                }

                tag == "table" -> {
                    when {
                        child.hasClass("tt-type-musicroom") -> {
                            parseMusicRoomTable(child)?.let { result += it }
                        }
                        child.hasClass("navbox") -> {
                            extractNavboxGroup(child)?.let { group ->
                                navboxesOut += group
                                result += WikiBlock.NavboxCard(group)
                            }
                        }
                        child.hasClass("mw-collapsible") -> {
                            val collapsedBlock = CollapsibleParser.parseTable(child, templateContext)
                            if (collapsedBlock != null) {
                                result += collapsedBlock
                            } else {
                                result += parseTableOrLayout(child, navboxesOut)
                            }
                        }
                        NoticeBannerParser.isNoticeTable(child) -> {
                            NoticeBannerParser.parse(child, templateContext)?.let { result += it }
                        }
                        else -> {
                            result += parseTableOrLayout(child, navboxesOut)
                        }
                    }
                }

                tag in setOf("big", "small", "center", "font", "span", "b", "strong", "i", "em", "u", "s", "del", "article", "main", "aside") -> {
                    if (child.selectFirst("> ul, > ol, > table, > div, > p, > dl, > blockquote, > h2, > h3, > h4, > h5, > figure") != null) {
                        result += parseContainer(child, navboxesOut)
                    } else {
                        val spans = trimLeadingTrailingBlankLines(parseInlineNodes(listOf(child)))
                        if (spans.isNotEmpty()) {
                            result += WikiBlock.Paragraph(spans, alignCenter = tag == "center")
                        }
                    }
                }

                tag == "div" || tag == "section" -> {
                    val isCenteredDiv = child.hasClass("center") ||
                        child.attr("style").contains("text-align: center", ignoreCase = true) ||
                        child.attr("style").contains("text-align:center", ignoreCase = true)
                    if (NoticeBannerParser.isNoticeContainer(child)) {
                        NoticeBannerParser.parse(child, templateContext)?.let { result += it }
                    } else if (QuoteTemplateParser.isQuoteDivContainer(child)) {
                        val quote = QuoteTemplateParser.parseDiv(child, templateContext)
                        if (quote != null) {
                            result += quote
                        } else {
                            result += parseContainer(child, navboxesOut)
                        }
                    } else if (TranslationTableParser.looksLikeRawTranslationContainer(child)) {
                        val parsed = TranslationTableParser.parseRawContainer(child, templateContext)
                        if (parsed.isNotEmpty()) {
                            result += parsed
                        } else {
                            result += parseContainer(child, navboxesOut)
                        }
                    } else {
                        val nested = parseContainer(child, navboxesOut)
                        if (nested.isNotEmpty()) {
                            result += if (isCenteredDiv) {
                                nested.map { if (it is WikiBlock.Paragraph) it.copy(alignCenter = true) else it }
                            } else {
                                nested
                            }
                        } else {
                            // Check standalone centered image inside div (skip tiny decorative SVGs & quote brackets)
                            val img = child.selectFirst("img")
                            if (img != null && child.text().isBlank() && !QuoteTemplateParser.isTinyDecorativeSvg(img)) {
                                extractBestImageUrl(img)?.let { url ->
                                    result += WikiBlock.ImageFigure(
                                        GalleryImage(url, deriveFullImageUrl(url), img.attr("alt"))
                                    )
                                }
                            } else {
                                val spans = trimLeadingTrailingBlankLines(parseInlineNodes(child.childNodes()))
                                if (spans.isNotEmpty()) {
                                    result += WikiBlock.Paragraph(spans, alignCenter = isCenteredDiv)
                                }
                            }
                        }
                    }
                }
            }
        }
        return result
    }

    private fun extractNavboxGroup(navEl: Element): NavboxGroup? =
        NavboxParser.parse(navEl, templateContext)

    private fun parseListElement(listEl: Element): List<ListItemNode> {
        return listEl.select("> li").mapNotNull { li ->
            val inlineNodes = mutableListOf<Node>()
            val nestedChildren = mutableListOf<ListItemNode>()
            var nestedOrdered = false

            // For reference items, prefer .reference-text
            val refTextEl = li.selectFirst(".reference-text")
            if (refTextEl != null) {
                val spans = trimLeadingTrailingBlankLines(parseInlineNodes(refTextEl.childNodes()))
                return@mapNotNull if (spans.isEmpty()) null else ListItemNode(spans = spans)
            }

            for (node in li.childNodes()) {
                if (node is Element && (node.tagName().equals("ul", true) || node.tagName().equals("ol", true))) {
                    nestedOrdered = node.tagName().equals("ol", true)
                    nestedChildren += parseListElement(node)
                } else {
                    inlineNodes += node
                }
            }
            val spans = trimLeadingTrailingBlankLines(parseInlineNodes(inlineNodes))
            if (spans.isEmpty() && nestedChildren.isEmpty()) {
                null
            } else {
                ListItemNode(
                    spans = spans,
                    children = nestedChildren,
                    childrenOrdered = nestedOrdered
                )
            }
        }
    }


    private fun parseAllImagesIn(el: Element): List<GalleryImage> {
        return el.select("img").mapNotNull { img ->
            val src = extractBestImageUrl(img) ?: return@mapNotNull null
            GalleryImage(
                thumbnailUrl = src,
                fullUrl = deriveFullImageUrl(src),
                caption = img.attr("alt").trim()
            )
        }
    }

    private fun parseAllContentImagesIn(el: Element): List<GalleryImage> {
        return el.select("img").mapNotNull { img ->
            val w = img.attr("width").toIntOrNull()
            val h = img.attr("height").toIntOrNull()
            // Only skip tiny square UI icons (<= 18x18), preserving slender standing character sprites (e.g. 20x40, 22x40)
            if (w != null && h != null && w <= 18 && h <= 18) return@mapNotNull null
            if (w != null && h == null && w in 1..18) return@mapNotNull null
            val src = extractBestImageUrl(img) ?: return@mapNotNull null
            GalleryImage(
                thumbnailUrl = src,
                fullUrl = deriveFullImageUrl(src),
                caption = img.attr("alt").trim()
            )
        }
    }

    private fun parseTableOrLayout(table: Element, navboxesOut: MutableList<NavboxGroup>): List<WikiBlock> {
        val trs = table.select("> thead > tr, > tbody > tr, > tfoot > tr, > tr")
        if (trs.isEmpty()) return emptyList()

        // 1. Dispatch through priority-ordered template family registry first
        //    (MusicRoom, PagePager, VolumeInfo, TranslationTable, MediaShowcase, Infobox).
        TemplateParserRegistry.dispatchTable(table, trs, templateContext)?.let { return listOf(it) }

        // 2. Detect borderless multi-column layout tables (e.g. 东方求闻口授 book spreads).
        if (trs.size == 1 && !table.hasClass("infobox")) {
            val cells = trs.first()!!.select("> td, > th")
            val isBorderlessLayout = (table.attr("border") == "0" || table.className().isBlank()) &&
                cells.size in 1..3 &&
                (table.selectFirst("p, table, ul, ol") != null || table.select("img").size >= 2)
            if (isBorderlessLayout) {
                val unwrapped = mutableListOf<WikiBlock>()
                for (td in cells) {
                    val imgs = parseAllContentImagesIn(td)
                    val hasRichBlocks = td.selectFirst("p, table, ul, ol, h2, h3, h4, div") != null
                    if (!hasRichBlocks && imgs.isNotEmpty()) {
                        if (imgs.size == 1) unwrapped += WikiBlock.ImageFigure(imgs.first())
                        else unwrapped += WikiBlock.Gallery(imgs)
                        val txtSpans = trimLeadingTrailingBlankLines(parseInlineNodes(td.childNodes()))
                        if (txtSpans.isNotEmpty()) unwrapped += WikiBlock.Paragraph(txtSpans)
                    } else {
                        val subBlocks = parseContainer(td, navboxesOut)
                        if (subBlocks.isNotEmpty()) {
                            unwrapped += subBlocks
                        } else {
                            if (imgs.size == 1) unwrapped += WikiBlock.ImageFigure(imgs.first())
                            else if (imgs.size > 1) unwrapped += WikiBlock.Gallery(imgs)
                            val txtSpans = trimLeadingTrailingBlankLines(parseInlineNodes(td.childNodes()))
                            if (txtSpans.isNotEmpty()) unwrapped += WikiBlock.Paragraph(txtSpans)
                        }
                    }
                }
                if (unwrapped.isNotEmpty()) return unwrapped
            }
        }

        // 3. Fall back cleanly to decoupled 2D rowspan/colspan-aware DataTable parser.
        return listOfNotNull(DataTableParser.parse(table, trs, templateContext))
    }

    private fun parseTable(table: Element): WikiBlock? {
        val trs = table.select("> thead > tr, > tbody > tr, > tfoot > tr, > tr")
        if (trs.isEmpty()) return null

        // 1. Dispatch through priority-ordered template family registry first
        TemplateParserRegistry.dispatchTable(table, trs, templateContext)?.let { return it }

        // 2. Fall back cleanly to decoupled 2D rowspan/colspan-aware DataTable parser
        return DataTableParser.parse(table, trs, templateContext)
    }

    /**
     * Parses live THBWiki Main Page (首页) HTML into native HomePortalData.
     */
    fun parseHomePortalSync(html: String): HomePortalData =
        HomePortalParser.parse(html, templateContext)

    private fun parseInlineNodes(
        nodes: List<Node>,
        bold: Boolean = false,
        italic: Boolean = false,
        underline: Boolean = false,
        strike: Boolean = false,
        code: Boolean = false,
        large: Boolean = false,
        small: Boolean = false,
        superscript: Boolean = false,
        subscript: Boolean = false,
        colorHex: String? = null
    ): List<WikiInlineSpan> {
        val out = mutableListOf<WikiInlineSpan>()
        fun makeText(t: String, cHex: String? = colorHex) = WikiInlineSpan.Text(
            text = t,
            bold = bold,
            italic = italic,
            underline = underline,
            strikethrough = strike,
            code = code,
            large = large,
            small = small,
            superscript = superscript,
            subscript = subscript,
            colorHex = cHex
        )
        for (node in nodes) {
            when (node) {
                is TextNode -> {
                    val txt = node.text()
                    if (txt.isNotEmpty()) {
                        if (txt.contains("<a ", ignoreCase = true) && txt.contains("href=", ignoreCase = true)) {
                            val rawAnchorRegex = Regex(
                                """<a\s+[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""",
                                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
                            )
                            var cursor = 0
                            val matches = rawAnchorRegex.findAll(txt).toList()
                            if (matches.isNotEmpty()) {
                                matches.forEach { m ->
                                    if (m.range.first > cursor) {
                                        val before = txt.substring(cursor, m.range.first)
                                        if (before.isNotEmpty()) out += makeText(before)
                                    }
                                    val url = m.groupValues[1].trim()
                                    val innerRaw = m.groupValues[2].replace(Regex("<[^>]+>"), "").trim()
                                    val cleanLabel = if (innerRaw.isBlank() || innerRaw.all { it in ",.;、，。" }) {
                                        val lower = url.lowercase()
                                        when {
                                            "nicovideo.jp" in lower -> {
                                                val smId = Regex("(sm\\d+|nm\\d+|so\\d+)", RegexOption.IGNORE_CASE)
                                                    .find(url)?.value
                                                if (smId != null) "NicoNico · $smId" else "NicoNico 试听"
                                            }
                                            "bilibili.com" in lower -> "哔哩哔哩"
                                            "youtube.com" in lower || "youtu.be" in lower -> "YouTube"
                                            "soundcloud.com" in lower -> "SoundCloud"
                                            else -> url.removePrefix("https://").removePrefix("http://")
                                                .substringBefore("/").ifBlank { "外部链接" }
                                        }
                                    } else innerRaw
                                    out += WikiInlineSpan.Link(
                                        text = cleanLabel,
                                        targetPage = url,
                                        isExternal = true
                                    )
                                    cursor = m.range.last + 1
                                }
                                if (cursor < txt.length) {
                                    val tail = txt.substring(cursor)
                                    if (tail.isNotEmpty()) out += makeText(tail)
                                }
                            } else {
                                out += makeText(txt)
                            }
                        } else {
                            out += makeText(txt)
                        }
                    }
                }

                is Element -> {
                    val tag = node.tagName().lowercase()
                    val inheritedColor = extractInlineColor(node) ?: colorHex
                    when {
                        tag == "br" -> out += WikiInlineSpan.Text("\n")
                        tag == "b" || tag == "strong" -> {
                            out += parseInlineNodes(node.childNodes(), bold = true, italic = italic, underline = underline, strike = strike, code = code, large = large, small = small, superscript = superscript, subscript = subscript, colorHex = inheritedColor)
                        }
                        tag == "i" || tag == "em" -> {
                            out += parseInlineNodes(node.childNodes(), bold = bold, italic = true, underline = underline, strike = strike, code = code, large = large, small = small, superscript = superscript, subscript = subscript, colorHex = inheritedColor)
                        }
                        tag == "u" || tag == "ins" -> {
                            out += parseInlineNodes(node.childNodes(), bold = bold, italic = italic, underline = true, strike = strike, code = code, large = large, small = small, superscript = superscript, subscript = subscript, colorHex = inheritedColor)
                        }
                        tag == "big" -> {
                            out += parseInlineNodes(node.childNodes(), bold = bold, italic = italic, underline = underline, strike = strike, code = code, large = true, small = false, superscript = superscript, subscript = subscript, colorHex = inheritedColor)
                        }
                        tag == "small" -> {
                            out += parseInlineNodes(node.childNodes(), bold = bold, italic = italic, underline = underline, strike = strike, code = code, large = false, small = true, superscript = superscript, subscript = subscript, colorHex = inheritedColor)
                        }
                        tag == "del" || tag == "s" -> {
                            out += parseInlineNodes(node.childNodes(), bold = bold, italic = italic, underline = underline, strike = true, code = code, large = large, small = small, superscript = superscript, subscript = subscript, colorHex = inheritedColor)
                        }
                        tag == "code" -> {
                            out += parseInlineNodes(node.childNodes(), bold = bold, italic = italic, underline = underline, strike = strike, code = true, large = large, small = small, superscript = superscript, subscript = subscript, colorHex = inheritedColor)
                        }
                        tag == "kbd" || node.hasClass("keyboard-key") -> {
                            val keyText = node.text().trim()
                            if (keyText.isNotEmpty()) {
                                out += WikiInlineSpan.KeyCap(keyText)
                            }
                        }
                        node.hasClass("smj-container") -> {
                            MathFormulaParser.parse(node)?.let { out += it }
                        }
                        node.hasClass("heimu") || node.hasClass("colormu") -> {
                            val txt = node.text().trim()
                            if (txt.isNotEmpty()) {
                                heimuCounter++
                                out += WikiInlineSpan.Heimu(
                                    id = "heimu_$heimuCounter",
                                    text = txt,
                                    hint = node.attr("title").ifBlank { "你知道的太多了" }
                                )
                            }
                        }
                        node.hasClass("Template-Fact") -> {
                            SourceCitationParser.parse(node, templateContext)?.let { out += it }
                        }
                        tag == "span" && node.className().contains("bg-color-") -> {
                            val scopedChildren = parseInlineNodes(
                                node.childNodes(),
                                bold = bold,
                                italic = italic,
                                underline = underline,
                                strike = strike,
                                code = code,
                                large = large,
                                small = small,
                                superscript = superscript,
                                subscript = subscript,
                                colorHex = inheritedColor
                            )
                            if (scopedChildren.isNotEmpty()) {
                                out += WikiInlineSpan.SourceScope(
                                    children = scopedChildren,
                                    sourceHint = node.attr("title").trim()
                                )
                            }
                        }
                        tag == "span" && node.hasAttr("title") &&
                            node.attr("style").contains("border-bottom", ignoreCase = true) -> {
                            val txt = node.text().trim()
                            val hint = node.attr("title").trim()
                            if (txt.isNotEmpty() && hint.isNotEmpty()) {
                                out += WikiInlineSpan.Tooltip(text = txt, hint = hint)
                            } else if (txt.isNotEmpty()) {
                                out += makeText(txt, inheritedColor)
                            }
                        }
                        tag == "sup" && node.hasClass("reference") -> {
                            val a = node.selectFirst("a[href]")
                            val href = a?.attr("href").orEmpty().removePrefix("#")
                            val label = node.text().trim().removePrefix("[").removeSuffix("]")
                            if (href.isNotBlank() && label.isNotBlank()) {
                                out += WikiInlineSpan.FootnoteRef(label = label, footnoteId = href)
                            }
                        }
                        tag == "sup" -> {
                            out += parseInlineNodes(node.childNodes(), bold = bold, italic = italic, underline = underline, strike = strike, code = code, large = large, small = small, superscript = true, subscript = false, colorHex = inheritedColor)
                        }
                        tag == "sub" -> {
                            out += parseInlineNodes(node.childNodes(), bold = bold, italic = italic, underline = underline, strike = strike, code = code, large = large, small = small, superscript = false, subscript = true, colorHex = inheritedColor)
                        }
                        tag == "ruby" -> {
                            val rt = node.select("rt").text().trim()
                            val clone = node.clone()
                            clone.select("rt, rp").remove()
                            val base = clone.text().trim()
                            if (base.isNotEmpty()) {
                                out += WikiInlineSpan.Ruby(base = base, annotation = rt)
                            }
                        }
                        tag == "a" -> {
                            val txt = node.text()
                            if (txt.isNotBlank()) {
                                val target = extractWikiTarget(node)
                                val href = node.attr("href")
                                if (target != null) {
                                    out += WikiInlineSpan.Link(
                                        text = txt,
                                        targetPage = target,
                                        isExternal = false,
                                        isRedLink = node.hasClass("new"),
                                        bold = bold
                                    )
                                } else if (href.startsWith("http://") || href.startsWith("https://")) {
                                    out += WikiInlineSpan.Link(
                                        text = txt,
                                        targetPage = "",
                                        isExternal = true,
                                        externalUrl = href,
                                        bold = bold
                                    )
                                } else {
                                    out += makeText(txt, inheritedColor)
                                }
                            }
                        }
                        tag == "p" -> {
                            if (out.isNotEmpty()) out += WikiInlineSpan.Text("\n")
                            out += parseInlineNodes(node.childNodes(), bold = bold, italic = italic, underline = underline, strike = strike, code = code, large = large, small = small, superscript = superscript, subscript = subscript, colorHex = inheritedColor)
                        }
                        else -> {
                            out += parseInlineNodes(node.childNodes(), bold = bold, italic = italic, underline = underline, strike = strike, code = code, large = large, small = small, superscript = superscript, subscript = subscript, colorHex = inheritedColor)
                        }
                    }
                }
            }
        }
        return trimSpans(out)
    }

    private fun extractInlineColor(el: Element): String? = CssColorParser.extractColorHex(el)

    private fun trimSpans(spans: List<WikiInlineSpan>): List<WikiInlineSpan> {
        if (spans.isEmpty()) return emptyList()
        val hasContent = spans.any {
            when (it) {
                is WikiInlineSpan.Text -> it.text.isNotBlank()
                else -> true
            }
        }
        return if (hasContent) spans else emptyList()
    }

    private fun trimLeadingTrailingBlankLines(spans: List<WikiInlineSpan>): List<WikiInlineSpan> {
        if (spans.isEmpty()) return emptyList()
        val list = spans.toMutableList()
        while (list.isNotEmpty()) {
            val first = list.first()
            if (first is WikiInlineSpan.Text && first.text.isBlank()) {
                list.removeAt(0)
            } else {
                break
            }
        }
        while (list.isNotEmpty()) {
            val last = list.last()
            if (last is WikiInlineSpan.Text && last.text.isBlank()) {
                list.removeAt(list.lastIndex)
            } else {
                break
            }
        }
        return list
    }

    private fun extractWikiTarget(a: Element): String? {
        val href = a.attr("href").trim()
        if (href.isBlank()) return null
        if (href.startsWith("#")) {
            val rawFrag = href.removePrefix("#").trim()
            if (rawFrag.isBlank() || rawFrag.startsWith("cite_note") || rawFrag.startsWith("cite_ref")) {
                return null
            }
            val decodedFrag = cc.thbwiki.reader.data.model.WikiTargetRef.decodeFragment(rawFrag)
            return if (decodedFrag.isNotBlank()) "#$decodedFrag" else null
        }
        if (href.startsWith("http://") || href.startsWith("https://")) {
            if (!href.contains("thwiki.cc/")) return null
        }
        val rawFragment = href.substringAfter("#", "").trim()
        val decodedFragment = rawFragment
            .takeIf { it.isNotBlank() }
            ?.let { cc.thbwiki.reader.data.model.WikiTargetRef.decodeFragment(it) }
            ?.takeIf { it.isNotBlank() }

        if (href.contains("title=")) {
            val raw = href.substringAfter("title=").substringBefore("&").substringBefore("#")
            val page = decodeTitle(raw)
            return if (decodedFragment != null) "$page#$decodedFragment" else page
        }
        val path = href
            .removePrefix("https://thwiki.cc")
            .removePrefix("http://thwiki.cc")
        if (path.startsWith("/") && !path.startsWith("//") && !path.startsWith("/api.php")) {
            val raw = path.removePrefix("/").substringBefore("#").substringBefore("?")
            if (raw.isNotBlank() && !raw.startsWith("特殊:") && !raw.startsWith("Special:") && !raw.startsWith("文件:") && !raw.startsWith("File:")) {
                val page = decodeTitle(raw)
                return if (decodedFragment != null) "$page#$decodedFragment" else page
            }
        }
        return null
    }

    private fun decodeTitle(raw: String): String {
        return runCatching {
            URLDecoder.decode(raw, "UTF-8").replace("_", " ").trim()
        }.getOrElse { raw.replace("_", " ").trim() }
    }

    private fun extractBestImageUrl(img: Element): String? {
        val srcset = img.attr("srcset")
        if (srcset.isNotBlank()) {
            val candidates = srcset.split(",").mapNotNull { part ->
                val url = part.trim().substringBefore(" ").trim()
                normalizeUrl(url)
            }
            if (candidates.isNotEmpty()) return candidates.last()
        }
        return normalizeUrl(img.attr("src").ifBlank { img.attr("data-src") })
    }

    private fun normalizeUrl(url: String): String? {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return null
        return when {
            trimmed.startsWith("https://") || trimmed.startsWith("http://") -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> "https://thwiki.cc$trimmed"
            else -> null
        }
    }

    private fun deriveFullImageUrl(thumbUrl: String): String {
        if (thumbUrl.contains("/thumb/")) {
            val afterThumb = thumbUrl.substringAfter("/thumb/")
            val lastSlash = afterThumb.lastIndexOf('/')
            if (lastSlash > 0) {
                val base = thumbUrl.substringBefore("/thumb/")
                return "$base/${afterThumb.substring(0, lastSlash)}"
            }
        }
        return thumbUrl
    }
}
