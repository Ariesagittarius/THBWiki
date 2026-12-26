package cc.thbwiki.reader.data.parser.templates.tt

import cc.thbwiki.reader.data.model.IndentedLine
import cc.thbwiki.reader.data.model.TranslationRow
import cc.thbwiki.reader.data.model.TranslationRowKind
import cc.thbwiki.reader.data.model.TranslationTableType
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import cc.thbwiki.reader.data.parser.templates.lyrics.LyricsTableHandler
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Unified server-rendered HTML handler for THBWiki's TranslationTable extension
 * (`table.wikitable.tt-table`), routing cleanly by semantic class:
 * - `tt-type-lyrics` (`歌词:`): delegates to [LyricsTableHandler] (`WikiBlock.LyricsSheet`)
 * - `tt-type-dialogue` (`游戏对话:`): parses `tr.tt-content` (`td.tt-char` + `td.tt-ja` + `td.tt-zh`,
 *   preserving `<ruby>`, links, and footnotes), `tr.tt-bbsharp`/`tt-bbcloud`, `tr.tt-remark`,
 *   `tr.tt-narrator`, `tr.tt-header-white` (`td.tt-jaw`/`td.tt-zhw`), `tr.tt-bgm`, `tr.tt-name`,
 *   and `tr.tt-status-header`/`tr.tt-status-content`
 * - `tt-type-omaketxt` / `tt-type-omake` (`附带文档:`): parses bilingual `td.tt-ja` / `td.tt-zh`
 *   blocks while sibling `<ul>`, notice banners, and scene figures stay intact in the document stream
 * - Generic `table.tt-table` (e.g. `tt-type-setting`): preserves poem indentation (`mw-poem-indented`),
 *   clickable links, footnotes, and dialogue rows
 */
object TranslationTableHandler : TableTemplateHandler {
    override val id: String = "tt_unified"
    override val priority: Int = 94

    private val indentEmRegex = Regex(
        """margin-(?:inline-start|left)\s*:\s*([0-9]+(?:\.[0-9]+)?)\s*em""",
        RegexOption.IGNORE_CASE
    )

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.isEmpty()) return false
        if (table.hasClass("tt-type-musicroom")) return false
        return table.hasClass("tt-table") ||
            table.hasClass("tt-type-dialogue") ||
            table.hasClass("tt-type-omaketxt") ||
            table.hasClass("tt-type-omake") ||
            table.hasClass("tt-type-lyrics") ||
            table.selectFirst("tr.tt-lyrics-header, td.tt-lyrics") != null
    }

    override fun parse(
        table: Element,
        trs: List<Element>,
        ctx: TemplateParseContext
    ): WikiBlock? {
        if (table.hasClass("tt-type-lyrics") || table.selectFirst("tr.tt-lyrics-header, td.tt-lyrics") != null) {
            return LyricsTableHandler.parse(table, trs, ctx)
        }

        val tableType = when {
            table.hasClass("tt-type-dialogue") -> TranslationTableType.DIALOGUE
            table.hasClass("tt-type-omaketxt") || table.hasClass("tt-type-omake") -> TranslationTableType.OMAKE
            else -> TranslationTableType.GENERAL
        }

        val rows = mutableListOf<TranslationRow>()
        for (tr in trs) {
            parseRow(tr, tableType, ctx)?.let { rows += it }
        }
        return if (rows.isNotEmpty()) {
            WikiBlock.TranslationTable(rows = rows, tableType = tableType)
        } else {
            null
        }
    }

    private fun parseRow(
        tr: Element,
        tableType: TranslationTableType,
        ctx: TemplateParseContext
    ): TranslationRow? {
        // 1. White location / weather / subsection banner (`tr.tt-header-white`, source `jaw`/`zhw`)
        if (tr.hasClass("tt-header-white") ||
            tr.selectFirst("> td.tt-jaw, > th.tt-jaw, > td.tt-zhw, > th.tt-zhw, > td.tt-w") != null
        ) {
            val jaCell = tr.selectFirst("> td.tt-jaw, > th.tt-jaw, > td.tt-ja, > th.tt-ja, > td.tt-jah, > th.tt-jah")
            val zhCell = tr.selectFirst("> td.tt-zhw, > th.tt-zhw, > td.tt-zh, > th.tt-zh, > td.tt-zhh, > th.tt-zhh")
            val jaLines = jaCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
            val zhLines = zhCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
            if (jaLines.isEmpty() && zhLines.isEmpty()) return null
            return TranslationRow(
                jaLines = jaLines,
                zhLines = zhLines,
                isHeading = true,
                rowKind = TranslationRowKind.HEADER_WHITE
            )
        }

        // 2. BGM cue row (`tr.tt-bgm`)
        if (tr.hasClass("tt-bgm")) {
            val jaCell = tr.selectFirst("> td.tt-ja, > th.tt-ja")
            val zhCell = tr.selectFirst("> td.tt-zh, > th.tt-zh")
            val jaLines = jaCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
            var zhLines = zhCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
            if (jaLines.isEmpty() && zhLines.isEmpty()) {
                val singleCell = tr.selectFirst("> td.tt-bgm, > th.tt-bgm")
                zhLines = singleCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
            }
            if (jaLines.isEmpty() && zhLines.isEmpty()) return null
            return TranslationRow(
                jaLines = jaLines,
                zhLines = zhLines,
                rowKind = TranslationRowKind.BGM
            )
        }

        // 3. Stage status / branch condition row (`tr.tt-status-header`, `tr.tt-status-content`)
        if (tr.hasClass("tt-status-header") || tr.hasClass("tt-status-content")) {
            val statusCell = tr.selectFirst("> td.tt-status, > th.tt-status, > td.tt-text, > th.tt-text")
            val lines = statusCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
            if (lines.isEmpty()) return null
            return TranslationRow(
                zhLines = lines,
                rowKind = TranslationRowKind.STATUS
            )
        }

        // 4. Remark / scene title / narrator note row (`tr.tt-remark`)
        if (tr.hasClass("tt-remark")) {
            val labelCell = tr.selectFirst("> td.tt-remark, > th.tt-remark")
            val jaCell = tr.selectFirst("> td.tt-ja, > th.tt-ja")
            val zhCell = tr.selectFirst("> td.tt-zh, > th.tt-zh")
            val jaLines = jaCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
            var zhLines = zhCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
            var speakerSpans: List<WikiInlineSpan> = emptyList()
            if (jaLines.isEmpty() && zhLines.isEmpty()) {
                zhLines = labelCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
            } else if (labelCell != null) {
                speakerSpans = parseCellSpans(labelCell, ctx)
            }
            if (speakerSpans.isEmpty() && jaLines.isEmpty() && zhLines.isEmpty()) return null
            return TranslationRow(
                speakerSpans = speakerSpans,
                jaLines = jaLines,
                zhLines = zhLines,
                rowKind = TranslationRowKind.REMARK
            )
        }

        // 5. Ending / story narrator row (`tr.tt-narrator`)
        if (tr.hasClass("tt-narrator")) {
            val jaCell = tr.selectFirst("> td.tt-ja, > th.tt-ja")
            val zhCell = tr.selectFirst("> td.tt-zh, > th.tt-zh")
            val jaLines = jaCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
            var zhLines = zhCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
            if (jaLines.isEmpty() && zhLines.isEmpty()) {
                val singleCell = tr.selectFirst("> td.tt-narrator, > th.tt-narrator")
                zhLines = singleCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
            }
            if (jaLines.isEmpty() && zhLines.isEmpty()) return null
            return TranslationRow(
                jaLines = jaLines,
                zhLines = zhLines,
                rowKind = TranslationRowKind.NARRATOR
            )
        }

        // 6. Character title & name introduction card (`tr.tt-name`)
        if (tr.hasClass("tt-name")) {
            val jaCell = tr.selectFirst("> td.tt-ja, > th.tt-ja")
            val zhCell = tr.selectFirst("> td.tt-zh, > th.tt-zh")
            val jaLines = jaCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
            val zhLines = zhCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
            if (jaLines.isEmpty() && zhLines.isEmpty()) return null
            return TranslationRow(
                jaLines = jaLines,
                zhLines = zhLines,
                isHeading = true,
                rowKind = TranslationRowKind.CHARACTER_NAME
            )
        }

        // 7. Standard dialogue / omake / general bilingual row (including `tr.tt-content`,
        //    `tr.tt-dialogue`, `tr.tt-bbsharp`, `tr.tt-bbcloud`, `tr.tt-header`)
        val charCell = tr.selectFirst(
            "> td.tt-char, > th.tt-char, > td.tt-bbsharp, > td.tt-bbcloud, > td.tt-bbcloudgray"
        )
        val jaCell = tr.selectFirst("> td.tt-ja, > th.tt-ja, > td.tt-jah, > th.tt-jah, > td.tt-jaw, > th.tt-jaw")
        val zhCell = tr.selectFirst("> td.tt-zh, > th.tt-zh, > td.tt-zhh, > th.tt-zhh, > td.tt-zhw, > th.tt-zhw")

        // Fallback for standalone status/text cells in non-standard rows
        if (charCell == null && jaCell == null && zhCell == null) {
            val fallbackCell = tr.selectFirst("> td.tt-status, > td.tt-text") ?: return null
            val lines = extractIndentedLinesFromCell(fallbackCell, ctx)
            if (lines.isEmpty()) return null
            return TranslationRow(zhLines = lines, rowKind = TranslationRowKind.STATUS)
        }

        val speakerSpans = charCell?.let { parseCellSpans(it, ctx) }.orEmpty()
        val jaLines = jaCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
        val zhLines = zhCell?.let { extractIndentedLinesFromCell(it, ctx) }.orEmpty()
        if (speakerSpans.isEmpty() && jaLines.isEmpty() && zhLines.isEmpty()) return null

        val isExplicitHeader = jaCell?.hasClass("tt-jah") == true ||
            zhCell?.hasClass("tt-zhh") == true ||
            tr.hasClass("tt-header")
        val looksLikeBgmHeader = tr.hasClass("tt-header") && (
            jaCell?.text()?.trim()?.startsWith("BGM", ignoreCase = true) == true ||
                zhCell?.text()?.trim()?.startsWith("BGM", ignoreCase = true) == true
            )
        val isEmphasis = tr.hasClass("tt-bbsharp") || charCell?.hasClass("tt-bbsharp") == true

        val rowKind = when {
            looksLikeBgmHeader -> TranslationRowKind.BGM
            isExplicitHeader -> TranslationRowKind.HEADING
            tableType == TranslationTableType.DIALOGUE || speakerSpans.isNotEmpty() || tr.hasClass("tt-dialogue") ->
                TranslationRowKind.DIALOGUE
            else -> TranslationRowKind.STANDARD
        }

        return TranslationRow(
            speakerSpans = speakerSpans,
            jaLines = jaLines,
            zhLines = zhLines,
            isHeading = isExplicitHeader && !looksLikeBgmHeader,
            rowKind = rowKind,
            isEmphasis = isEmphasis
        )
    }

    private fun parseCellSpans(cell: Element, ctx: TemplateParseContext): List<WikiInlineSpan> {
        val target = cell.selectFirst(".poem") ?: cell
        return ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(target.childNodes()))
    }

    internal fun extractIndentedLinesFromCell(cell: Element, ctx: TemplateParseContext): List<IndentedLine> {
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
