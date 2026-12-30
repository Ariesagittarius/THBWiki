package cc.thbwiki.reader.data.parser

import cc.thbwiki.reader.data.model.WikiAnchorTarget
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiParsedSection
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.model.WikiTargetRef
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

/**
 * Leaf structural module responsible for TOC level extraction, heading-bounded root segmentation,
 * DOM anchor collection, and splitting flat parsed [WikiBlock] streams into lead blocks,
 * top-level [WikiParsedSection]s, TOC trees, and anchor target maps.
 */
internal object WikiHtmlSectionSplitter {

    private val tocLimitRegex = Regex("""\btoclimit-([1-6])\b""", RegexOption.IGNORE_CASE)

    val transparentFormattingTags = setOf(
        "big", "small", "center", "font", "span", "b", "strong", "i", "em", "u", "s", "del",
        "article", "main", "aside"
    )

    private val blockDescendantSelector =
        "ul, ol, table, div, p, dl, blockquote, h1, h2, h3, h4, h5, h6, figure, hr"

    fun extractTocMaxLevel(doc: Element): Int? {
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

    fun containsBlockDescendant(el: Element): Boolean {
        return el.selectFirst(blockDescendantSelector) != null
    }

    fun extractDirectHeadingLevel(el: Element): Int? {
        var current: Element = el
        // Unwrap nested presentational wrappers (e.g. `<big><big><h2>...</h2></big></big>`)
        // produced by RemexHtml when user pages contain unclosed `<big>` or `<center>` tags.
        var depth = 0
        while (depth < 8 && current.tagName().lowercase() in transparentFormattingTags) {
            val nonEmptyChildren = current.childNodes().filterNot { node ->
                (node is TextNode && node.text().isBlank()) ||
                    (node is Element && node.tagName().equals("br", ignoreCase = true))
            }
            val onlyChild = nonEmptyChildren.singleOrNull() as? Element ?: break
            current = onlyChild
            depth++
        }
        val tag = current.tagName().lowercase()
        if (tag in setOf("h1", "h2", "h3", "h4", "h5", "h6")) {
            return tag.substring(1).toIntOrNull()
        }
        if (tag == "div" && current.hasClass("mw-heading")) {
            val inner = current.selectFirst("> h1, > h2, > h3, > h4, > h5, > h6")
            if (inner != null) return inner.tagName().substring(1).toIntOrNull()
        }
        return null
    }

    fun partitionRootIntoSegments(topChildren: List<Element>): List<List<Element>> {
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

    fun normalizeValidDomAnchor(rawId: String): String? {
        val trimmed = rawId.trim()
        if (trimmed.isBlank()) return null
        if (trimmed.startsWith("jqplot-", ignoreCase = true) ||
            trimmed.equals("toc", ignoreCase = true) ||
            trimmed.equals("catlinks", ignoreCase = true) ||
            trimmed.equals("firstHeading", ignoreCase = true)
        ) {
            return null
        }
        return WikiTargetRef.normalizeAnchor(trimmed).takeIf { it.isNotBlank() }
    }

    fun collectElementAnchors(el: Element): List<String> {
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

    data class SplitSectionsResult(
        val leadBlocks: List<WikiBlock>,
        val sections: List<WikiParsedSection>,
        val tocSections: List<WikiSection>,
        val anchorTargets: Map<String, WikiAnchorTarget>
    )

    fun splitBlocksIntoSections(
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
}
