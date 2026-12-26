package cc.thbwiki.reader.data.parser.templates.timeline

import cc.thbwiki.reader.data.model.TimelineAnnotation
import cc.thbwiki.reader.data.model.TimelineBar
import cc.thbwiki.reader.data.model.TimelineLegendItem
import cc.thbwiki.reader.data.model.TimelineScaleTick
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.util.Locale

/**
 * High-robustness DOM parser for `模板:图形时间轴` / `模板:官方作品时间轴` (Wikipedia `Template:Graphical timeline`).
 *
 * Key guarantees:
 * - Structure-based detection (`#Scale` + `#Timeline` or `#Contains-Timeline-Scale-Notes`), resilient to
 *   duplicate-ID suffixes (`Timeline_2`) and wrapper variations.
 * - Last-wins inline CSS parser (handles duplicate declarations such as `width:100%; ... width:12em;`).
 * - Normalizes all `em` / `px` / `%` coordinates into `[0f, 1f]` fractions relative to the timeline canvas.
 * - Parses flat sibling `#Legend` sequences (`<span>swatch</span><a>label</a><div class="visualClear">`)
 *   and binds unlabelled side-lane bars to their matching legend item by normalized hex color.
 * - Filters empty `#Annotations` placeholder stubs while preserving genuine annotations.
 * - Detects full-height thin lane dividers so dark mode can tint them with `outlineVariant`.
 */
object GraphicalTimelineParser {

    private val NUMERIC_UNIT_REGEX = Regex("""(-?\d+(?:\.\d+)?)\s*(em|rem|px|%|pt)?""", RegexOption.IGNORE_CASE)
    private val HEX_COLOR_REGEX = Regex("""#([0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})\b""")
    private val RGB_COLOR_REGEX = Regex("""rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)""", RegexOption.IGNORE_CASE)

    private val NAMED_COLORS = mapOf(
        "black" to "#000000",
        "white" to "#FFFFFF",
        "red" to "#FF0000",
        "green" to "#008000",
        "blue" to "#0000FF",
        "yellow" to "#FFFF00",
        "cyan" to "#00FFFF",
        "magenta" to "#FF00FF",
        "gray" to "#808080",
        "grey" to "#808080",
        "silver" to "#C0C0C0",
        "lightgray" to "#D3D3D3",
        "lightgrey" to "#D3D3D3",
        "darkgray" to "#A9A9A9",
        "darkgrey" to "#A9A9A9",
        "orange" to "#FFA500",
        "purple" to "#800080",
        "pink" to "#FFC0CB",
        "brown" to "#A52A2A",
        "navy" to "#000080",
        "teal" to "#008080",
        "olive" to "#808000",
        "maroon" to "#800000",
        "gold" to "#FFD700",
        "coral" to "#FF7F50",
        "salmon" to "#FA8072"
    )

    fun matches(el: Element): Boolean {
        if (!el.tagName().equals("div", ignoreCase = true)) return false
        val id = el.id()
        val isOuterContainer = id.equals("Container", ignoreCase = true) ||
            id.startsWith("Container_", ignoreCase = true) ||
            id.equals("Contains-Timeline-Scale-Notes", ignoreCase = true) ||
            id.startsWith("Contains-Timeline-Scale-Notes_", ignoreCase = true)
        if (isOuterContainer) {
            return findTimelineElement(el) != null &&
                (findScaleElement(el) != null || findTimelineElement(el)?.selectFirst("> .bar") != null)
        }
        // Fallback: any wrapper div that directly hosts `#Contains-Timeline-Scale-Notes`
        val directInner = el.children().firstOrNull { child ->
            val cid = child.id()
            cid.equals("Contains-Timeline-Scale-Notes", ignoreCase = true) ||
                cid.startsWith("Contains-Timeline-Scale-Notes_", ignoreCase = true)
        }
        return directInner != null && findTimelineElement(directInner) != null
    }

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock.GraphicalTimeline? {
        val timelineEl = findTimelineElement(el) ?: return null
        val scaleEl = findScaleElement(el)
        val titleEl = findChildByIdPrefix(el, "Title")
        val legendEl = findChildByIdPrefix(el, "Legend")
        val captionEl = findChildByIdPrefix(el, "Caption")
        val annotationsEl = findElementByIdPrefix(el, "Annotations")

        // 1. Parse Title
        val titleSpans = titleEl?.let {
            ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(it.childNodes()))
        }.orEmpty()
        val titlePlain = titleSpans.joinToString("") { it.plainText() }
            .replace('\u00A0', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { titleEl?.text()?.replace('\u00A0', ' ')?.trim().orEmpty() }
        val titleBgHex = titleEl?.let {
            val styles = parseStyleMap(it.attr("style"))
            normalizeCssColor(styles["background-color"] ?: styles["background"])
        }

        // 2. Determine canvas dimensions (last-wins CSS!)
        val timelineStyles = parseStyleMap(timelineEl.attr("style"))
        val scaleStyles = scaleEl?.let { parseStyleMap(it.attr("style")) }.orEmpty()

        val rawTimelineHeightEm = parseLengthEm(timelineStyles["height"])
        val rawScaleHeightEm = parseLengthEm(scaleStyles["height"])

        // 3. Parse Legend (flat sibling sequence)
        val legendItems = legendEl?.let { parseLegend(it, ctx) }.orEmpty()
        val legendColorToIndex = LinkedHashMap<String, Int>()
        legendItems.forEachIndexed { idx, item ->
            val hex = item.colorHex?.uppercase(Locale.US)
            if (!hex.isNullOrBlank() && hex !in legendColorToIndex) {
                legendColorToIndex[hex] = idx
            }
        }

        // 4. First pass on ticks and bars in raw `em` units to compute safe bounds if style height/width missing
        data class RawTick(val topEm: Float, val label: String, val isMajor: Boolean)
        val rawTicks = mutableListOf<RawTick>()
        if (scaleEl != null) {
            for (tickDiv in scaleEl.children()) {
                if (!tickDiv.tagName().equals("div", ignoreCase = true)) continue
                val st = parseStyleMap(tickDiv.attr("style"))
                val topEm = parseLengthEm(st["top"]) ?: continue
                val rawText = tickDiv.text().replace('\u00A0', ' ').trim()
                val isMajor = rawText.contains('—') || rawText.any { it.isLetterOrDigit() }
                val cleanLabel = rawText
                    .replace("—", "")
                    .replace("–", "")
                    .trim()
                rawTicks += RawTick(topEm = topEm, label = cleanLabel, isMajor = isMajor)
            }
        }

        data class RawBar(
            val topEm: Float,
            val heightEm: Float,
            val leftEm: Float,
            val widthEm: Float,
            val bgHex: String?,
            val borderHex: String?,
            val labelPlain: String,
            val labelSpans: List<WikiInlineSpan>
        )

        val rawBars = mutableListOf<RawBar>()
        val barElements = timelineEl.children().filter { it.hasClass("bar") }
        for (barEl in barElements) {
            val st = parseStyleMap(barEl.attr("style"))
            val topEm = parseLengthEm(st["margin-top"]) ?: parseLengthEm(st["top"]) ?: 0f
            val heightEm = (parseLengthEm(st["height"]) ?: 0f).coerceAtLeast(0f)
            val leftEm = parseLengthEm(st["margin-left"]) ?: parseLengthEm(st["left"]) ?: 0f
            val widthEm = (parseLengthEm(st["width"]) ?: 0f).coerceAtLeast(0f)
            val bgHex = normalizeCssColor(st["background-color"] ?: st["background"])
            val borderHex = normalizeCssColor(
                st["border-color"] ?: st["border"] ?: st["border-top"] ?: st["border-left"]
            )

            val contentNode: Element = barEl.selectFirst("> .nudge") ?: barEl
            val parsedSpans = ctx.trimLeadingTrailingBlankLines(
                ctx.parseInlineNodes(contentNode.childNodes())
            )
            val cleanedPlain = parsedSpans.joinToString("") { it.plainText() }
                .replace('\u00A0', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
            val finalSpans = if (cleanedPlain.isBlank()) emptyList() else parsedSpans

            rawBars += RawBar(
                topEm = topEm,
                heightEm = heightEm,
                leftEm = leftEm,
                widthEm = widthEm,
                bgHex = bgHex,
                borderHex = borderHex,
                labelPlain = cleanedPlain,
                labelSpans = finalSpans
            )
        }

        val maxBarBottom = rawBars.maxOfOrNull { it.topEm + it.heightEm } ?: 0f
        val maxTickTop = rawTicks.maxOfOrNull { it.topEm } ?: 0f
        val totalHeightEm = (rawTimelineHeightEm ?: rawScaleHeightEm ?: maxOf(maxBarBottom, maxTickTop, 10f))
            .coerceAtLeast(1f)

        val maxBarRight = rawBars.maxOfOrNull { it.leftEm + it.widthEm } ?: 0f
        val declaredWidthEm = parseLengthEm(timelineStyles["width"])
        val totalWidthEm = when {
            declaredWidthEm != null && declaredWidthEm > 0.5f -> maxOf(declaredWidthEm, maxBarRight)
            maxBarRight > 0.5f -> maxBarRight
            else -> 12f
        }.coerceAtLeast(1f)

        val ticks = rawTicks
            .map { t ->
                TimelineScaleTick(
                    positionFraction = (t.topEm / totalHeightEm).coerceIn(0f, 1f),
                    label = t.label,
                    isMajor = t.isMajor
                )
            }
            .sortedBy { it.positionFraction }

        val bars = rawBars.mapIndexedNotNull { idx, b ->
            val topFrac = (b.topEm / totalHeightEm).coerceIn(0f, 1f)
            val heightFrac = (b.heightEm / totalHeightEm).coerceIn(0f, 1f)
            val leftFrac = (b.leftEm / totalWidthEm).coerceIn(0f, 1f)
            val widthFrac = (b.widthEm / totalWidthEm).coerceIn(0f, 1f)

            // Skip completely empty invisible spacer bars (no text, no color, no border)
            if (b.labelPlain.isBlank() && b.bgHex == null && b.borderHex == null) {
                return@mapIndexedNotNull null
            }

            val isDivider = b.labelPlain.isBlank() &&
                widthFrac <= 0.025f &&
                heightFrac >= 0.85f

            val legendIdx = if (!isDivider && b.bgHex != null) {
                legendColorToIndex[b.bgHex.uppercase(Locale.US)] ?: -1
            } else {
                -1
            }

            TimelineBar(
                id = "bar_$idx",
                topFraction = topFrac,
                heightFraction = heightFrac,
                leftFraction = leftFrac,
                widthFraction = widthFrac,
                backgroundColorHex = b.bgHex,
                borderColorHex = b.borderHex,
                isDivider = isDivider,
                labelPlain = b.labelPlain,
                labelSpans = b.labelSpans,
                legendIndex = legendIdx
            )
        }

        if (bars.isEmpty() && ticks.isEmpty()) return null

        // 5. Parse non-empty Annotations
        val annotations = mutableListOf<TimelineAnnotation>()
        if (annotationsEl != null) {
            for (annotEl in annotationsEl.select("> .annot-bar, > div")) {
                val cleanText = annotEl.text().replace('\u00A0', ' ').trim()
                if (cleanText.isBlank()) continue
                val st = parseStyleMap(annotEl.attr("style"))
                val topEm = parseLengthEm(st["margin-top"]) ?: parseLengthEm(st["top"]) ?: continue
                val colorHex = normalizeCssColor(st["color"])
                val noteNode = annotEl.selectFirst(".annot-nudge") ?: annotEl
                val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(noteNode.childNodes()))
                val plain = spans.joinToString("") { it.plainText() }
                    .replace('\u00A0', ' ')
                    .replace(Regex("\\s+"), " ")
                    .trim()
                if (plain.isNotBlank()) {
                    annotations += TimelineAnnotation(
                        topFraction = (topEm / totalHeightEm).coerceIn(0f, 1f),
                        colorHex = colorHex,
                        spans = spans,
                        plainText = plain
                    )
                }
            }
        }

        // 6. Parse Caption
        val captionSpans = captionEl?.let {
            ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(it.childNodes()))
        }.orEmpty()

        return WikiBlock.GraphicalTimeline(
            titlePlain = titlePlain,
            titleSpans = titleSpans,
            titleBackgroundHex = titleBgHex,
            scaleHeightEm = totalHeightEm,
            timelineWidthEm = totalWidthEm,
            ticks = ticks,
            bars = bars,
            legendItems = legendItems,
            annotations = annotations,
            captionSpans = captionSpans
        )
    }

    private fun parseLegend(legendEl: Element, ctx: TemplateParseContext): List<TimelineLegendItem> {
        val result = mutableListOf<TimelineLegendItem>()
        var currentColor: String? = null
        val currentNodes = mutableListOf<Node>()

        fun flush() {
            if (currentColor == null && currentNodes.isEmpty()) return
            val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(currentNodes))
            val plain = spans.joinToString("") { it.plainText() }
                .replace('\u00A0', ' ')
                .replace('\u2003', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
            if (plain.isNotBlank()) {
                val targetPage = spans.firstNotNullOfOrNull { span ->
                    when (span) {
                        is WikiInlineSpan.Link ->
                            if (!span.isExternal && !span.isRedLink) span.targetPage.takeIf { it.isNotBlank() } else null
                        else -> null
                    }
                }
                result += TimelineLegendItem(
                    colorHex = currentColor,
                    labelPlain = plain,
                    spans = spans,
                    primaryTargetPage = targetPage
                )
            }
            currentColor = null
            currentNodes.clear()
        }

        for (node in legendEl.childNodes()) {
            when (node) {
                is Element -> {
                    val tag = node.tagName().lowercase(Locale.US)
                    if (tag == "div" && (node.hasClass("visualClear") || node.text().replace('\u00A0', ' ').isBlank())) {
                        flush()
                        continue
                    }
                    if (tag == "br") {
                        flush()
                        continue
                    }
                    if (tag == "span") {
                        val st = parseStyleMap(node.attr("style"))
                        val swatchColor = normalizeCssColor(st["background-color"] ?: st["background"])
                        val spanTextClean = node.text()
                            .replace('\u00A0', ' ')
                            .replace('\u2003', ' ')
                            .trim()
                        if (swatchColor != null && spanTextClean.isEmpty()) {
                            flush()
                            currentColor = swatchColor
                            continue
                        }
                    }
                    currentNodes += node
                }
                is TextNode -> {
                    val t = node.text().replace('\u00A0', ' ').replace('\u2003', ' ')
                    if (t.isNotBlank()) {
                        currentNodes += node
                    }
                }
            }
        }
        flush()
        return result
    }

    private fun findTimelineElement(root: Element): Element? =
        findElementByIdPrefix(root, "Timeline")

    private fun findScaleElement(root: Element): Element? =
        findElementByIdPrefix(root, "Scale")

    private fun findChildByIdPrefix(root: Element, prefix: String): Element? =
        root.children().firstOrNull { child ->
            val id = child.id()
            id.equals(prefix, ignoreCase = true) || id.startsWith("${prefix}_", ignoreCase = true)
        }

    private fun findElementByIdPrefix(root: Element, prefix: String): Element? {
        for (el in root.allElements) {
            if (el === root) continue
            val id = el.id()
            if (id.equals(prefix, ignoreCase = true) || id.startsWith("${prefix}_", ignoreCase = true)) {
                return el
            }
        }
        return null
    }

    /**
     * Last-wins CSS inline style parser.
     * Crucial for `Template:Graphical timeline`, which emits duplicate keys such as
     * `width:100%; height:100em; ... width:12em;` where the final `width:12em` overrides `100%`.
     */
    private fun parseStyleMap(style: String): Map<String, String> {
        if (style.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        style.split(';').forEach { decl ->
            val colon = decl.indexOf(':')
            if (colon <= 0) return@forEach
            val key = decl.substring(0, colon).trim().lowercase(Locale.US)
            val value = decl.substring(colon + 1)
                .replace("!important", "", ignoreCase = true)
                .trim()
            if (key.isNotEmpty() && value.isNotEmpty()) {
                map[key] = value
            }
        }
        return map
    }

    /**
     * Parses a CSS length in `em`/`rem` (or converts `px`/`pt` via 16px = 1em).
     * Returns null for `%` or non-numeric keywords like `auto`.
     */
    private fun parseLengthEm(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val match = NUMERIC_UNIT_REGEX.find(raw.trim()) ?: return null
        val number = match.groupValues[1].toFloatOrNull() ?: return null
        val unit = match.groupValues[2].lowercase(Locale.US)
        return when (unit) {
            "em", "rem", "" -> number
            "px" -> number / 16f
            "pt" -> number / 12f
            "%" -> null
            else -> null
        }
    }

    private fun normalizeCssColor(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val lower = raw.trim().lowercase(Locale.US)
        if (lower == "transparent" || lower == "none" || lower == "inherit" || lower == "initial") {
            return null
        }
        HEX_COLOR_REGEX.find(raw)?.let { m ->
            val digits = m.groupValues[1].uppercase(Locale.US)
            return when (digits.length) {
                3 -> "#${digits[0]}${digits[0]}${digits[1]}${digits[1]}${digits[2]}${digits[2]}"
                6 -> "#$digits"
                8 -> "#${digits.substring(0, 6)}"
                else -> null
            }
        }
        RGB_COLOR_REGEX.find(raw)?.let { m ->
            val r = m.groupValues[1].toIntOrNull()?.coerceIn(0, 255) ?: return null
            val g = m.groupValues[2].toIntOrNull()?.coerceIn(0, 255) ?: return null
            val b = m.groupValues[3].toIntOrNull()?.coerceIn(0, 255) ?: return null
            return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
        }
        // Check named color tokens inside shorthand properties like `1px solid black`
        for (token in lower.split(Regex("\\s+"))) {
            NAMED_COLORS[token]?.let { return it }
        }
        return null
    }

    private fun WikiInlineSpan.plainText(): String = when (this) {
        is WikiInlineSpan.Text -> text
        is WikiInlineSpan.Link -> text
        is WikiInlineSpan.Heimu -> text
        is WikiInlineSpan.FootnoteRef -> ""
        is WikiInlineSpan.Ruby -> base
        is WikiInlineSpan.SourceScope -> children.joinToString("") { it.plainText() }
        is WikiInlineSpan.SourceBadge -> label
        is WikiInlineSpan.KeyCap -> text
        is WikiInlineSpan.MathFormula -> displayText.ifBlank { latex }
        is WikiInlineSpan.Tooltip -> text
        is WikiInlineSpan.InlineImage -> alt
        else -> ""
    }
}
