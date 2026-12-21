package cc.thbwiki.reader.data.parser.templates.quote

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled parser for THBWiki quote templates (`分类:引用模板`):
 * - `模板:Tquote`: `display: table` layout with `Corner bracket left/right sh1.svg`
 * - `模板:Rquote`: `display: table` layout with `Open Iconic double quote sans left/right.svg`
 * - `模板:Cquote 2`: `display: table` layout with `cquote1.svg` / `cquote2.svg`
 * - `table.cquote` / legacy `<table>` layouts using decorative quote SVGs or giant `「`/`」`/`“`/`”` cells
 * - `模板:Quote` / `模板:Quote classic`: `<blockquote>` with optional `.templatequotecite`
 */
object QuoteTemplateParser {

    private val decorativeQuoteImageRegex = Regex(
        pattern = "(?:corner[_\\s]bracket[_\\s](?:left|right)|open[_\\s]iconic[_\\s]double[_\\s]quote|cquote[12]\\b|quote[_\\s]?(?:left|right|open|close))",
        option = RegexOption.IGNORE_CASE
    )

    private val displayTableRegex = Regex(
        pattern = "display\\s*:\\s*table\\b(?!-)",
        option = RegexOption.IGNORE_CASE
    )

    private val displayTableRowRegex = Regex(
        pattern = "display\\s*:\\s*table-row\\b",
        option = RegexOption.IGNORE_CASE
    )

    private val displayTableCellRegex = Regex(
        pattern = "display\\s*:\\s*table-cell\\b",
        option = RegexOption.IGNORE_CASE
    )

    private val decorativeQuoteGlyphs = setOf("「", "」", "『", "』", "“", "”", "«", "»", "\"")

    fun isDecorativeQuoteImage(img: Element): Boolean {
        val alt = img.attr("alt")
        val src = img.attr("src")
        val srcset = img.attr("srcset")
        return decorativeQuoteImageRegex.containsMatchIn(alt) ||
            decorativeQuoteImageRegex.containsMatchIn(src) ||
            decorativeQuoteImageRegex.containsMatchIn(srcset)
    }

    /**
     * Defensive check for tiny decorative SVG symbols (<= 28px) that should never be
     * promoted into full-width standalone [WikiBlock.ImageFigure] cards.
     */
    fun isTinyDecorativeSvg(img: Element): Boolean {
        if (isDecorativeQuoteImage(img)) return true
        val src = img.attr("src")
        val alt = img.attr("alt")
        val isSvg = src.contains(".svg", ignoreCase = true) || alt.endsWith(".svg", ignoreCase = true)
        if (!isSvg) return false
        val w = img.attr("width").toIntOrNull() ?: return false
        val h = img.attr("height").toIntOrNull() ?: return false
        return w in 1..28 && h in 1..28
    }

    fun isQuoteDivContainer(el: Element): Boolean {
        if (!el.tagName().equals("div", ignoreCase = true)) return false
        val style = el.attr("style")
        if (!displayTableRegex.containsMatchIn(style)) return false
        val quoteImgs = el.select("img").filter(::isDecorativeQuoteImage)
        if (quoteImgs.isEmpty()) return false
        return findInnerQuoteRow(el) != null
    }

    fun parseDiv(el: Element, ctx: TemplateParseContext): WikiBlock.Quote? {
        val innerRow = findInnerQuoteRow(el) ?: return null
        val cells = innerRow.children().filter {
            it.tagName().equals("div", ignoreCase = true) &&
                displayTableCellRegex.containsMatchIn(it.attr("style"))
        }
        if (cells.isEmpty()) return null

        val (style, bodySpans) = extractQuoteCells(cells, ctx) ?: return null

        val outerRows = el.children().filter {
            it.tagName().equals("div", ignoreCase = true) &&
                displayTableRowRegex.containsMatchIn(it.attr("style"))
        }
        val attributionSpans = mutableListOf<WikiInlineSpan>()
        if (outerRows.size >= 2) {
            for (row in outerRows.drop(1)) {
                val rowSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(row.childNodes()))
                if (rowSpans.isNotEmpty()) {
                    if (attributionSpans.isNotEmpty()) attributionSpans += WikiInlineSpan.Text("\n")
                    attributionSpans += rowSpans
                }
            }
        }

        return WikiBlock.Quote(
            spans = bodySpans,
            attributionSpans = attributionSpans,
            style = style
        )
    }

    fun parseBlockquote(el: Element, ctx: TemplateParseContext): WikiBlock.Quote? {
        val citeEl = el.selectFirst(".templatequotecite")
        val attributionSpans = if (citeEl != null) {
            ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(citeEl.childNodes()))
        } else {
            emptyList()
        }
        val bodySource = if (citeEl != null) {
            el.clone().apply { select(".templatequotecite").remove() }
        } else {
            el
        }
        val bodySpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(bodySource.childNodes()))
        if (bodySpans.isEmpty()) return null
        return WikiBlock.Quote(
            spans = bodySpans,
            attributionSpans = attributionSpans,
            style = WikiBlock.QuoteStyle.CLASSIC
        )
    }

    internal fun extractQuoteCells(
        cells: List<Element>,
        ctx: TemplateParseContext
    ): Pair<WikiBlock.QuoteStyle, List<WikiInlineSpan>>? {
        var detectedStyle = WikiBlock.QuoteStyle.DOUBLE_QUOTE
        val bodySpans = mutableListOf<WikiInlineSpan>()

        for (cell in cells) {
            val imgs = cell.select("img")
            val hasDecorativeQuoteImg = imgs.any(::isDecorativeQuoteImage)
            val trimmedText = cell.text().trim()
            if (hasDecorativeQuoteImg && trimmedText.isBlank()) {
                val combined = imgs.joinToString(" ") { "${it.attr("alt")} ${it.attr("src")}" }
                if (combined.contains("corner", ignoreCase = true)) {
                    detectedStyle = WikiBlock.QuoteStyle.CORNER_BRACKET
                }
                continue
            }
            if (imgs.isEmpty() && trimmedText in decorativeQuoteGlyphs) {
                if (trimmedText == "「" || trimmedText == "」" || trimmedText == "『" || trimmedText == "』") {
                    detectedStyle = WikiBlock.QuoteStyle.CORNER_BRACKET
                }
                continue
            }
            val parsed = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cell.childNodes()))
            if (parsed.isNotEmpty()) {
                if (bodySpans.isNotEmpty()) bodySpans += WikiInlineSpan.Text("\n")
                bodySpans += parsed
            }
        }
        if (bodySpans.isEmpty()) return null
        return detectedStyle to bodySpans
    }

    private fun findInnerQuoteRow(root: Element): Element? {
        val rows = root.select("div").filter {
            displayTableRowRegex.containsMatchIn(it.attr("style"))
        }
        return rows.firstOrNull { row ->
            val directCells = row.children().filter {
                it.tagName().equals("div", ignoreCase = true) &&
                    displayTableCellRegex.containsMatchIn(it.attr("style"))
            }
            directCells.size >= 2 && directCells.any { cell ->
                cell.select("img").any(::isDecorativeQuoteImage) && cell.text().isBlank()
            }
        }
    }
}

/**
 * Table-based quote template handler (`table.cquote` or 1–2 row tables framed by
 * decorative quote SVGs or corner-bracket/double-quote glyphs).
 */
object QuoteTableHandler : TableTemplateHandler {
    override val id: String = "quote_table"
    override val priority: Int = 85

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.isEmpty() || trs.size > 3) return false
        if (table.hasClass("cquote") || table.hasClass("rquote")) return true
        val firstCells = trs.first().select("> td, > th")
        if (firstCells.size !in 2..3) return false
        val hasQuoteMarker = firstCells.any { cell ->
            (cell.select("img").any(QuoteTemplateParser::isDecorativeQuoteImage) && cell.text().isBlank()) ||
                (cell.select("img").isEmpty() && cell.text().trim() in setOf("「", "」", "『", "』", "“", "”"))
        }
        return hasQuoteMarker
    }

    override fun parse(table: Element, trs: List<Element>, ctx: TemplateParseContext): WikiBlock? {
        val firstCells = trs.first().select("> td, > th")
        val (style, bodySpans) = QuoteTemplateParser.extractQuoteCells(firstCells, ctx) ?: return null
        val attributionSpans = mutableListOf<WikiInlineSpan>()
        if (trs.size >= 2) {
            for (row in trs.drop(1)) {
                val rowSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(row.childNodes()))
                if (rowSpans.isNotEmpty()) {
                    if (attributionSpans.isNotEmpty()) attributionSpans += WikiInlineSpan.Text("\n")
                    attributionSpans += rowSpans
                }
            }
        }
        return WikiBlock.Quote(
            spans = bodySpans,
            attributionSpans = attributionSpans,
            style = style
        )
    }
}
