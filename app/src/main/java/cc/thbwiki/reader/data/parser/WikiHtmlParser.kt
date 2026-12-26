package cc.thbwiki.reader.data.parser

import cc.thbwiki.reader.data.model.DefinitionListItem
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.HomePortalData
import cc.thbwiki.reader.data.model.ListItemNode
import cc.thbwiki.reader.data.model.NavboxGroup
import cc.thbwiki.reader.data.model.ParsedHtmlResult
import cc.thbwiki.reader.data.model.WikiAnchorTarget
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.model.WikiParsedSection
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.settings.ThbContentRatingHtmlPreprocessor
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
import cc.thbwiki.reader.data.parser.templates.math.MathFormulaParser
import cc.thbwiki.reader.data.parser.templates.media.MediaEmbedParser
import cc.thbwiki.reader.data.parser.templates.musicroom.MusicRoomDslParser
import cc.thbwiki.reader.data.parser.templates.notice.NoticeBannerParser
import cc.thbwiki.reader.data.parser.templates.portal.HomePortalParser
import cc.thbwiki.reader.data.parser.templates.quote.QuoteTemplateParser
import cc.thbwiki.reader.data.parser.templates.source.SourceCitationParser
import cc.thbwiki.reader.data.parser.templates.style.CssColorParser
import cc.thbwiki.reader.data.parser.templates.style.CssInlineStyleParser
import cc.thbwiki.reader.data.parser.templates.style.ParsedInlineCss
import cc.thbwiki.reader.data.parser.templates.trackinfo.LyricsTrackInfoTableHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicInteger

object WikiHtmlParser {

    private val heimuCounter = AtomicInteger(0)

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
        val tocMaxLevel = extractTocMaxLevel(doc)

        // 1. Document-level footnote extraction & canonical ID normalization (full-page Cite support)
        val footnotes = FootnotePostProcessor.extractAndNormalize(root) { nodes ->
            trimLeadingTrailingBlankLines(parseInlineNodes(nodes))
        }

        // 2. Remove pure noise nodes (keep .navbox so we convert it into inline NavboxCard,
        // keep ol.references inside 注释/参考资料, and keep THBWiki source-scope spans .bg-color-* & .Template-Fact)
        root.select("#toc, .toc, .disambig-description, script, style, .mw-editsection, .magnify, .mw-empty-elt, .mw-cite-backlink").remove()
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
        val segments = partitionRootIntoSegments(topChildren)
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
                            val anchors = collectElementAnchors(el)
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
        val split = splitBlocksIntoSections(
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

    private val tocLimitRegex = Regex("""\btoclimit-([1-6])\b""", RegexOption.IGNORE_CASE)

    private fun extractTocMaxLevel(doc: Element): Int? {
        var minLimit: Int? = null
        doc.select("[class*=toclimit-]").forEach { el ->
            tocLimitRegex.findAll(el.className()).forEach { match ->
                val level = match.groupValues[1].toIntOrNull() ?: return@forEach
                if (minLimit == null || level < minLimit!!) {
                    minLimit = level
                }
            }
        }
        return minLimit
    }

    private fun extractDirectHeadingLevel(el: Element): Int? {
        val tag = el.tagName().lowercase()
        if (tag in setOf("h1", "h2", "h3", "h4", "h5", "h6")) {
            return tag.substring(1).toIntOrNull()
        }
        if (tag == "div" && el.hasClass("mw-heading")) {
            val inner = el.selectFirst("> h1, > h2, > h3, > h4, > h5, > h6")
            if (inner != null) return inner.tagName().substring(1).toIntOrNull()
        }
        return null
    }

    private fun partitionRootIntoSegments(topChildren: List<Element>): List<List<Element>> {
        if (topChildren.isEmpty()) return emptyList()
        val minHeadingLevel = topChildren.mapNotNull { extractDirectHeadingLevel(it) }.minOrNull()
            ?: return listOf(topChildren)
        val splitThreshold = if (minHeadingLevel <= 2) 2 else minHeadingLevel
        val segments = mutableListOf<List<Element>>()
        var current = mutableListOf<Element>()
        for (el in topChildren) {
            val level = extractDirectHeadingLevel(el)
            if (level != null && level <= splitThreshold && current.isNotEmpty()) {
                segments += current
                current = mutableListOf()
            }
            current += el
        }
        if (current.isNotEmpty()) segments += current
        return segments
    }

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

    private fun normalizeValidDomAnchor(rawId: String): String? {
        val trimmed = rawId.trim()
        if (trimmed.isBlank()) return null
        if (trimmed.startsWith("cite_note", ignoreCase = true) ||
            trimmed.startsWith("cite_ref", ignoreCase = true) ||
            trimmed.startsWith("jqplot-", ignoreCase = true) ||
            trimmed.equals("toc", ignoreCase = true) ||
            trimmed.equals("catlinks", ignoreCase = true) ||
            trimmed.equals("firstHeading", ignoreCase = true)
        ) {
            return null
        }
        return WikiTargetRef.normalizeAnchor(trimmed).takeIf { it.isNotBlank() }
    }

    private fun collectElementAnchors(el: Element): List<String> {
        if (el.hasClass("navbox")) return emptyList()
        val anchors = LinkedHashSet<String>()
        normalizeValidDomAnchor(el.id())?.let { anchors += it }
        for (desc in el.select("[id]")) {
            if (desc === el) continue
            if (desc.closest(".navbox") != null) continue
            normalizeValidDomAnchor(desc.id())?.let { anchors += it }
        }
        return anchors.toList()
    }

    private data class SplitSectionsResult(
        val leadBlocks: List<WikiBlock>,
        val sections: List<WikiParsedSection>,
        val tocSections: List<WikiSection>,
        val anchorTargets: Map<String, WikiAnchorTarget>
    )

    private fun splitBlocksIntoSections(
        allBlocks: List<WikiBlock>,
        rawBlockAnchors: Map<Int, List<String>>,
        apiSections: List<WikiSection>,
        tocMaxLevel: Int? = null
    ): SplitSectionsResult {
        if (allBlocks.isEmpty()) {
            val limitedApi = tocMaxLevel?.let { maxLvl ->
                apiSections.filter { it.htmlLevel <= maxLvl }.ifEmpty { apiSections }
            } ?: apiSections
            return SplitSectionsResult(
                leadBlocks = emptyList(),
                sections = emptyList(),
                tocSections = limitedApi,
                anchorTargets = emptyMap()
            )
        }

        val leadBlocks = mutableListOf<WikiBlock>()
        val sections = mutableListOf<WikiParsedSection>()
        val anchorTargets = LinkedHashMap<String, WikiAnchorTarget>()
        val deferredExtraAnchors = mutableListOf<Pair<Int, WikiAnchorTarget>>()

        fun registerHeading(anchor: String, title: String, target: WikiAnchorTarget) {
            anchor.takeIf { it.isNotBlank() }
                ?.let(WikiTargetRef::normalizeAnchor)
                ?.takeIf { it.isNotBlank() }
                ?.let { anchorTargets.putIfAbsent(it, target) }
            title.takeIf { it.isNotBlank() }
                ?.let(WikiTargetRef::normalizeAnchor)
                ?.takeIf { it.isNotBlank() }
                ?.let { anchorTargets.putIfAbsent(it, target) }
        }

        val effectiveTocSections: List<WikiSection>

        if (apiSections.isNotEmpty()) {
            val minTocLevel = apiSections.minOf { it.level }
            val topApiSections = apiSections.filter { it.level == minTocLevel }
            val topHtmlLevel = topApiSections.minOfOrNull { it.htmlLevel } ?: 2

            var currentSection: WikiSection? = null
            var currentBlocks = mutableListOf<WikiBlock>()
            var apiCursor = 0
            var autoCounter = 1
            val usedSectionIndices = apiSections.map { it.index }.toMutableSet()

            fun flushCurrentSection() {
                val sec = currentSection ?: return
                sections += WikiParsedSection(section = sec, blocks = currentBlocks)
                currentSection = null
                currentBlocks = mutableListOf()
            }

            allBlocks.forEachIndexed { blkIdx, block ->
                if (block is WikiBlock.Heading && block.isHtmlHeading) {
                    val normAnchor = block.anchor.takeIf { it.isNotBlank() }?.let(WikiTargetRef::normalizeAnchor)
                    val normTitle = WikiTargetRef.normalizeAnchor(block.text)

                    var matchPos = -1
                    if (normAnchor != null) {
                        for (i in apiCursor..topApiSections.lastIndex) {
                            val candidate = topApiSections[i]
                            if (block.level <= candidate.htmlLevel &&
                                WikiTargetRef.normalizeAnchor(candidate.anchor) == normAnchor
                            ) {
                                matchPos = i
                                break
                            }
                        }
                    }
                    if (matchPos < 0) {
                        for (i in apiCursor..topApiSections.lastIndex) {
                            val candidate = topApiSections[i]
                            if (block.level == candidate.htmlLevel &&
                                WikiTargetRef.normalizeAnchor(candidate.title) == normTitle
                            ) {
                                matchPos = i
                                break
                            }
                        }
                    }

                    if (matchPos >= 0) {
                        flushCurrentSection()
                        val matched = topApiSections[matchPos]
                        val effectiveSec = matched.copy(
                            anchor = if (matched.anchor.isBlank() && block.anchor.isNotBlank()) block.anchor else matched.anchor,
                            titleSpans = if (block.titleSpans.isNotEmpty()) block.titleSpans else matched.titleSpans
                        )
                        currentSection = effectiveSec
                        apiCursor = matchPos + 1
                        val target = WikiAnchorTarget.SectionHeader(effectiveSec.index)
                        registerHeading(effectiveSec.anchor, effectiveSec.title, target)
                        registerHeading(block.anchor, block.text, target)
                        deferredExtraAnchors += blkIdx to target
                    } else if (block.level <= topHtmlLevel) {
                        flushCurrentSection()
                        var autoIdx = "auto_h_${autoCounter++}"
                        while (!usedSectionIndices.add(autoIdx)) {
                            autoIdx = "auto_h_${autoCounter++}"
                        }
                        val syntheticSec = WikiSection(
                            index = autoIdx,
                            level = minTocLevel,
                            title = block.text,
                            number = "",
                            anchor = block.anchor.ifBlank { block.text },
                            htmlLevel = block.level,
                            titleSpans = block.titleSpans
                        )
                        currentSection = syntheticSec
                        val target = WikiAnchorTarget.SectionHeader(syntheticSec.index)
                        registerHeading(block.anchor, block.text, target)
                        deferredExtraAnchors += blkIdx to target
                    } else {
                        val sec = currentSection
                        if (sec == null) {
                            val pos = leadBlocks.size
                            leadBlocks += block
                            val target = WikiAnchorTarget.LeadBlock(pos)
                            registerHeading(block.anchor, block.text, target)
                            deferredExtraAnchors += blkIdx to target
                        } else {
                            val pos = currentBlocks.size
                            currentBlocks += block
                            val target = WikiAnchorTarget.SectionBlock(sec.index, pos)
                            registerHeading(block.anchor, block.text, target)
                            deferredExtraAnchors += blkIdx to target
                        }
                    }
                } else {
                    val sec = currentSection
                    if (sec == null) {
                        val pos = leadBlocks.size
                        leadBlocks += block
                        deferredExtraAnchors += blkIdx to WikiAnchorTarget.LeadBlock(pos)
                    } else {
                        val pos = currentBlocks.size
                        currentBlocks += block
                        deferredExtraAnchors += blkIdx to WikiAnchorTarget.SectionBlock(sec.index, pos)
                    }
                }
            }
            flushCurrentSection()
            effectiveTocSections = apiSections
        } else {
            val htmlHeadings = allBlocks.filterIsInstance<WikiBlock.Heading>().filter { it.isHtmlHeading }
            if (htmlHeadings.isEmpty()) {
                allBlocks.forEachIndexed { blkIdx, block ->
                    leadBlocks += block
                    deferredExtraAnchors += blkIdx to WikiAnchorTarget.LeadBlock(blkIdx)
                }
                effectiveTocSections = emptyList()
            } else {
                val minHtmlLevel = htmlHeadings.minOf { it.level }
                val synthesizedToc = mutableListOf<WikiSection>()
                val levelCounters = IntArray(7)
                var secOrdinal = 0
                var currentSection: WikiSection? = null
                var currentBlocks = mutableListOf<WikiBlock>()

                fun flushCurrentSection() {
                    val sec = currentSection ?: return
                    sections += WikiParsedSection(section = sec, blocks = currentBlocks)
                    currentSection = null
                    currentBlocks = mutableListOf()
                }

                allBlocks.forEachIndexed { blkIdx, block ->
                    if (block is WikiBlock.Heading && block.isHtmlHeading) {
                        secOrdinal++
                        val tocDepth = (block.level - minHtmlLevel).coerceIn(0, 5)
                        levelCounters[tocDepth]++
                        for (d in (tocDepth + 1)..6) levelCounters[d] = 0
                        val number = (0..tocDepth).joinToString(".") { d ->
                            levelCounters[d].coerceAtLeast(1).toString()
                        }
                        val sec = WikiSection(
                            index = secOrdinal.toString(),
                            level = tocDepth + 1,
                            title = block.text,
                            number = number,
                            anchor = block.anchor.ifBlank { block.text },
                            htmlLevel = block.level,
                            titleSpans = block.titleSpans
                        )
                        synthesizedToc += sec

                        if (block.level <= minHtmlLevel) {
                            flushCurrentSection()
                            currentSection = sec
                            val target = WikiAnchorTarget.SectionHeader(sec.index)
                            registerHeading(sec.anchor, sec.title, target)
                            deferredExtraAnchors += blkIdx to target
                        } else {
                            val active = currentSection
                            if (active == null) {
                                val pos = leadBlocks.size
                                leadBlocks += block
                                val target = WikiAnchorTarget.LeadBlock(pos)
                                registerHeading(sec.anchor, sec.title, target)
                                deferredExtraAnchors += blkIdx to target
                            } else {
                                val pos = currentBlocks.size
                                currentBlocks += block
                                val target = WikiAnchorTarget.SectionBlock(active.index, pos)
                                registerHeading(sec.anchor, sec.title, target)
                                deferredExtraAnchors += blkIdx to target
                            }
                        }
                    } else {
                        val active = currentSection
                        if (active == null) {
                            val pos = leadBlocks.size
                            leadBlocks += block
                            deferredExtraAnchors += blkIdx to WikiAnchorTarget.LeadBlock(pos)
                        } else {
                            val pos = currentBlocks.size
                            currentBlocks += block
                            deferredExtraAnchors += blkIdx to WikiAnchorTarget.SectionBlock(active.index, pos)
                        }
                    }
                }
                flushCurrentSection()
                effectiveTocSections = synthesizedToc
            }
        }

        // Register non-heading DOM anchors (e.g. <table id="...">, <tr id="...">, {{anchor|...}}) without overriding headings
        for ((blkIdx, target) in deferredExtraAnchors) {
            rawBlockAnchors[blkIdx]?.forEach { normAnchor ->
                anchorTargets.putIfAbsent(normAnchor, target)
            }
        }

        val limitedTocSections = tocMaxLevel?.let { maxLvl ->
            effectiveTocSections.filter { it.htmlLevel <= maxLvl }.ifEmpty { effectiveTocSections }
        } ?: effectiveTocSections

        return SplitSectionsResult(
            leadBlocks = leadBlocks,
            sections = sections,
            tocSections = limitedTocSections,
            anchorTargets = anchorTargets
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
                        val anchors = collectElementAnchors(child).toMutableList()
                        child.select("h1, h2, h3, h4, h5, h6, .mw-headline").forEach { h ->
                            normalizeValidDomAnchor(h.text())?.let { anchors += it }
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
                        normalizeValidDomAnchor(child.id())?.let { pendingAnchors += it }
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
                                    titleSpans = parseHeadingTitleSpans(titleNode)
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
                                titleSpans = parseHeadingTitleSpans(titleNode)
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
                                .filter { !shouldRenderInlineImage(it, mixedWithText = hasText) }
                                .mapNotNull { buildGalleryImage(it) }

                            if (blockImgs.size == 1) {
                                result += WikiBlock.ImageFigure(blockImgs.first())
                            } else if (blockImgs.size > 1) {
                                result += WikiBlock.Gallery(blockImgs)
                            }

                            val spans = trimLeadingTrailingBlankLines(
                                parseInlineNodes(
                                    child.childNodes(),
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

                    // Preformatted block: preserve rich inline HTML (bold/links) as a wrapped callout box,
                    // while keeping genuine code/plain-pre blocks in CodeBlockCard.
                    tag == "pre" -> {
                        val isExplicitCode = child.selectFirst("code") != null ||
                            child.hasClass("mw-code") ||
                            child.classNames().any { it.startsWith("lang-") || it.startsWith("language-") }
                        val hasRichInlineMarkup = !isExplicitCode &&
                            child.selectFirst("a, b, strong, i, em, u, s, del, span") != null
                        if (hasRichInlineMarkup) {
                            val spans = trimLeadingTrailingBlankLines(
                                parseInlineNodes(child.childNodes(), mixedWithText = true)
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

                    // Lists (including ol.references for 注释!)
                    tag == "ul" || tag == "ol" -> {
                        val items = parseListElement(child)
                        if (items.isNotEmpty()) {
                            result += WikiBlock.ListBlock(ordered = tag == "ol", items = items)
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
                            if (isInlineSizedImage(img)) {
                                val linkTarget = child.selectFirst("a[href]")?.let { extractWikiTarget(it) }
                                buildInlineImageSpan(img, linkTarget = linkTarget)?.let { span ->
                                    result += WikiBlock.Paragraph(listOf(span))
                                }
                            } else {
                                buildGalleryImage(img)?.let { gImg ->
                                    result += WikiBlock.ImageFigure(gImg)
                                }
                            }
                        }
                    }

                    tag in setOf("big", "small", "center", "font", "span", "b", "strong", "i", "em", "u", "s", "del", "article", "main", "aside") -> {
                        if (child.selectFirst("> ul, > ol, > table, > div, > p, > dl, > blockquote, > h1, > h2, > h3, > h4, > h5, > h6, > figure") != null) {
                            if (blockAnchorsOut != null) {
                                normalizeValidDomAnchor(child.id())?.let { pendingAnchors += it }
                            }
                            anchorsDelegated = true
                            parseElementsInto(
                                elements = child.children(),
                                navboxesOut = navboxesOut,
                                chartsById = chartsById,
                                consumedChartIds = consumedChartIds,
                                result = result,
                                blockAnchorsOut = blockAnchorsOut,
                                pendingAnchors = pendingAnchors
                            )
                        } else {
                            val spans = trimLeadingTrailingBlankLines(parseInlineNodes(listOf(child)))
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
                            normalizeValidDomAnchor(child.id())?.let { pendingAnchors += it }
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
                                if (isInlineSizedImage(img)) {
                                    buildInlineImageSpan(img, linkTarget = child.selectFirst("a[href]")?.let { extractWikiTarget(it) })?.let { span ->
                                        result += WikiBlock.Paragraph(
                                            spans = listOf(span),
                                            alignCenter = isCenteredDiv,
                                            alignEnd = isEndDiv
                                        )
                                    }
                                } else {
                                    buildGalleryImage(img)?.let { gImg ->
                                        result += WikiBlock.ImageFigure(gImg)
                                    }
                                }
                            } else {
                                val spans = trimLeadingTrailingBlankLines(
                                    parseInlineNodes(
                                        child.childNodes(),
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
                val collected = collectElementAnchors(child)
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
                pendingTerm = trimLeadingTrailingBlankLines(parseInlineNodes(child.childNodes()))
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
                val descSpans = trimLeadingTrailingBlankLines(parseInlineNodes(child.childNodes()))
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
                caption = img.attr("alt").trim(),
                contentRating = ThbContentRatingHtmlPreprocessor.extractContentRating(img)
            )
        }
    }

    private fun extractImageDimensions(img: Element): Pair<Int?, Int?> {
        val w = img.attr("width").toIntOrNull()?.takeIf { it > 0 }
            ?: img.attr("data-file-width").toIntOrNull()?.takeIf { it > 0 }
        val h = img.attr("height").toIntOrNull()?.takeIf { it > 0 }
            ?: img.attr("data-file-height").toIntOrNull()?.takeIf { it > 0 }
        return w to h
    }

    /**
     * Identifies semantic inline icons/avatars (such as THBWiki's `img.useravatar`, achievement badges,
     * template notice icons under `static.thbwiki.cc/template/`, and icons embedded inside a text-bearing
     * `<a>` link) that often omit HTML `width`/`height` attributes and must NEVER be promoted into
     * standalone full-width [WikiBlock.ImageFigure] cards.
     */
    private fun isAlwaysInlineSemanticImage(img: Element): Boolean {
        if (img.hasClass("useravatar") ||
            img.hasClass("avatar") ||
            img.hasClass("emoji") ||
            img.hasClass("smiley") ||
            img.hasClass("inline-icon")
        ) {
            return true
        }
        val rawSrc = (img.attr("src").ifBlank { img.attr("data-src") }).lowercase()
        if (rawSrc.contains("avatar.thbwiki.cc/") ||
            rawSrc.contains("/avatars/thwikicc_wiki_") ||
            rawSrc.contains("static.thbwiki.cc/template/")
        ) {
            return true
        }
        if (img.closest("a.achievtitle, .achievtitle, .user-achieve-title") != null) {
            return true
        }
        val parentA = img.parent()
        if (parentA != null && parentA.tagName().equals("a", ignoreCase = true) && parentA.text().isNotBlank()) {
            return true
        }
        return false
    }

    private fun isInlineSizedImage(img: Element): Boolean {
        if (QuoteTemplateParser.isDecorativeQuoteImage(img)) return false
        if (isAlwaysInlineSemanticImage(img)) return true
        val (w, h) = extractImageDimensions(img)
        return when {
            w != null && h != null -> h <= 64 && w <= 160
            h != null -> h <= 64
            w != null -> w <= 96
            else -> false
        }
    }

    private fun shouldRenderInlineImage(img: Element, mixedWithText: Boolean): Boolean {
        if (QuoteTemplateParser.isDecorativeQuoteImage(img)) return false
        if (isInlineSizedImage(img)) return true
        if (!mixedWithText) return false
        val (w, h) = extractImageDimensions(img)
        return (h != null && h <= 120) || (w != null && w <= 160)
    }

    private fun buildGalleryImage(img: Element): GalleryImage? {
        val src = extractBestImageUrl(img) ?: return null
        val (w, h) = extractImageDimensions(img)
        return GalleryImage(
            thumbnailUrl = src,
            fullUrl = deriveFullImageUrl(src),
            caption = img.attr("alt").trim(),
            widthPx = w,
            heightPx = h,
            contentRating = ThbContentRatingHtmlPreprocessor.extractContentRating(img)
        )
    }

    private fun buildInlineImageSpan(img: Element, linkTarget: String? = null): WikiInlineSpan.InlineImage? {
        val src = extractBestImageUrl(img) ?: return null
        val (rawW, rawH) = extractImageDimensions(img)
        val isSemanticInline = isAlwaysInlineSemanticImage(img)
        val w = rawW ?: if (isSemanticInline) 20 else null
        val h = rawH ?: if (isSemanticInline) 20 else null
        return WikiInlineSpan.InlineImage(
            url = src,
            fullUrl = deriveFullImageUrl(src),
            alt = img.attr("alt").trim(),
            widthPx = w,
            heightPx = h,
            linkTarget = linkTarget,
            contentRating = ThbContentRatingHtmlPreprocessor.extractContentRating(img)
        )
    }

    private fun parseAllContentImagesIn(el: Element): List<GalleryImage> {
        return el.select("img").mapNotNull { img ->
            if (QuoteTemplateParser.isDecorativeQuoteImage(img)) return@mapNotNull null
            if (isAlwaysInlineSemanticImage(img)) return@mapNotNull null
            val (w, h) = extractImageDimensions(img)
            // Only skip tiny square UI icons (<= 18x18), preserving slender standing character sprites (e.g. 20x40, 22x40)
            if (w != null && h != null && w <= 18 && h <= 18) return@mapNotNull null
            if (w != null && h == null && w in 1..18) return@mapNotNull null
            buildGalleryImage(img)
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

    fun parseHomePortalSync(html: String, todayYmd: Int): HomePortalData =
        HomePortalParser.parse(html, templateContext, todayYmd)

    private data class InlineStyleState(
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val strike: Boolean = false,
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
    ) {
        fun mergeCss(css: ParsedInlineCss): InlineStyleState {
            if (css.isEmpty) return this
            return copy(
                bold = css.bold ?: bold,
                italic = css.italic ?: italic,
                underline = css.underline ?: underline,
                strike = css.strikethrough ?: strike,
                colorHex = css.colorHex ?: colorHex,
                fontScale = css.fontScale ?: fontScale,
                backgroundColorHex = css.backgroundColorHex ?: backgroundColorHex,
                shadowColorHex = css.shadowColorHex ?: shadowColorHex,
                shadowBlurDp = if (css.shadowColorHex != null) css.shadowBlurDp else shadowBlurDp
            )
        }
    }

    private fun parseHeadingTitleSpans(titleNode: Element): List<WikiInlineSpan> {
        val initialCss = CssInlineStyleParser.parse(titleNode)
        val spans = trimLeadingTrailingBlankLines(
            parseInlineNodes(titleNode.childNodes(), mixedWithText = true, initialCss = initialCss)
        )
        val hasRichStyling = spans.any { span ->
            when (span) {
                is WikiInlineSpan.Text ->
                    span.colorHex != null ||
                        span.shadowColorHex != null ||
                        span.backgroundColorHex != null ||
                        span.strikethrough ||
                        span.italic ||
                        span.underline ||
                        span.code ||
                        span.superscript ||
                        span.subscript ||
                        kotlin.math.abs(span.fontScale - 1f) > 0.04f
                is WikiInlineSpan.Link,
                is WikiInlineSpan.Ruby,
                is WikiInlineSpan.Heimu,
                is WikiInlineSpan.MathFormula,
                is WikiInlineSpan.InlineImage -> true
                else -> false
            }
        }
        return if (hasRichStyling) spans else emptyList()
    }

    private fun parseInlineNodes(
        nodes: List<Node>,
        mixedWithText: Boolean = false,
        initialCss: ParsedInlineCss = ParsedInlineCss.EMPTY
    ): List<WikiInlineSpan> = parseInlineNodesInternal(
        nodes = nodes,
        state = InlineStyleState().mergeCss(initialCss),
        mixedWithText = mixedWithText
    )

    private fun parseInlineNodesInternal(
        nodes: List<Node>,
        state: InlineStyleState,
        mixedWithText: Boolean = false
    ): List<WikiInlineSpan> {
        val out = mutableListOf<WikiInlineSpan>()
        fun makeText(t: String, s: InlineStyleState = state) = WikiInlineSpan.Text(
            text = t,
            bold = s.bold,
            italic = s.italic,
            underline = s.underline,
            strikethrough = s.strike,
            code = s.code,
            large = s.large,
            small = s.small,
            superscript = s.superscript,
            subscript = s.subscript,
            colorHex = s.colorHex,
            fontScale = s.fontScale,
            backgroundColorHex = s.backgroundColorHex,
            shadowColorHex = s.shadowColorHex,
            shadowBlurDp = s.shadowBlurDp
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
                                        isExternal = true,
                                        bold = state.bold,
                                        italic = state.italic,
                                        underline = state.underline,
                                        strikethrough = state.strike,
                                        fontScale = state.fontScale,
                                        colorHex = state.colorHex,
                                        shadowColorHex = state.shadowColorHex,
                                        shadowBlurDp = state.shadowBlurDp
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
                    val css = CssInlineStyleParser.parse(node)
                    val next = state.mergeCss(css)
                    when {
                        tag == "br" -> out += WikiInlineSpan.Text("\n")
                        tag == "b" || tag == "strong" -> {
                            out += parseInlineNodesInternal(node.childNodes(), next.copy(bold = true), mixedWithText)
                        }
                        tag == "i" && node.hasClass("touhou98") -> {
                            val glyph = node.text().trim().ifBlank { node.attr("title").trim() }
                            if (glyph.isNotEmpty()) {
                                out += WikiInlineSpan.KeyCap(glyph)
                            }
                        }
                        tag == "i" || tag == "em" -> {
                            out += parseInlineNodesInternal(node.childNodes(), next.copy(italic = true), mixedWithText)
                        }
                        tag == "u" || tag == "ins" -> {
                            out += parseInlineNodesInternal(node.childNodes(), next.copy(underline = true), mixedWithText)
                        }
                        tag == "big" -> {
                            val scaled = (next.fontScale * 1.18f).coerceAtMost(2.15f)
                            out += parseInlineNodesInternal(node.childNodes(), next.copy(large = true, small = false, fontScale = scaled), mixedWithText)
                        }
                        tag == "small" -> {
                            val scaled = (next.fontScale * 0.85f).coerceAtLeast(0.68f)
                            out += parseInlineNodesInternal(node.childNodes(), next.copy(large = false, small = true, fontScale = scaled), mixedWithText)
                        }
                        tag == "del" || tag == "s" -> {
                            out += parseInlineNodesInternal(node.childNodes(), next.copy(strike = true), mixedWithText)
                        }
                        tag == "code" -> {
                            out += parseInlineNodesInternal(node.childNodes(), next.copy(code = true), mixedWithText)
                        }
                        tag == "kbd" || node.hasClass("keyboard-key") -> {
                            val keyText = node.text().trim()
                            if (keyText.isNotEmpty()) {
                                out += WikiInlineSpan.KeyCap(keyText)
                            }
                        }
                        node.hasClass(TemplateContract.CLASS_GAME_INPUT) -> {
                            if (node.selectFirst("kbd, .keyboard-key, img") != null) {
                                out += parseInlineNodesInternal(node.childNodes(), next.copy(bold = true), mixedWithText = true)
                            } else {
                                val inputText = node.text().trim()
                                if (inputText.isNotEmpty()) {
                                    out += WikiInlineSpan.KeyCap(inputText)
                                }
                            }
                        }
                        (
                            TemplateContract.hasAnyClass(
                                node,
                                TemplateContract.CLASS_INLINE_BADGE,
                                TemplateContract.CLASS_STATUS_BADGE
                            ) || node.hasClass("languageicon")
                            ) && node.selectFirst("a[href]") == null -> {
                            val badgeText = node.text().trim().removePrefix("(").removeSuffix(")")
                                .removePrefix("（").removeSuffix("）").trim()
                            if (badgeText.isNotEmpty() && badgeText.length <= 24) {
                                out += WikiInlineSpan.KeyCap(badgeText)
                            } else if (badgeText.isNotEmpty()) {
                                out += makeText(badgeText, next)
                            }
                        }
                        node.hasClass("smj-container") -> {
                            MathFormulaParser.parse(node)?.let { out += it }
                        }
                        node.hasClass("heimu") ||
                            node.hasClass("colormu") ||
                            node.hasClass(TemplateContract.CLASS_HEIMU) ||
                            (tag == "span" && node.hasClass("inside")) -> {
                            val txt = node.text().trim()
                            if (txt.isNotEmpty()) {
                                val seq = heimuCounter.incrementAndGet()
                                out += WikiInlineSpan.Heimu(
                                    id = "heimu_$seq",
                                    text = txt,
                                    hint = node.attr("title").ifBlank { "你知道的太多了" }
                                )
                            }
                        }
                        node.hasClass("thcsearchlinks") || node.hasClass(TemplateContract.CLASS_SEARCH_LINK) -> {
                            val anchor = node.selectFirst("a[href]")
                            val rawHref = anchor?.attr("href")?.trim().orEmpty()
                            val resolvedHref = rawHref.takeIf { it.isNotBlank() }
                                ?.let { ThbWikiSiteConfig.resolveSiteUrl(it) ?: it }
                                .orEmpty()
                            if (resolvedHref.startsWith("http://", ignoreCase = true) ||
                                resolvedHref.startsWith("https://", ignoreCase = true)
                            ) {
                                val rawLabel = anchor?.text()?.trim().orEmpty()
                                    .ifBlank { node.attr(TemplateContract.ATTR_LABEL).trim() }
                                    .ifBlank { anchor?.attr("aria-label")?.trim().orEmpty() }
                                    .ifBlank { anchor?.attr("title")?.trim().orEmpty() }
                                    .ifBlank { anchor?.selectFirst("[title]")?.attr("title")?.trim().orEmpty() }
                                val isSimilar = rawLabel.contains("相似") ||
                                    node.attr(TemplateContract.ATTR_VARIANT).equals("similar", ignoreCase = true) ||
                                    node.closest("td")?.hasClass("title") == true
                                val finalLabel = rawLabel.ifBlank {
                                    if (isSimilar) "搜索相似同人曲" else "流通检索"
                                }
                                out += WikiInlineSpan.SearchAction(
                                    url = resolvedHref,
                                    label = finalLabel,
                                    isSimilarTrack = isSimilar
                                )
                            }
                        }
                        node.hasClass("Template-Fact") ||
                            TemplateContract.hasAnyClass(
                                node,
                                TemplateContract.CLASS_FACT,
                                TemplateContract.CLASS_NOFACT,
                                TemplateContract.CLASS_FANWORK_REF
                            ) -> {
                            SourceCitationParser.parse(node, templateContext)?.let { out += it }
                        }
                        tag == "span" && (
                            node.className().contains("bg-color-") ||
                                TemplateContract.hasAnyClass(
                                    node,
                                    TemplateContract.CLASS_FACT_SCOPE,
                                    TemplateContract.CLASS_NOFACT_SCOPE,
                                    TemplateContract.CLASS_FANWORK_REF_SCOPE
                                )
                            ) -> {
                            val scopedChildren = parseInlineNodesInternal(node.childNodes(), next, mixedWithText)
                            if (scopedChildren.isNotEmpty()) {
                                val scopeHint = node.attr("title").trim()
                                out += WikiInlineSpan.SourceScope(
                                    children = scopedChildren,
                                    sourceHint = scopeHint,
                                    kind = classifySourceScopeKind(node, scopeHint)
                                )
                            }
                        }
                        tag == "span" && node.hasAttr("title") &&
                            (node.hasClass(TemplateContract.CLASS_TOOLTIP) ||
                                node.attr("style").contains("border-bottom", ignoreCase = true)) -> {
                            val txt = node.text().trim()
                            val hint = node.attr("title").trim()
                            if (txt.isNotEmpty() && hint.isNotEmpty()) {
                                out += WikiInlineSpan.Tooltip(text = txt, hint = hint)
                            } else if (txt.isNotEmpty()) {
                                out += makeText(txt, next)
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
                            out += parseInlineNodesInternal(node.childNodes(), next.copy(superscript = true, subscript = false), mixedWithText)
                        }
                        tag == "sub" -> {
                            out += parseInlineNodesInternal(node.childNodes(), next.copy(superscript = false, subscript = true), mixedWithText)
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
                        tag == "img" -> {
                            if (shouldRenderInlineImage(node, mixedWithText = mixedWithText)) {
                                buildInlineImageSpan(node)?.let { out += it }
                            }
                        }
                        tag == "a" -> {
                            val target = extractWikiTarget(node)
                            val href = node.attr("href")
                            val nestedImgs = node.select("img").filter {
                                shouldRenderInlineImage(it, mixedWithText = mixedWithText)
                            }
                            nestedImgs.forEach { imgEl ->
                                buildInlineImageSpan(imgEl, linkTarget = target)?.let { out += it }
                            }
                            val txt = node.text()
                            if (txt.isNotBlank()) {
                                val innerSpanCss = node.selectFirst("span[style], font[color]")?.let {
                                    CssInlineStyleParser.parse(it)
                                } ?: ParsedInlineCss.EMPTY
                                val linkState = next.mergeCss(innerSpanCss)
                                if (target != null) {
                                    out += WikiInlineSpan.Link(
                                        text = txt,
                                        targetPage = target,
                                        isExternal = false,
                                        isRedLink = node.hasClass("new"),
                                        bold = linkState.bold,
                                        italic = linkState.italic,
                                        underline = linkState.underline,
                                        strikethrough = linkState.strike,
                                        fontScale = linkState.fontScale,
                                        colorHex = linkState.colorHex,
                                        shadowColorHex = linkState.shadowColorHex,
                                        shadowBlurDp = linkState.shadowBlurDp
                                    )
                                } else if (
                                    href.startsWith("http://", ignoreCase = true) ||
                                    href.startsWith("https://", ignoreCase = true) ||
                                    href.startsWith("//")
                                ) {
                                    val resolvedExt = ThbWikiSiteConfig.resolveSiteUrl(href) ?: href
                                    out += WikiInlineSpan.Link(
                                        text = txt,
                                        targetPage = "",
                                        isExternal = true,
                                        externalUrl = resolvedExt,
                                        bold = linkState.bold,
                                        italic = linkState.italic,
                                        underline = linkState.underline,
                                        strikethrough = linkState.strike,
                                        fontScale = linkState.fontScale,
                                        colorHex = linkState.colorHex,
                                        shadowColorHex = linkState.shadowColorHex,
                                        shadowBlurDp = linkState.shadowBlurDp
                                    )
                                } else if (href.startsWith("mailto:", ignoreCase = true)) {
                                    out += WikiInlineSpan.Link(
                                        text = txt,
                                        targetPage = "",
                                        isExternal = true,
                                        externalUrl = href.trim(),
                                        bold = linkState.bold,
                                        italic = linkState.italic,
                                        underline = linkState.underline,
                                        strikethrough = linkState.strike,
                                        fontScale = linkState.fontScale,
                                        colorHex = linkState.colorHex,
                                        shadowColorHex = linkState.shadowColorHex,
                                        shadowBlurDp = linkState.shadowBlurDp
                                    )
                                } else {
                                    out += makeText(txt, linkState)
                                }
                            }
                        }
                        tag == "p" -> {
                            if (out.isNotEmpty()) out += WikiInlineSpan.Text("\n")
                            out += parseInlineNodesInternal(node.childNodes(), next, mixedWithText)
                        }
                        else -> {
                            out += parseInlineNodesInternal(node.childNodes(), next, mixedWithText)
                        }
                    }
                }
            }
        }
        return trimSpans(out)
    }

    private fun classifySourceScopeKind(el: Element, hint: String): WikiInlineSpan.SourceCitationKind {
        if (el.hasClass(TemplateContract.CLASS_NOFACT_SCOPE)) {
            return WikiInlineSpan.SourceCitationKind.DUBIOUS
        }
        if (el.hasClass(TemplateContract.CLASS_FANWORK_REF_SCOPE)) {
            return WikiInlineSpan.SourceCitationKind.FANWORK
        }
        if (el.hasClass(TemplateContract.CLASS_FACT_SCOPE)) {
            return WikiInlineSpan.SourceCitationKind.VERIFIED
        }
        val lowerClass = el.className().lowercase()
        if ("bg-color-warning" in lowerClass || hint.contains("不确定") || hint.contains("争议")) {
            return WikiInlineSpan.SourceCitationKind.DUBIOUS
        }
        if (hint.startsWith("可以参考") || hint.contains("二设") || hint.contains("代表作")) {
            return WikiInlineSpan.SourceCitationKind.FANWORK
        }
        return WikiInlineSpan.SourceCitationKind.VERIFIED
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
            val decodedFrag = WikiTargetRef.decodeFragment(rawFrag)
            return if (decodedFrag.isNotBlank()) "#$decodedFrag" else null
        }
        if (href.startsWith("?")) {
            val hashIdx = href.indexOf('#')
            val rawQuery = (if (hashIdx < 0) href else href.substring(0, hashIdx)).removePrefix("?")
            val decodedFrag = if (hashIdx < 0) {
                null
            } else {
                href.substring(hashIdx + 1)
                    .trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let(WikiTargetRef::decodeFragment)
                    ?.takeIf { it.isNotBlank() }
            }
            val customParams = cc.thbwiki.reader.data.model.WikiQueryParams.parseRawQuery(
                rawQuery = rawQuery,
                stripPageControlParams = true
            )
            if (customParams.isEmpty() && decodedFrag == null) return null
            return WikiTargetRef(
                pageTitle = "",
                fragment = decodedFrag,
                queryParams = customParams
            ).toRouteTarget()
        }
        val path = ThbWikiSiteConfig.extractInternalWikiHref(href) ?: return null
        val targetRef = WikiTargetRef.parseInternalPath(
            internalPath = path,
            excludeSpecialAndFilePathStyle = true
        ) ?: return null
        return targetRef.toRouteTarget()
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

    private fun normalizeUrl(url: String): String? =
        ThbWikiSiteConfig.resolveSiteUrl(url)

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
