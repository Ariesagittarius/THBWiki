package cc.thbwiki.reader.data.parser.templates.quote

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled dual-channel parser for THBWiki quote templates (`分类:引用模板`):
 * - **Pass 1 (Contract-first)**: `.template-quote` / `.template-tquote` / `.template-rquote` /
 *   `.template-cquote2` / `.template-oquote` / `[data-thb-block="quote"]` with slots
 *   `.template-quote-body`, `.template-quote-cite`, `.template-quote-decor` (or `data-thb-slot`).
 * - **Pass 2 (Legacy heuristic fallback)**: `display: table` + decorative quote SVGs,
 *   `table.cquote` / giant quote glyph tables, and `<blockquote>` + `.templatequotecite`.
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
        if (img.closest(".${TemplateContract.CLASS_QUOTE_DECOR}") != null) return true
        if (img.closest("[${TemplateContract.ATTR_SLOT}=\"ignore\"]") != null) return true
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

    fun hasQuoteContract(el: Element): Boolean =
        TemplateContract.blockType(el) == "quote" ||
            TemplateContract.hasAnyClass(
                el,
                TemplateContract.CLASS_QUOTE,
                TemplateContract.CLASS_TQUOTE,
                TemplateContract.CLASS_RQUOTE,
                TemplateContract.CLASS_CQUOTE2,
                TemplateContract.CLASS_OQUOTE,
                TemplateContract.CLASS_QUOTE_CLASSIC
            )

    fun isQuoteDivContainer(el: Element): Boolean {
        if (!el.tagName().equals("div", ignoreCase = true) && !el.tagName().equals("section", ignoreCase = true)) {
            return false
        }
        // Pass 1: Explicit semantic contract
        if (hasQuoteContract(el)) return true

        // Pass 2: Legacy display:table + decorative quote SVG heuristic
        val style = el.attr("style")
        if (!displayTableRegex.containsMatchIn(style)) return false
        val quoteImgs = el.select("img").filter(::isDecorativeQuoteImage)
        if (quoteImgs.isEmpty()) return false
        return findInnerQuoteRow(el) != null
    }

    fun parseDiv(el: Element, ctx: TemplateParseContext): WikiBlock.Quote? {
        // Pass 1: Explicit contract-based extraction
        if (hasQuoteContract(el)) {
            parseContractQuote(el, ctx)?.let { return it }
        }

        // Pass 2: Legacy display:table heuristic extraction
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

    private fun parseContractQuote(el: Element, ctx: TemplateParseContext): WikiBlock.Quote? {
        val style = resolveContractStyle(el)
        val citeEl = TemplateContract.findSlot(
            el,
            "attribution",
            TemplateContract.CLASS_QUOTE_CITE,
            "templatequotecite"
        )
        val attributionSpans = citeEl?.let {
            ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(it.childNodes()))
        }.orEmpty()

        // Support `模板:Oquote` dual-state hidden/shown quote blocks
        val shownEl = el.selectFirst(".${TemplateContract.CLASS_QUOTE_SHOWN}")
        val hiddenEl = el.selectFirst(".${TemplateContract.CLASS_QUOTE_HIDDEN}")
        if (shownEl != null || hiddenEl != null) {
            val bodySpans = mutableListOf<WikiInlineSpan>()
            val primary = shownEl ?: hiddenEl
            primary?.let {
                bodySpans += ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(it.childNodes()))
            }
            if (shownEl != null && hiddenEl != null) {
                val altSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(hiddenEl.childNodes()))
                if (altSpans.isNotEmpty() && altSpans != bodySpans) {
                    if (bodySpans.isNotEmpty()) bodySpans += WikiInlineSpan.Text("\n")
                    bodySpans += altSpans
                }
            }
            if (bodySpans.isNotEmpty()) {
                return WikiBlock.Quote(
                    spans = bodySpans,
                    attributionSpans = attributionSpans,
                    style = style
                )
            }
        }

        val bodySlot = TemplateContract.findSlot(el, "body", TemplateContract.CLASS_QUOTE_BODY)
            ?: el.selectFirst("blockquote")
        val bodySpans = if (bodySlot != null) {
            val cleaned = bodySlot.clone().apply {
                select(".${TemplateContract.CLASS_QUOTE_CITE}, .templatequotecite, .${TemplateContract.CLASS_QUOTE_DECOR}, [${TemplateContract.ATTR_SLOT}=\"ignore\"]").remove()
            }
            ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cleaned.childNodes()))
        } else {
            val cleaned = el.clone().apply {
                select(".${TemplateContract.CLASS_QUOTE_CITE}, .templatequotecite, .${TemplateContract.CLASS_QUOTE_DECOR}, [${TemplateContract.ATTR_SLOT}=\"ignore\"], [${TemplateContract.ATTR_SLOT}=\"attribution\"]").remove()
            }
            ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cleaned.childNodes()))
        }

        if (bodySpans.isEmpty()) return null
        return WikiBlock.Quote(
            spans = bodySpans,
            attributionSpans = attributionSpans,
            style = style
        )
    }

    private fun resolveContractStyle(el: Element): WikiBlock.QuoteStyle {
        val variant = TemplateContract.variant(el)
        return when {
            el.hasClass(TemplateContract.CLASS_TQUOTE) || variant == "corner-bracket" ->
                WikiBlock.QuoteStyle.CORNER_BRACKET
            el.hasClass(TemplateContract.CLASS_RQUOTE) ||
                el.hasClass(TemplateContract.CLASS_CQUOTE2) ||
                variant == "double-quote" ->
                WikiBlock.QuoteStyle.DOUBLE_QUOTE
            el.hasClass(TemplateContract.CLASS_QUOTE_CLASSIC) || variant == "classic" ->
                WikiBlock.QuoteStyle.CLASSIC
            el.select("img").any {
                val combined = "${it.attr("alt")} ${it.attr("src")}"
                combined.contains("corner", ignoreCase = true)
            } -> WikiBlock.QuoteStyle.CORNER_BRACKET
            el.select("img").any(::isDecorativeQuoteImage) -> WikiBlock.QuoteStyle.DOUBLE_QUOTE
            else -> WikiBlock.QuoteStyle.CLASSIC
        }
    }

    fun parseBlockquote(el: Element, ctx: TemplateParseContext): WikiBlock.Quote? {
        val citeEl = TemplateContract.findSlot(
            el,
            "attribution",
            TemplateContract.CLASS_QUOTE_CITE,
            "templatequotecite"
        )
        val attributionSpans = if (citeEl != null) {
            ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(citeEl.childNodes()))
        } else {
            emptyList()
        }
        val bodySource = if (citeEl != null) {
            el.clone().apply {
                select(".${TemplateContract.CLASS_QUOTE_CITE}, .templatequotecite, [${TemplateContract.ATTR_SLOT}=\"attribution\"]").remove()
            }
        } else {
            el
        }
        val bodySpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(bodySource.childNodes()))
        if (bodySpans.isEmpty()) return null
        val style = if (hasQuoteContract(el)) resolveContractStyle(el) else WikiBlock.QuoteStyle.CLASSIC
        return WikiBlock.Quote(
            spans = bodySpans,
            attributionSpans = attributionSpans,
            style = style
        )
    }

    internal fun extractQuoteCells(
        cells: List<Element>,
        ctx: TemplateParseContext
    ): Pair<WikiBlock.QuoteStyle, List<WikiInlineSpan>>? {
        var detectedStyle = WikiBlock.QuoteStyle.DOUBLE_QUOTE
        val bodySpans = mutableListOf<WikiInlineSpan>()

        for (cell in cells) {
            if (cell.hasClass(TemplateContract.CLASS_QUOTE_DECOR) || TemplateContract.isIgnored(cell)) {
                val combined = cell.select("img").joinToString(" ") { "${it.attr("alt")} ${it.attr("src")}" }
                if (combined.contains("corner", ignoreCase = true)) {
                    detectedStyle = WikiBlock.QuoteStyle.CORNER_BRACKET
                }
                continue
            }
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
 * Table-based quote template handler (Pass 1 `.template-quote` / `[data-thb-block="quote"]`;
 * Pass 2 `table.cquote` or 1–2 row tables framed by decorative quote SVGs or quote glyphs).
 */
object QuoteTableHandler : TableTemplateHandler {
    override val id: String = "quote_table"
    override val priority: Int = 85

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.isEmpty()) return false
        if (QuoteTemplateParser.hasQuoteContract(table)) return true
        if (trs.size > 3) return false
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
        if (QuoteTemplateParser.hasQuoteContract(table)) {
            QuoteTemplateParser.parseDiv(table, ctx)?.let { return it }
        }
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
