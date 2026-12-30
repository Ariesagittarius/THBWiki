package cc.thbwiki.reader.data.parser

import cc.thbwiki.reader.data.model.DefinitionListItem
import cc.thbwiki.reader.data.model.FootnoteBacklink
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.HomePortalData
import cc.thbwiki.reader.data.model.ListItemNode
import cc.thbwiki.reader.data.model.NavboxGroup
import cc.thbwiki.reader.data.model.ParsedHtmlResult
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.parser.templates.BlockDispatchContext
import cc.thbwiki.reader.data.parser.templates.BlockDispatchOutcome
import cc.thbwiki.reader.data.parser.templates.BlockTemplateRegistry
import cc.thbwiki.reader.data.parser.templates.PageDirectoryPluginRegistry
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import cc.thbwiki.reader.data.parser.templates.TemplateParserRegistry
import cc.thbwiki.reader.data.parser.templates.bilingual.BilingualDslParser
import cc.thbwiki.reader.data.parser.templates.collapsible.CollapsibleParser
import cc.thbwiki.reader.data.parser.templates.datatable.DataTableParser
import cc.thbwiki.reader.data.parser.templates.media.MediaEmbedParser
import cc.thbwiki.reader.data.parser.templates.musicroom.MusicRoomDslParser
import cc.thbwiki.reader.data.parser.templates.notice.NoticeBannerParser
import cc.thbwiki.reader.data.parser.templates.portal.HomePortalParser
import cc.thbwiki.reader.data.parser.templates.quote.QuoteTemplateParser
import cc.thbwiki.reader.data.parser.templates.style.CssInlineStyleParser
import cc.thbwiki.reader.data.parser.templates.trackinfo.LyricsTrackInfoTableHandler
import cc.thbwiki.reader.data.settings.ThbContentRatingHtmlPreprocessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node

/**
 * Main entry point and block-level DOM dispatcher for MediaWiki HTML -> native [WikiBlock] AST.
 * Delegates section/anchor splitting to [WikiHtmlSectionSplitter] and inline/media extraction
 * to [WikiHtmlInlineAndMediaParser] along a strict acyclic dependency graph.
 */
object WikiHtmlParser {

    private val templateContext: TemplateParseContext = object : TemplateParseContext {
        override fun parseInlineNodes(nodes: List<Node>): List<WikiInlineSpan> =
            WikiHtmlInlineAndMediaParser.parseInlineNodes(nodes, this)

        override fun trimLeadingTrailingBlankLines(spans: List<WikiInlineSpan>): List<WikiInlineSpan> =
            WikiHtmlInlineAndMediaParser.trimLeadingTrailingBlankLines(spans)

        override fun extractBestImageUrl(img: Element): String? =
            WikiHtmlInlineAndMediaParser.extractBestImageUrl(img)

        override fun deriveFullImageUrl(url: String): String =
            WikiHtmlInlineAndMediaParser.deriveFullImageUrl(url)

        override fun extractWikiTarget(anchor: Element): String? =
            WikiHtmlInlineAndMediaParser.extractWikiTarget(anchor)

        override fun normalizeUrl(raw: String): String =
            WikiHtmlInlineAndMediaParser.normalizeUrl(raw).orEmpty()

        override fun extractLinePreservingText(el: Element): String =
            WikiHtmlInlineAndMediaParser.extractLinePreservingText(el)

        override fun cleanMusicRoomComment(raw: String): String =
            WikiHtmlInlineAndMediaParser.cleanMusicRoomComment(raw)

        override fun parseAllContentImagesIn(el: Element): List<GalleryImage> =
            WikiHtmlInlineAndMediaParser.parseAllContentImagesIn(el)

        override fun parseListElement(listEl: Element): List<ListItemNode> =
            this@WikiHtmlParser.parseListElement(listEl)

        override fun parseContainerBlocks(container: Element): List<WikiBlock> =
            this@WikiHtmlParser.parseContainer(container, mutableListOf())
    }

    suspend fun parse(
        html: String,
        apiSections: List<WikiSection> = emptyList(),
        chartsById: Map<String, WikiBlock.StatChart> = emptyMap(),
        queryParams: Map<String, String> = emptyMap()
    ): ParsedHtmlResult = withContext(Dispatchers.Default) {
        parseSync(html, apiSections, chartsById, queryParams)
    }

    suspend fun parseHomePortal(html: String): HomePortalData = withContext(Dispatchers.Default) {
        parseHomePortalSync(html)
    }

    fun parseSync(
        html: String,
        apiSections: List<WikiSection> = emptyList(),
        chartsById: Map<String, WikiBlock.StatChart> = emptyMap(),
        queryParams: Map<String, String> = emptyMap()
    ): ParsedHtmlResult {
        if (html.isBlank()) {
            return ParsedHtmlResult(emptyList(), emptyList(), emptyMap())
        }
        val doc = Jsoup.parseBodyFragment(ThbContentRatingHtmlPreprocessor.preprocess(html))
        val directParserOutput = doc.body().children().firstOrNull { it.hasClass("mw-parser-output") }
        val root = when {
            directParserOutput != null -> directParserOutput
            doc.body().children().any { it.hasClass("flow-component") || it.hasClass("flow-board") } -> doc.body()
            else -> doc.selectFirst(".mw-parser-output") ?: doc.body()
        }
        // Extract `.toclimit-N` BEFORE removing `.toc` containers so deep TOC filtering works accurately
        val tocMaxLevel = WikiHtmlSectionSplitter.extractTocMaxLevel(doc)

        // 1. Document-level footnote extraction & canonical ID normalization (full-page Cite support)
        val footnotes = FootnotePostProcessor.extractAndNormalize(root) { nodes ->
            WikiHtmlInlineAndMediaParser.trimLeadingTrailingBlankLines(
                WikiHtmlInlineAndMediaParser.parseInlineNodes(nodes, templateContext)
            )
        }

        // 2. Remove pure noise nodes (keep .navbox so we convert it into inline NavboxCard,
        // keep ol.references inside 注释/参考资料, and keep THBWiki source-scope spans .bg-color-* & .Template-Fact)
        root.select("#toc, .toc, .disambig-description, script, style, .mw-editsection, .magnify, .mw-empty-elt").remove()
        // Remove hidden SEO / metadata elements (style="display:none") while keeping collapsible/tab panels
        root.select("[style]").forEach { el ->
            val st = el.attr("style").replace(" ", "").lowercase()
            if (st.contains("display:none")) {
                val keepHidden = el.hasClass("mw-collapsible-content") ||
                    el.hasClass("mw-collapsible") ||
                    el.hasClass("mw-collapsed") ||
                    el.id().startsWith("mw-customcollapsible-") ||
                    el.hasClass("tabbertab") ||
                    el.hasClass("tabber-panel") ||
                    el.hasClass("bili-video-placeholder")
                if (!keepHidden) el.remove()
            }
        }
        root.select(".noprint").forEach { el ->
            val cls = el.className()
            val keepNoprint = el.hasClass("Template-Fact") ||
                el.hasClass("external-box") ||
                (el.hasClass("plainlinks") && el.selectFirst("a.external, a[href^=http], a[href^=//]") != null) ||
                TemplateContract.hasAnyClass(
                    el,
                    TemplateContract.CLASS_FACT,
                    TemplateContract.CLASS_FACT_SCOPE,
                    TemplateContract.CLASS_NOFACT,
                    TemplateContract.CLASS_NOFACT_SCOPE,
                    TemplateContract.CLASS_FANWORK_REF,
                    TemplateContract.CLASS_FANWORK_REF_SCOPE,
                    TemplateContract.CLASS_EXTERNAL_BOX
                ) ||
                cls.contains("bg-color-") ||
                el.selectFirst(
                    ".Template-Fact, .external-box, .${TemplateContract.CLASS_FACT}, .${TemplateContract.CLASS_NOFACT}, " +
                        ".${TemplateContract.CLASS_FANWORK_REF}, .${TemplateContract.CLASS_FACT_SCOPE}, " +
                        ".${TemplateContract.CLASS_NOFACT_SCOPE}, .${TemplateContract.CLASS_FANWORK_REF_SCOPE}, " +
                        ".${TemplateContract.CLASS_EXTERNAL_BOX}, [class*=\"bg-color-\"]"
                ) != null
            if (!keepNoprint) el.remove()
        }

        // 2.5 Decoupled page-level directory plugins (Family B: Neta/CP, Family C: Music Template Catalog)
        val pagePlugins = PageDirectoryPluginRegistry.transform(root, templateContext, queryParams)

        val navboxes = mutableListOf<NavboxGroup>()
        val consumedChartIds = HashSet<String>()
        val rawBlockAnchors = HashMap<Int, MutableList<String>>()
        val allBlocks = mutableListOf<WikiBlock>()

        // 3. Partition full-page top-level children into heading-bounded segments so section-scoped
        //    raw DSL blocks (MusicRoomDsl / BilingualDsl) never hijack normal prose in other sections.
        val topChildren = root.children().toList()
        val segments = WikiHtmlSectionSplitter.partitionRootIntoSegments(topChildren)
        val pendingAnchors = mutableListOf<String>()
        if (segments.size <= 1) {
            when {
                MusicRoomDslParser.matches(root) -> {
                    allBlocks += MusicRoomDslParser.parse(root, navboxes, templateContext)
                }
                BilingualDslParser.matches(root) -> {
                    allBlocks += BilingualDslParser.parse(root, navboxes, templateContext)
                }
                else -> {
                    parseElementsInto(
                        elements = topChildren,
                        navboxesOut = navboxes,
                        chartsById = chartsById,
                        consumedChartIds = consumedChartIds,
                        result = allBlocks,
                        blockAnchorsOut = rawBlockAnchors,
                        pendingAnchors = pendingAnchors,
                        pagePlugins = pagePlugins
                    )
                }
            }
        } else {
            for (segElements in segments) {
                val segStartIdx = allBlocks.size
                val dslHandled = tryParseDslSegment(segElements, navboxes, allBlocks)
                if (dslHandled) {
                    if (allBlocks.size > segStartIdx && pendingAnchors.isNotEmpty()) {
                        rawBlockAnchors.getOrPut(segStartIdx) { mutableListOf() }.addAll(pendingAnchors)
                        pendingAnchors.clear()
                    }
                    // Also collect non-heading anchors on DSL segment elements
                    if (allBlocks.size > segStartIdx) {
                        segElements.forEach { el ->
                            val anchors = WikiHtmlSectionSplitter.collectElementAnchors(el)
                            if (anchors.isNotEmpty()) {
                                rawBlockAnchors.getOrPut(segStartIdx) { mutableListOf() }.addAll(anchors)
                            }
                        }
                    }
                } else {
                    parseElementsInto(
                        elements = segElements,
                        navboxesOut = navboxes,
                        chartsById = chartsById,
                        consumedChartIds = consumedChartIds,
                        result = allBlocks,
                        blockAnchorsOut = rawBlockAnchors,
                        pendingAnchors = pendingAnchors,
                        pagePlugins = pagePlugins
                    )
                }
            }
        }
        // Preserve any trailing `.anchor[id]` / `.hide-header` anchors at the very end of the page
        if (pendingAnchors.isNotEmpty() && allBlocks.isNotEmpty()) {
            rawBlockAnchors.getOrPut(allBlocks.lastIndex) { mutableListOf() }.addAll(pendingAnchors)
            pendingAnchors.clear()
        }

        // 4. Append any remaining jqPlot charts whose placeholder IDs did not match an explicit DOM container
        if (chartsById.isNotEmpty()) {
            chartsById.forEach { (id, chart) ->
                if (id !in consumedChartIds) {
                    allBlocks += chart
                }
            }
        }

        // Standalone template pages containing only Navbox(es) should open expanded by default
        // rather than collapsing to a single bar (e.g. 模板:资料概念导航 / 模板:官方角色导航).
        val hasNavboxCard = allBlocks.any { it is WikiBlock.NavboxCard }
        val isStandaloneNavboxPage = hasNavboxCard && allBlocks.all { block ->
            block is WikiBlock.NavboxCard ||
                block is WikiBlock.Divider ||
                block is WikiBlock.DisambigHatnote
        }
        if (isStandaloneNavboxPage) {
            for (i in allBlocks.indices) {
                val blk = allBlocks[i]
                if (blk is WikiBlock.NavboxCard && !blk.group.initialExpanded) {
                    allBlocks[i] = blk.copy(group = blk.group.copy(initialExpanded = true))
                }
            }
            for (i in navboxes.indices) {
                if (!navboxes[i].initialExpanded) {
                    navboxes[i] = navboxes[i].copy(initialExpanded = true)
                }
            }
        }

        val uniqueNavboxes = navboxes.distinctBy { it.title }

        // 5. Split full-page AST into lead blocks (section 0) + top-level sections + TOC + anchor map
        val split = WikiHtmlSectionSplitter.splitBlocksIntoSections(
            allBlocks = allBlocks,
            rawBlockAnchors = rawBlockAnchors,
            apiSections = if (pagePlugins.isNotEmpty()) emptyList() else apiSections,
            tocMaxLevel = tocMaxLevel
        )

        return ParsedHtmlResult(
            blocks = allBlocks,
            navboxes = uniqueNavboxes,
            footnotes = footnotes,
            leadBlocks = split.leadBlocks,
            sections = split.sections,
            tocSections = split.tocSections,
            anchorTargets = split.anchorTargets,
            tocMaxLevel = tocMaxLevel
        )
    }

    /**
     * Parses live THBWiki Main Page (首页) HTML into native HomePortalData.
     */
    fun parseHomePortalSync(html: String): HomePortalData =
        HomePortalParser.parse(html, templateContext)

    fun parseHomePortalSync(html: String, todayYmd: Int): HomePortalData =
        HomePortalParser.parse(html, templateContext, todayYmd)

    private fun tryParseDslSegment(
        segElements: List<Element>,
        navboxesOut: MutableList<NavboxGroup>,
        result: MutableList<WikiBlock>
    ): Boolean {
        // Fast pre-filter before allocating a synthetic wrapper Element
        var maybeMusicRoom = false
        var maybeBilingual = false
        for (el in segElements) {
            if (el.tagName().equals("p", ignoreCase = true)) {
                val txt = el.wholeText()
                if (!maybeMusicRoom && (txt.contains("titleJA") || txt.contains("titleZH"))) {
                    maybeMusicRoom = true
                }
                if (!maybeBilingual && (
                        txt.contains("jah") || txt.contains("zhh") ||
                            txt.contains("char=") || txt.contains("\nja") || txt.contains("\nzh") ||
                            txt.trim().let { it == "ja" || it == "zh" }
                        )
                ) {
                    maybeBilingual = true
                }
            }
        }
        if (!maybeMusicRoom && !maybeBilingual) return false

        val wrapper = Element("div")
        segElements.forEach { wrapper.appendChild(it) }
        return when {
            maybeMusicRoom && MusicRoomDslParser.matches(wrapper) -> {
                result += MusicRoomDslParser.parse(wrapper, navboxesOut, templateContext)
                true
            }
            maybeBilingual && BilingualDslParser.matches(wrapper) -> {
                result += BilingualDslParser.parse(wrapper, navboxesOut, templateContext)
                true
            }
            else -> false
        }
    }

    private fun parseMusicRoomTable(table: Element): WikiBlock.MusicRoomSection? {
        val trs = table.select("> tbody > tr, > tr")
        return TemplateParserRegistry.dispatchTable(table, trs, templateContext) as? WikiBlock.MusicRoomSection
    }

    private fun parseContainer(container: Element, navboxesOut: MutableList<NavboxGroup>): List<WikiBlock> {
        val result = mutableListOf<WikiBlock>()
        parseElementsInto(
            elements = container.children(),
            navboxesOut = navboxesOut,
            chartsById = emptyMap(),
            consumedChartIds = mutableSetOf(),
            result = result,
            blockAnchorsOut = null,
            pendingAnchors = mutableListOf()
        )
        return result
    }

    private fun parseElementsInto(
        elements: List<Element>,
        navboxesOut: MutableList<NavboxGroup>,
        chartsById: Map<String, WikiBlock.StatChart>,
        consumedChartIds: MutableSet<String>,
        result: MutableList<WikiBlock>,
        blockAnchorsOut: MutableMap<Int, MutableList<String>>?,
        pendingAnchors: MutableList<String>,
        pagePlugins: Map<String, WikiBlock> = emptyMap()
    ) {
        val dispatchCtx = BlockDispatchContext(
            templateContext = templateContext,
            chartsById = chartsById,
            consumedChartIds = consumedChartIds,
            navboxesOut = navboxesOut,
            resultBlocks = result,
            pagePlugins = pagePlugins
        )

        for (child in elements) {
            val tag = child.tagName().lowercase()
            val startIdx = result.size
            var anchorsDelegated = false

            // 1. Unified container/element template registry (Pass 1 contracts + Pass 2 handlers)
            when (val outcome = BlockTemplateRegistry.dispatch(child, dispatchCtx)) {
                BlockDispatchOutcome.Ignore -> {
                    anchorsDelegated = true
                }
                BlockDispatchOutcome.CollectAnchorsOnly -> {
                    if (blockAnchorsOut != null) {
                        val anchors = WikiHtmlSectionSplitter.collectElementAnchors(child).toMutableList()
                        child.select("h1, h2, h3, h4, h5, h6, .mw-headline").forEach { h ->
                            WikiHtmlSectionSplitter.normalizeValidDomAnchor(h.text())?.let { anchors += it }
                        }
                        pendingAnchors += anchors.distinct()
                    }
                    anchorsDelegated = true
                }
                BlockDispatchOutcome.HandledInPlace -> Unit
                is BlockDispatchOutcome.Handled -> {
                    result += outcome.blocks
                }
                BlockDispatchOutcome.UnwrapChildren -> {
                    if (blockAnchorsOut != null) {
                        WikiHtmlSectionSplitter.normalizeValidDomAnchor(child.id())?.let { pendingAnchors += it }
                    }
                    anchorsDelegated = true
                    parseElementsInto(
                        elements = child.children(),
                        navboxesOut = navboxesOut,
                        chartsById = chartsById,
                        consumedChartIds = consumedChartIds,
                        result = result,
                        blockAnchorsOut = blockAnchorsOut,
                        pendingAnchors = pendingAnchors,
                        pagePlugins = pagePlugins
                    )
                }
                BlockDispatchOutcome.Pass -> when {
                    // Ornamental horizontal rule (<hr />)
                    tag == "hr" -> {
                        result += WikiBlock.Divider
                    }

                    // MediaWiki 1.43+ heading wrapper (<div class="mw-heading mw-headingN"><hN id="...">)
                    tag == "div" && child.hasClass("mw-heading") -> {
                        val headingEl = child.selectFirst("> h1, > h2, > h3, > h4, > h5, > h6")
                        if (headingEl != null) {
                            val level = headingEl.tagName().substring(1).toIntOrNull() ?: 2
                            val headline = headingEl.selectFirst(".mw-headline")
                            val titleNode = headline ?: headingEl
                            val text = titleNode.text().trim()
                            val anchor = headline?.id()?.takeIf { it.isNotBlank() }
                                ?: headingEl.id().takeIf { it.isNotBlank() }
                                ?: headingEl.selectFirst("span[id]")?.id().orEmpty()
                            if (text.isNotBlank()) {
                                result += WikiBlock.Heading(
                                    level = level,
                                    text = text,
                                    anchor = anchor,
                                    isHtmlHeading = true,
                                    titleSpans = WikiHtmlInlineAndMediaParser.parseHeadingTitleSpans(titleNode, templateContext)
                                )
                            }
                        }
                    }

                    tag in setOf("h1", "h2", "h3", "h4", "h5", "h6") -> {
                        val level = tag.substring(1).toIntOrNull() ?: 2
                        val headline = child.selectFirst(".mw-headline")
                        val titleNode = headline ?: child
                        val text = titleNode.text().trim()
                        val anchor = headline?.id()?.takeIf { it.isNotBlank() }
                            ?: child.id().takeIf { it.isNotBlank() }
                            ?: child.selectFirst("span[id]")?.id().orEmpty()
                        if (text.isNotBlank()) {
                            result += WikiBlock.Heading(
                                level = level,
                                text = text,
                                anchor = anchor,
                                isHtmlHeading = true,
                                titleSpans = WikiHtmlInlineAndMediaParser.parseHeadingTitleSpans(titleNode, templateContext)
                            )
                        }
                    }

                    tag == "p" -> {
                        val audioEl = child.selectFirst("audio[src], audio source[src]")
                        if (audioEl != null) {
                            MediaEmbedParser.extractAudioTrack(audioEl, child)?.let { result += it }
                        } else {
                            val pCss = CssInlineStyleParser.parse(child)
                            val centered = pCss.textAlign == "center"
                            val alignEnd = pCss.textAlign == "end"
                            val hasText = child.text().isNotBlank()
                            val rawImgs = child.select("img").filter { !QuoteTemplateParser.isDecorativeQuoteImage(it) }
                            val blockImgs = rawImgs
                                .filter { !WikiHtmlInlineAndMediaParser.shouldRenderInlineImage(it, mixedWithText = hasText) }
                                .mapNotNull { WikiHtmlInlineAndMediaParser.buildGalleryImage(it) }

                            if (blockImgs.size == 1) {
                                result += WikiBlock.ImageFigure(blockImgs.first())
                            } else if (blockImgs.size > 1) {
                                result += WikiBlock.Gallery(blockImgs)
                            }

                            val spans = WikiHtmlInlineAndMediaParser.trimLeadingTrailingBlankLines(
                                WikiHtmlInlineAndMediaParser.parseInlineNodes(
                                    nodes = child.childNodes(),
                                    templateContext = templateContext,
                                    mixedWithText = hasText,
                                    initialCss = pCss
                                )
                            )
                            if (spans.isNotEmpty()) {
                                result += WikiBlock.Paragraph(
                                    spans = spans,
                                    alignCenter = centered,
                                    alignEnd = alignEnd
                                )
                            }
                        }
                    }

                    tag == "blockquote" -> {
                        QuoteTemplateParser.parseBlockquote(child, templateContext)?.let { result += it }
                    }

                    // Preformatted block: preserve icon-only strips (e.g. THD2 recommended items),
                    // rich inline HTML (bold/links) as a wrapped callout box, and genuine code/plain-pre in CodeBlockCard.
                    tag == "pre" -> {
                        val isExplicitCode = child.selectFirst("code") != null ||
                            child.hasClass("mw-code") ||
                            child.classNames().any { it.startsWith("lang-") || it.startsWith("language-") }
                        val preImgs = if (!isExplicitCode) child.select("img") else emptyList()
                        val textOutsideImgs = child.text().replace('\u3000', ' ').trim()
                        if (preImgs.isNotEmpty() && textOutsideImgs.isEmpty()) {
                            val items = preImgs.mapNotNull { img ->
                                val src = WikiHtmlInlineAndMediaParser.extractBestImageUrl(img) ?: return@mapNotNull null
                                val fullUrl = WikiHtmlInlineAndMediaParser.deriveFullImageUrl(src)
                                val parentA = img.parents().firstOrNull { it.tagName().equals("a", ignoreCase = true) }
                                val title = parentA?.attr("title")?.trim().orEmpty()
                                    .ifBlank { img.attr("alt").trim() }
                                    .substringBeforeLast('.')
                                val target = parentA?.let { WikiHtmlInlineAndMediaParser.extractWikiTarget(it) }
                                    ?.takeUnless { it.startsWith("文件:") || it.startsWith("File:", ignoreCase = true) }
                                cc.thbwiki.reader.data.model.ItemIconEntry(
                                    name = title,
                                    iconUrl = src,
                                    fullImageUrl = fullUrl,
                                    targetPage = target
                                )
                            }
                            if (items.isNotEmpty()) {
                                result += WikiBlock.ItemIconStrip(items = items)
                            }
                        } else {
                            val hasRichInlineMarkup = !isExplicitCode &&
                                child.selectFirst("a, b, strong, i, em, u, s, del, span") != null
                            if (hasRichInlineMarkup) {
                                val spans = WikiHtmlInlineAndMediaParser.trimLeadingTrailingBlankLines(
                                    WikiHtmlInlineAndMediaParser.parseInlineNodes(
                                        nodes = child.childNodes(),
                                        templateContext = templateContext,
                                        mixedWithText = true
                                    )
                                )
                                if (spans.isNotEmpty()) {
                                    result += WikiBlock.Quote(spans = spans, style = WikiBlock.QuoteStyle.CLASSIC)
                                }
                            } else {
                                val rawText = child.wholeText().replace("\r\n", "\n").trim('\n')
                                if (rawText.isNotBlank()) {
                                    result += WikiBlock.CodeBlock(language = "", code = rawText)
                                }
                            }
                        }
                    }

                    // Lists (including ol.references for 注释!)
                    tag == "ul" || tag == "ol" -> {
                        val isReferences = tag == "ol" && child.hasClass("references")
                        val items = parseListElement(child, isReferences = isReferences)
                        if (items.isNotEmpty()) {
                            result += WikiBlock.ListBlock(
                                ordered = tag == "ol",
                                items = items,
                                isReferences = isReferences
                            )
                        }
                    }

                    // Definition / indented list (<dl><dt><dd>) decoupled from Quote
                    tag == "dl" -> {
                        parseDefinitionList(child, navboxesOut)?.let { result += it }
                    }

                    tag == "table" -> {
                        when {
                            child.hasClass("tt-type-musicroom") -> {
                                parseMusicRoomTable(child)?.let { result += it }
                            }
                            child.hasClass("mw-collapsible") || child.hasClass(TemplateContract.CLASS_HIDE) -> {
                                val tableRows = child.select("> thead > tr, > tbody > tr, > tfoot > tr, > tr")
                                val trackInfoBlock = if (LyricsTrackInfoTableHandler.matches(child, tableRows)) {
                                    LyricsTrackInfoTableHandler.parse(child, tableRows, templateContext)
                                } else {
                                    null
                                }
                                if (trackInfoBlock != null) {
                                    result += trackInfoBlock
                                } else {
                                    val collapsedBlock = CollapsibleParser.parseTable(child, templateContext)
                                    if (collapsedBlock != null) {
                                        result += collapsedBlock
                                    } else {
                                        result += parseTableOrLayout(child, navboxesOut)
                                    }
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

                    // MediaWiki 1.43+ unframed standalone file span (<span typeof="mw:File...">)
                    tag == "span" && child.attr("typeof").startsWith("mw:File", ignoreCase = true) && child.text().isBlank() -> {
                        val img = child.selectFirst("img")
                        if (img != null && !QuoteTemplateParser.isTinyDecorativeSvg(img)) {
                            if (WikiHtmlInlineAndMediaParser.isInlineSizedImage(img)) {
                                val linkTarget = child.selectFirst("a[href]")?.let { WikiHtmlInlineAndMediaParser.extractWikiTarget(it) }
                                WikiHtmlInlineAndMediaParser.buildInlineImageSpan(img, linkTarget = linkTarget)?.let { span ->
                                    result += WikiBlock.Paragraph(listOf(span))
                                }
                            } else {
                                WikiHtmlInlineAndMediaParser.buildGalleryImage(img)?.let { gImg ->
                                    result += WikiBlock.ImageFigure(gImg)
                                }
                            }
                        }
                    }

                    tag in WikiHtmlSectionSplitter.transparentFormattingTags -> {
                        if (WikiHtmlSectionSplitter.containsBlockDescendant(child)) {
                            if (blockAnchorsOut != null) {
                                WikiHtmlSectionSplitter.normalizeValidDomAnchor(child.id())?.let { pendingAnchors += it }
                            }
                            anchorsDelegated = true
                            val inlineBuffer = mutableListOf<Node>()
                            fun flushInlineBuffer() {
                                if (inlineBuffer.isEmpty()) return
                                val spans = WikiHtmlInlineAndMediaParser.trimLeadingTrailingBlankLines(
                                    WikiHtmlInlineAndMediaParser.parseInlineNodes(inlineBuffer, templateContext)
                                )
                                inlineBuffer.clear()
                                if (spans.isNotEmpty()) {
                                    val beforeIdx = result.size
                                    result += WikiBlock.Paragraph(spans, alignCenter = tag == "center")
                                    if (blockAnchorsOut != null && pendingAnchors.isNotEmpty()) {
                                        blockAnchorsOut.getOrPut(beforeIdx) { mutableListOf() }.addAll(pendingAnchors)
                                        pendingAnchors.clear()
                                    }
                                }
                            }
                            for (node in child.childNodes()) {
                                val isBlockOrNestedBlockWrapper = node is Element && (
                                    node.tagName().lowercase() in setOf(
                                        "ul", "ol", "table", "div", "p", "dl", "blockquote",
                                        "h1", "h2", "h3", "h4", "h5", "h6", "figure", "hr", "section"
                                    ) ||
                                        (node.tagName().lowercase() in WikiHtmlSectionSplitter.transparentFormattingTags &&
                                            WikiHtmlSectionSplitter.containsBlockDescendant(node))
                                    )
                                if (isBlockOrNestedBlockWrapper) {
                                    flushInlineBuffer()
                                    val beforeNested = result.size
                                    parseElementsInto(
                                        elements = listOf(node as Element),
                                        navboxesOut = navboxesOut,
                                        chartsById = chartsById,
                                        consumedChartIds = consumedChartIds,
                                        result = result,
                                        blockAnchorsOut = blockAnchorsOut,
                                        pendingAnchors = pendingAnchors
                                    )
                                    if (tag == "center" && result.size > beforeNested) {
                                        for (i in beforeNested until result.size) {
                                            val blk = result[i]
                                            if (blk is WikiBlock.Paragraph && !blk.alignCenter) {
                                                result[i] = blk.copy(alignCenter = true)
                                            }
                                        }
                                    }
                                } else {
                                    inlineBuffer += node
                                }
                            }
                            flushInlineBuffer()
                        } else {
                            val spans = WikiHtmlInlineAndMediaParser.trimLeadingTrailingBlankLines(
                                WikiHtmlInlineAndMediaParser.parseInlineNodes(listOf(child), templateContext)
                            )
                            if (spans.isNotEmpty()) {
                                result += WikiBlock.Paragraph(spans, alignCenter = tag == "center")
                            }
                        }
                    }

                    tag == "div" || tag == "section" -> {
                        val divCss = CssInlineStyleParser.parse(child)
                        val isCenteredDiv = child.hasClass("center") ||
                            child.hasClass("template-center-block") ||
                            divCss.textAlign == "center"
                        val isEndDiv = divCss.textAlign == "end"
                        val beforeNested = result.size
                        if (blockAnchorsOut != null) {
                            WikiHtmlSectionSplitter.normalizeValidDomAnchor(child.id())?.let { pendingAnchors += it }
                        }
                        parseElementsInto(
                            elements = child.children(),
                            navboxesOut = navboxesOut,
                            chartsById = chartsById,
                            consumedChartIds = consumedChartIds,
                            result = result,
                            blockAnchorsOut = blockAnchorsOut,
                            pendingAnchors = pendingAnchors
                        )
                        if (result.size > beforeNested) {
                            anchorsDelegated = true
                            if (isCenteredDiv || isEndDiv) {
                                for (i in beforeNested until result.size) {
                                    val blk = result[i]
                                    if (blk is WikiBlock.Paragraph) {
                                        result[i] = blk.copy(
                                            alignCenter = blk.alignCenter || isCenteredDiv,
                                            alignEnd = blk.alignEnd || isEndDiv
                                        )
                                    }
                                }
                            }
                        } else {
                            // Check standalone centered image inside div (skip tiny decorative SVGs & quote brackets)
                            val img = child.selectFirst("img")
                            if (img != null && child.text().isBlank() && !QuoteTemplateParser.isTinyDecorativeSvg(img)) {
                                if (WikiHtmlInlineAndMediaParser.isInlineSizedImage(img)) {
                                    val linkTarget = child.selectFirst("a[href]")?.let { WikiHtmlInlineAndMediaParser.extractWikiTarget(it) }
                                    WikiHtmlInlineAndMediaParser.buildInlineImageSpan(img, linkTarget = linkTarget)?.let { span ->
                                        result += WikiBlock.Paragraph(
                                            spans = listOf(span),
                                            alignCenter = isCenteredDiv,
                                            alignEnd = isEndDiv
                                        )
                                    }
                                } else {
                                    WikiHtmlInlineAndMediaParser.buildGalleryImage(img)?.let { gImg ->
                                        result += WikiBlock.ImageFigure(gImg)
                                    }
                                }
                            } else {
                                val spans = WikiHtmlInlineAndMediaParser.trimLeadingTrailingBlankLines(
                                    WikiHtmlInlineAndMediaParser.parseInlineNodes(
                                        nodes = child.childNodes(),
                                        templateContext = templateContext,
                                        mixedWithText = child.text().isNotBlank(),
                                        initialCss = divCss
                                    )
                                )
                                if (spans.isNotEmpty()) {
                                    result += WikiBlock.Paragraph(
                                        spans = spans,
                                        alignCenter = isCenteredDiv,
                                        alignEnd = isEndDiv
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (blockAnchorsOut != null && !anchorsDelegated) {
                val collected = WikiHtmlSectionSplitter.collectElementAnchors(child)
                if (result.size > startIdx) {
                    if (pendingAnchors.isNotEmpty() || collected.isNotEmpty()) {
                        val list = blockAnchorsOut.getOrPut(startIdx) { mutableListOf() }
                        if (pendingAnchors.isNotEmpty()) {
                            list.addAll(pendingAnchors)
                            pendingAnchors.clear()
                        }
                        if (collected.isNotEmpty()) {
                            list.addAll(collected)
                        }
                    }
                } else if (collected.isNotEmpty()) {
                    pendingAnchors.addAll(collected)
                }
            }
        }
    }

    private fun parseDefinitionList(
        dlEl: Element,
        navboxesOut: MutableList<NavboxGroup>
    ): WikiBlock.DefinitionList? {
        val items = mutableListOf<DefinitionListItem>()
        var pendingTerm: List<WikiInlineSpan> = emptyList()

        for (child in dlEl.select("> dt, > dd")) {
            if (child.tagName().equals("dt", ignoreCase = true)) {
                if (pendingTerm.isNotEmpty()) {
                    items += DefinitionListItem(termSpans = pendingTerm)
                }
                pendingTerm = WikiHtmlInlineAndMediaParser.trimLeadingTrailingBlankLines(
                    WikiHtmlInlineAndMediaParser.parseInlineNodes(child.childNodes(), templateContext)
                )
            } else {
                val hasBlockChildren = child.selectFirst("> dl, > ul, > ol, > table, > div, > p, > blockquote, > pre, > figure") != null
                if (hasBlockChildren) {
                    val nestedBlocks = parseContainer(child, navboxesOut)
                    if (nestedBlocks.isNotEmpty()) {
                        items += DefinitionListItem(
                            termSpans = pendingTerm,
                            descriptionBlocks = nestedBlocks
                        )
                        pendingTerm = emptyList()
                        continue
                    }
                }
                val descSpans = WikiHtmlInlineAndMediaParser.trimLeadingTrailingBlankLines(
                    WikiHtmlInlineAndMediaParser.parseInlineNodes(child.childNodes(), templateContext)
                )
                if (descSpans.isNotEmpty() || pendingTerm.isNotEmpty()) {
                    items += DefinitionListItem(
                        termSpans = pendingTerm,
                        descriptionSpans = descSpans
                    )
                    pendingTerm = emptyList()
                }
            }
        }
        if (pendingTerm.isNotEmpty()) {
            items += DefinitionListItem(termSpans = pendingTerm)
        }
        return if (items.isNotEmpty()) WikiBlock.DefinitionList(items) else null
    }

    private fun parseListElement(
        listEl: Element,
        isReferences: Boolean = listEl.hasClass("references")
    ): List<ListItemNode> {
        return listEl.select("> li").mapNotNull { li ->
            val inlineNodes = mutableListOf<Node>()
            val nestedChildren = mutableListOf<ListItemNode>()
            var nestedOrdered = false

            val noteId = if (isReferences) {
                li.id().trim().takeIf { it.isNotBlank() }?.let { WikiTargetRef.normalizeAnchor(it) }
            } else {
                null
            }
            val backlinks = if (isReferences || li.selectFirst(".mw-cite-backlink") != null) {
                val seenAnchors = LinkedHashSet<String>()
                li.select(".mw-cite-backlink a[href]").mapNotNull { a ->
                    val rawHref = a.attr("href").trim()
                    if (!rawHref.startsWith("#")) return@mapNotNull null
                    val anchorId = WikiTargetRef.normalizeAnchor(rawHref.removePrefix("#"))
                    if (anchorId.isBlank() || !seenAnchors.add(anchorId)) return@mapNotNull null
                    val rawLabel = a.text().trim().removePrefix("↑").trim()
                    FootnoteBacklink(
                        label = rawLabel.ifBlank { "↑" },
                        anchorId = anchorId
                    )
                }
            } else {
                emptyList()
            }

            // For reference items, prefer .reference-text
            val refTextEl = li.selectFirst(".reference-text")
            if (refTextEl != null) {
                val spans = WikiHtmlInlineAndMediaParser.trimLeadingTrailingBlankLines(
                    WikiHtmlInlineAndMediaParser.parseInlineNodes(refTextEl.childNodes(), templateContext)
                )
                return@mapNotNull if (spans.isEmpty()) {
                    null
                } else {
                    ListItemNode(
                        spans = spans,
                        noteId = noteId,
                        backlinks = backlinks
                    )
                }
            }

            for (node in li.childNodes()) {
                if (node is Element && node.hasClass("mw-cite-backlink")) {
                    continue
                }
                if (node is Element && (node.tagName().equals("ul", true) || node.tagName().equals("ol", true))) {
                    nestedOrdered = node.tagName().equals("ol", true)
                    nestedChildren += parseListElement(node, isReferences = false)
                } else {
                    inlineNodes += node
                }
            }
            val spans = WikiHtmlInlineAndMediaParser.trimLeadingTrailingBlankLines(
                WikiHtmlInlineAndMediaParser.parseInlineNodes(inlineNodes, templateContext)
            )
            if (spans.isEmpty() && nestedChildren.isEmpty()) {
                null
            } else {
                ListItemNode(
                    spans = spans,
                    children = nestedChildren,
                    childrenOrdered = nestedOrdered,
                    noteId = noteId,
                    backlinks = backlinks
                )
            }
        }
    }

    private fun parseTableOrLayout(table: Element, navboxesOut: MutableList<NavboxGroup>): List<WikiBlock> {
        val trs = table.select("> thead > tr, > tbody > tr, > tfoot > tr, > tr")
        if (trs.isEmpty()) return emptyList()

        // 1. Dispatch through priority-ordered template family registry first
        //    (MusicRoom, PagePager, VolumeInfo, TranslationTable, MediaShowcase, Infobox).
        TemplateParserRegistry.dispatchTable(table, trs, templateContext)?.let { return listOf(it) }

        // 2. Detect explicit layout-unwrap contract tables (`.template-layout-split`,
        //    `.template-book-layout`, `data-thb-block="layout-unwrap"`) or legacy borderless
        //    multi-column layout tables (e.g. 东方求闻口授 book spreads).
        //    Explicitly protect `.template-manual-spec` & `.template-book-toc` data tables.
        val isExplicitLayoutUnwrap = TemplateContract.isLayoutUnwrap(table)
        val isProtectedSpecTable = TemplateContract.hasAnyClass(
            table,
            TemplateContract.CLASS_MANUAL_SPEC,
            TemplateContract.CLASS_BOOK_TOC
        )
        if (!isProtectedSpecTable && (isExplicitLayoutUnwrap || (trs.size == 1 && !table.hasClass("infobox")))) {
            val cells = if (isExplicitLayoutUnwrap) {
                trs.flatMap { it.select("> td, > th") }
            } else {
                trs.first()!!.select("> td, > th")
            }
            val isBorderlessLayout = isExplicitLayoutUnwrap || (
                (table.attr("border") == "0" || table.className().isBlank()) &&
                    cells.size in 1..3 &&
                    (table.selectFirst("p, table, ul, ol") != null || table.select("img").size >= 2)
                )
            if (isBorderlessLayout) {
                val unwrapped = mutableListOf<WikiBlock>()
                for (td in cells) {
                    val imgs = WikiHtmlInlineAndMediaParser.parseAllContentImagesIn(td)
                    val hasRichBlocks = td.selectFirst("p, table, ul, ol, h2, h3, h4, div") != null
                    if (!hasRichBlocks && imgs.isNotEmpty()) {
                        if (imgs.size == 1) unwrapped += WikiBlock.ImageFigure(imgs.first())
                        else unwrapped += WikiBlock.Gallery(imgs)
                        val txtSpans = WikiHtmlInlineAndMediaParser.trimLeadingTrailingBlankLines(
                            WikiHtmlInlineAndMediaParser.parseInlineNodes(td.childNodes(), templateContext)
                        )
                        if (txtSpans.isNotEmpty()) unwrapped += WikiBlock.Paragraph(txtSpans)
                    } else {
                        val subBlocks = parseContainer(td, navboxesOut)
                        if (subBlocks.isNotEmpty()) {
                            unwrapped += subBlocks
                        } else {
                            if (imgs.size == 1) unwrapped += WikiBlock.ImageFigure(imgs.first())
                            else if (imgs.size > 1) unwrapped += WikiBlock.Gallery(imgs)
                            val txtSpans = WikiHtmlInlineAndMediaParser.trimLeadingTrailingBlankLines(
                                WikiHtmlInlineAndMediaParser.parseInlineNodes(td.childNodes(), templateContext)
                            )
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
}
