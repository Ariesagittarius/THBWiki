package cc.thbwiki.reader.data.parser.templates.style

import org.jsoup.nodes.Element

/**
 * Compact, immutable representation of standard inline CSS text properties extracted
 * from a single HTML element (`style="..."` + legacy `color`/`align` attributes).
 */
data class ParsedInlineCss(
    val colorHex: String? = null,
    val backgroundColorHex: String? = null,
    val fontScale: Float? = null,
    val bold: Boolean? = null,
    val italic: Boolean? = null,
    val underline: Boolean? = null,
    val strikethrough: Boolean? = null,
    val shadowColorHex: String? = null,
    val shadowBlurDp: Float = 0f,
    val textAlign: String? = null
) {
    val isEmpty: Boolean
        get() = colorHex == null &&
            backgroundColorHex == null &&
            fontScale == null &&
            bold == null &&
            italic == null &&
            underline == null &&
            strikethrough == null &&
            shadowColorHex == null &&
            textAlign == null

    companion object {
        val EMPTY = ParsedInlineCss()
    }
}

/**
 * Decoupled, lightweight parser for a standard, safe subset of inline CSS text styles:
 * `color`, `background-color`, `font-size`, `font-weight`, `font-style`,
 * `text-decoration`, `text-shadow`, and `text-align`.
 *
 * Designed for zero-WebView Jetpack Compose rendering with clamped ranges so unusual
 * wiki markup never breaks mobile typography or layout performance.
 */
object CssInlineStyleParser {

    private const val MIN_FONT_SCALE = 0.68f
    private const val MAX_FONT_SCALE = 2.15f
    private const val BASE_FONT_PX = 16f
    private const val BASE_FONT_PT = 12f

    private val rgbFuncRegex = Regex("""rgba?\([^)]*\)""", RegexOption.IGNORE_CASE)
    private val lengthTokenRegex = Regex("""^(-?\d+(?:\.\d+)?)(px|em|rem|pt|%)?$""", RegexOption.IGNORE_CASE)

    fun parse(el: Element): ParsedInlineCss {
        val rawStyle = el.attr("style")
        val legacyColor = el.attr("color")
        val legacyAlign = el.attr("align")
        if (rawStyle.isBlank() && legacyColor.isBlank() && legacyAlign.isBlank()) {
            return ParsedInlineCss.EMPTY
        }

        var colorHex: String? = null
        var backgroundColorHex: String? = null
        var fontScale: Float? = null
        var bold: Boolean? = null
        var italic: Boolean? = null
        var underline: Boolean? = null
        var strikethrough: Boolean? = null
        var shadowColorHex: String? = null
        var shadowBlurDp = 0f
        var textAlign: String? = null

        if (rawStyle.isNotBlank()) {
            for (decl in rawStyle.split(';')) {
                val colon = decl.indexOf(':')
                if (colon <= 0) continue
                val prop = decl.substring(0, colon).trim().lowercase()
                val rawVal = decl.substring(colon + 1)
                    .replace("!important", "", ignoreCase = true)
                    .trim()
                if (rawVal.isEmpty()) continue

                when (prop) {
                    "color" -> {
                        CssColorParser.parseCssColor(rawVal)?.let { colorHex = it }
                    }
                    "background-color", "background" -> {
                        // Only accept clean solid colors; skip gradients/images/shorthands.
                        if (!rawVal.contains("(") || rawVal.startsWith("rgb", ignoreCase = true)) {
                            val token = rawVal.split(Regex("\\s+")).firstOrNull().orEmpty()
                            val candidate = if (rawVal.startsWith("rgb", ignoreCase = true)) rawVal else token
                            CssColorParser.parseCssColor(candidate)?.let { backgroundColorHex = it }
                        }
                    }
                    "font-size" -> {
                        parseFontScale(rawVal)?.let { fontScale = it }
                    }
                    "font-weight" -> {
                        val lower = rawVal.lowercase()
                        when {
                            lower == "bold" || lower == "bolder" -> bold = true
                            lower == "normal" || lower == "lighter" -> bold = false
                            else -> lower.toIntOrNull()?.let { w -> bold = w >= 600 }
                        }
                    }
                    "font-style" -> {
                        val lower = rawVal.lowercase()
                        when (lower) {
                            "italic", "oblique" -> italic = true
                            "normal" -> italic = false
                        }
                    }
                    "text-decoration", "text-decoration-line" -> {
                        val lower = rawVal.lowercase()
                        if ("underline" in lower) underline = true
                        if ("line-through" in lower) strikethrough = true
                        if (lower == "none") {
                            underline = false
                            strikethrough = false
                        }
                    }
                    "text-shadow" -> {
                        val parsedShadow = parseTextShadow(rawVal)
                        if (parsedShadow != null) {
                            shadowColorHex = parsedShadow.first
                            shadowBlurDp = parsedShadow.second
                        }
                    }
                    "text-align" -> {
                        when (rawVal.lowercase()) {
                            "center" -> textAlign = "center"
                            "right", "end" -> textAlign = "end"
                            "left", "start" -> textAlign = "start"
                        }
                    }
                }
            }
        }

        if (colorHex == null && legacyColor.isNotBlank()) {
            colorHex = CssColorParser.parseCssColor(legacyColor)
        }
        if (textAlign == null && legacyAlign.isNotBlank()) {
            when (legacyAlign.trim().lowercase()) {
                "center" -> textAlign = "center"
                "right" -> textAlign = "end"
                "left" -> textAlign = "start"
            }
        }

        val result = ParsedInlineCss(
            colorHex = colorHex,
            backgroundColorHex = backgroundColorHex,
            fontScale = fontScale,
            bold = bold,
            italic = italic,
            underline = underline,
            strikethrough = strikethrough,
            shadowColorHex = shadowColorHex,
            shadowBlurDp = shadowBlurDp,
            textAlign = textAlign
        )
        return if (result.isEmpty) ParsedInlineCss.EMPTY else result
    }

    /**
     * Parses CSS `font-size` into a relative multiplier clamped to [MIN_FONT_SCALE]..[MAX_FONT_SCALE].
     * Returns null for default/neutral sizes (~1.0x) to avoid redundant style overrides.
     */
    fun parseFontScale(raw: String): Float? {
        val v = raw.trim().lowercase()
        val scale = when (v) {
            "xx-small" -> 0.70f
            "x-small" -> 0.78f
            "small", "smaller" -> 0.86f
            "medium", "inherit", "initial", "unset" -> return null
            "large", "larger" -> 1.18f
            "x-large" -> 1.42f
            "xx-large" -> 1.75f
            else -> {
                val m = lengthTokenRegex.matchEntire(v) ?: return null
                val num = m.groupValues[1].toFloatOrNull() ?: return null
                if (num <= 0f) return null
                when (m.groupValues[2].lowercase()) {
                    "px" -> num / BASE_FONT_PX
                    "pt" -> num / BASE_FONT_PT
                    "em", "rem" -> num
                    "%" -> num / 100f
                    else -> return null
                }
            }
        }
        val clamped = scale.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE)
        return if (kotlin.math.abs(clamped - 1f) < 0.04f) null else clamped
    }

    /**
     * Parses CSS `text-shadow` (taking the primary layer if comma-separated) into `(colorHex, blurDp)`.
     * Supports both `<x> <y> [blur] [color]` and `[color] <x> <y> [blur]`.
     */
    fun parseTextShadow(raw: String): Pair<String, Float>? {
        val cleaned = raw.trim()
        if (cleaned.isEmpty() || cleaned.equals("none", ignoreCase = true)) return null

        // Split top-level commas (outside parentheses such as rgb(...))
        val firstLayer = splitTopLevelCommas(cleaned).firstOrNull()?.trim().orEmpty()
        if (firstLayer.isEmpty()) return null

        var colorHex: String? = null
        var remaining = firstLayer

        // 1. Extract functional rgb()/rgba(...) color if present
        val rgbMatch = rgbFuncRegex.find(remaining)
        if (rgbMatch != null) {
            colorHex = CssColorParser.parseCssColor(rgbMatch.value)
            remaining = remaining.removeRange(rgbMatch.range).trim()
        }

        val lengths = mutableListOf<Float>()
        for (token in remaining.split(Regex("\\s+"))) {
            if (token.isEmpty()) continue
            val lm = lengthTokenRegex.matchEntire(token)
            if (lm != null) {
                val num = lm.groupValues[1].toFloatOrNull() ?: continue
                val dp = when (lm.groupValues[2].lowercase()) {
                    "em", "rem" -> num * BASE_FONT_PX
                    "pt" -> num * (4f / 3f)
                    "px", "" -> num
                    else -> continue
                }
                lengths += dp
            } else if (colorHex == null) {
                CssColorParser.parseCssColor(token)?.let { colorHex = it }
            }
        }

        val resolvedColor = colorHex ?: return null
        val rawBlur = lengths.getOrNull(2) ?: 4f
        val clampedBlur = rawBlur.coerceIn(1.5f, 14f)
        return resolvedColor to clampedBlur
    }

    private fun splitTopLevelCommas(input: String): List<String> {
        val parts = mutableListOf<String>()
        var depth = 0
        var start = 0
        for (i in input.indices) {
            when (input[i]) {
                '(' -> depth++
                ')' -> if (depth > 0) depth--
                ',' -> if (depth == 0) {
                    parts += input.substring(start, i)
                    start = i + 1
                }
            }
        }
        parts += input.substring(start)
        return parts
    }
}
