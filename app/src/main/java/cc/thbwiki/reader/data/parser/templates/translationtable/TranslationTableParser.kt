package cc.thbwiki.reader.data.parser.templates.translationtable

import cc.thbwiki.reader.data.model.IndentedLine
import cc.thbwiki.reader.data.model.TranslationRow
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Decoupled parser for THBWiki's TranslationTable extension (`table.tt-table` and its
 * unexpanded section-parsed raw `ja`/`zh`/`char`/`xx` + `<dl><dd>` form, e.g. 东方求闻史纪/特典).
 *
 * Preserves poem/verse indentation (`mw-poem-indented` margin-inline-start em OR nested `<dl><dd>` depth),
 * clickable wiki links, `[1][2]` footnotes, and speaker dialogue rows (`tt-char` / `char`).
 */
object TranslationTableTableHandler : TableTemplateHandler {
    override val id: String = "translation_table"
    override val priority: Int = 80

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (!table.hasClass("tt-table")) return false
        if (table.hasClass("tt-type-musicroom")) return false
        return trs.any { tr ->
            tr.selectFirst("> td.tt-ja, > td.tt-zh, > th.tt-ja, > th.tt-zh, > td.tt-jah, > td.tt-zhh, > td.tt-char") != null
        }
    }

    override fun parse(
        table: Element,
        trs: List<Element>,
        ctx: TemplateParseContext
    ): WikiBlock? {
        val rows = mutableListOf<TranslationRow>()
        for (tr in trs) {
            val charCell = tr.selectFirst("> td.tt-char, > th.tt-char")
            val jaCell = tr.selectFirst("> td.tt-ja, > th.tt-ja, > td.tt-jah, > th.tt-jah")
            val zhCell = tr.selectFirst("> td.tt-zh, > th.tt-zh, > td.tt-zhh, > th.tt-zhh")

            if (charCell == null && jaCell == null && zhCell == null) continue

            val speakerSpans = charCell?.let { cell ->
                val target = cell.selectFirst(".poem") ?: cell
                ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(target.childNodes()))
            }.orEmpty()

            val jaLines = jaCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
            val zhLines = zhCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
            val isHeading = jaCell?.hasClass("tt-jah") == true ||
                zhCell?.hasClass("tt-zhh") == true ||
                tr.hasClass("tt-header")

            if (speakerSpans.isNotEmpty() || jaLines.isNotEmpty() || zhLines.isNotEmpty()) {
                rows += TranslationRow(
                    speakerSpans = speakerSpans,
                    jaLines = jaLines,
                    zhLines = zhLines,
                    isHeading = isHeading
                )
            }
        }
        return if (rows.isNotEmpty()) WikiBlock.TranslationTable(rows) else null
    }

    private val indentEmRegex = Regex("""margin-(?:inline-start|left)\s*:\s*([0-9]+(?:\.[0-9]+)?)\s*em""", RegexOption.IGNORE_CASE)

    private fun extractIndentedLinesFromCell(cell: Element, ctx: TemplateParseContext): List<IndentedLine> {
        val container = cell.selectFirst(".poem") ?: cell
        val lines = mutableListOf<IndentedLine>()
        val currentNodes = mutableListOf<Node>()
        var currentIndent = 0f

        fun flushLine() {
            if (currentNodes.isEmpty()) {
                currentIndent = 0f
                return
            }
            val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(currentNodes))
            if (spans.isNotEmpty()) {
                lines += IndentedLine(spans = spans, indentEm = currentIndent)
            }
            currentNodes.clear()
            currentIndent = 0f
        }

        fun visitNodes(nodes: List<Node>) {
            for (node in nodes) {
                when (node) {
                    is TextNode -> {
                        val raw = node.wholeText.replace("\r\n", "\n")
                        if (!raw.contains("\n")) {
                            if (raw.isNotEmpty()) currentNodes += TextNode(raw)
                        } else {
                            val parts = raw.split("\n")
                            parts.forEachIndexed { idx, part ->
                                if (part.isNotEmpty()) currentNodes += TextNode(part)
                                if (idx < parts.lastIndex) flushLine()
                            }
                        }
                    }
                    is Element -> {
                        val tag = node.tagName().lowercase()
                        when {
                            tag == "br" -> flushLine()
                            tag == "p" || tag == "div" -> {
                                flushLine()
                                visitNodes(node.childNodes())
                                flushLine()
                            }
                            node.hasClass("mw-poem-indented") -> {
                                val em = indentEmRegex.find(node.attr("style"))
                                    ?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: 1f
                                if (currentNodes.isEmpty()) {
                                    currentIndent = em
                                }
                                currentNodes += node.childNodes()
                            }
                            else -> {
                                currentNodes += node
                            }
                        }
                    }
                }
            }
        }

        visitNodes(container.childNodes())
        flushLine()
        return lines
    }
}

/**
 * Parser for unexpanded section-parsed TranslationTable markup (when MediaWiki parses a
 * subsection without the page-level `<t>` extension trigger, leaving `ja`/`zh`/`char`/`xx`
 * markers inside `<p>` and poem indentation encoded as nested `<dl><dd>`).
 */
object TranslationTableParser {

    private enum class Channel { NONE, CHAR, JA, ZH }

    private val markerLineRegex = Regex("""(?m)^\s*(ja|zh|jah|zhh|char|xx)\s*$""", RegexOption.IGNORE_CASE)

    fun looksLikeRawTranslationContainer(container: Element): Boolean {
        val directPs = container.select("> p")
        if (directPs.isEmpty()) return false
        var hasJa = false
        var hasZh = false
        var hasStructuralMarker = false
        for (p in directPs) {
            val text = p.wholeText().replace("\r\n", "\n")
            for (match in markerLineRegex.findAll(text)) {
                when (match.groupValues[1].lowercase()) {
                    "ja", "jah" -> hasJa = true
                    "zh", "zhh" -> hasZh = true
                    "char", "xx" -> hasStructuralMarker = true
                }
            }
        }
        return hasJa && hasZh && (hasStructuralMarker || container.selectFirst("> dl") != null)
    }

    fun parseRawContainer(container: Element, ctx: TemplateParseContext): List<WikiBlock> {
        val outBlocks = mutableListOf<WikiBlock>()
        val currentTableRows = mutableListOf<TranslationRow>()

        var channel = Channel.NONE
        var isHeading = false
        var speakerSpans = mutableListOf<WikiInlineSpan>()
        var jaLines = mutableListOf<IndentedLine>()
        var zhLines = mutableListOf<IndentedLine>()

        fun flushRow() {
            if (speakerSpans.isNotEmpty() || jaLines.isNotEmpty() || zhLines.isNotEmpty()) {
                currentTableRows += TranslationRow(
                    speakerSpans = speakerSpans.toList(),
                    jaLines = jaLines.toList(),
                    zhLines = zhLines.toList(),
                    isHeading = isHeading
                )
            }
            speakerSpans = mutableListOf()
            jaLines = mutableListOf()
            zhLines = mutableListOf()
            isHeading = false
        }

        fun flushTable() {
            flushRow()
            if (currentTableRows.isNotEmpty()) {
                outBlocks += WikiBlock.TranslationTable(currentTableRows.toList())
                currentTableRows.clear()
            }
            channel = Channel.NONE
        }

        fun appendLine(spans: List<WikiInlineSpan>, indentEm: Float) {
            if (spans.isEmpty()) return
            when (channel) {
                Channel.CHAR -> {
                    if (speakerSpans.isNotEmpty()) {
                        speakerSpans += WikiInlineSpan.Text(" ")
                    }
                    speakerSpans += spans
                }
                Channel.JA -> jaLines += IndentedLine(spans = spans, indentEm = indentEm)
                Channel.ZH -> zhLines += IndentedLine(spans = spans, indentEm = indentEm)
                Channel.NONE -> Unit
            }
        }

        fun parseDl(dl: Element, depth: Int) {
            for (dd in dl.select("> dd")) {
                val inlineNodes = mutableListOf<Node>()
                fun flushInlineSegment() {
                    if (inlineNodes.isEmpty()) return
                    val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(inlineNodes))
                    if (spans.isNotEmpty()) {
                        appendLine(spans, indentEm = depth.toFloat())
                    }
                    inlineNodes.clear()
                }
                for (node in dd.childNodes()) {
                    if (node is Element && node.tagName().equals("dl", ignoreCase = true)) {
                        flushInlineSegment()
                        parseDl(node, depth + 1)
                    } else if (node is Element && node.tagName().equals("br", ignoreCase = true)) {
                        flushInlineSegment()
                    } else {
                        inlineNodes += node
                    }
                }
                flushInlineSegment()
            }
        }

        fun parseParagraph(p: Element) {
            val lineNodes = mutableListOf<Node>()

            fun commitLineNodes() {
                if (lineNodes.isEmpty()) return
                val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(lineNodes))
                if (spans.isNotEmpty()) {
                    appendLine(spans, indentEm = 0f)
                }
                lineNodes.clear()
            }

            fun handleMarkerOrText(rawLine: String) {
                val trimmed = rawLine.trim()
                if (lineNodes.isEmpty()) {
                    when (trimmed.lowercase()) {
                        "ja" -> {
                            if (zhLines.isNotEmpty()) flushRow()
                            channel = Channel.JA
                            return
                        }
                        "zh" -> {
                            channel = Channel.ZH
                            return
                        }
                        "jah" -> {
                            flushRow()
                            isHeading = true
                            channel = Channel.JA
                            return
                        }
                        "zhh" -> {
                            isHeading = true
                            channel = Channel.ZH
                            return
                        }
                        "char" -> {
                            flushRow()
                            channel = Channel.CHAR
                            return
                        }
                        "xx" -> {
                            flushTable()
                            return
                        }
                    }
                    if (trimmed.startsWith("char=", ignoreCase = true)) {
                        flushRow()
                        val name = trimmed.substringAfter("=").trim()
                        if (name.isNotEmpty()) {
                            speakerSpans += WikiInlineSpan.Text(name)
                        }
                        channel = Channel.NONE
                        return
                    }
                }
                if (rawLine.isNotEmpty()) {
                    lineNodes += TextNode(rawLine)
                }
            }

            for (node in p.childNodes()) {
                when (node) {
                    is TextNode -> {
                        val parts = node.wholeText.replace("\r\n", "\n").split("\n")
                        parts.forEachIndexed { idx, part ->
                            handleMarkerOrText(part)
                            if (idx < parts.lastIndex) commitLineNodes()
                        }
                    }
                    is Element -> {
                        if (node.tagName().equals("br", ignoreCase = true)) {
                            commitLineNodes()
                        } else {
                            lineNodes += node
                        }
                    }
                }
            }
            commitLineNodes()
        }

        for (child in container.children()) {
            when (child.tagName().lowercase()) {
                "p" -> parseParagraph(child)
                "dl" -> {
                    if (channel == Channel.JA || channel == Channel.ZH) {
                        parseDl(child, depth = 1)
                    }
                }
                else -> {
                    flushTable()
                    outBlocks += ctx.parseContainerBlocks(child)
                }
            }
        }
        flushTable()
        return outBlocks
    }
}
