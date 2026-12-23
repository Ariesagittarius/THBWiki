package cc.thbwiki.reader.data.parser.templates.style

import org.jsoup.nodes.Element

/**
 * Decoupled CSS / HTML inline color parser for THBWiki content.
 *
 * Supports:
 * - `style="color: ..."` (with optional `!important`) and legacy `<font color="...">`
 * - Hex formats `#RGB`, `#RRGGBB`, `#RRGGBBAA`
 * - Functional `rgb(r, g, b)` and `rgba(r, g, b, a)`
 * - Standard W3C CSS3 named colors (including `DarkGray`, `DimGray`, `Silver`, `Crimson`, etc.)
 */
object CssColorParser {

    private val styleColorRegex = Regex("""(?:^|;)\s*color\s*:\s*([^;]+)""", RegexOption.IGNORE_CASE)
    private val rgbRegex = Regex(
        """rgba?\(\s*(\d{1,3})\s*,\s*(\d{1,3})\s*,\s*(\d{1,3})(?:\s*,\s*([\d.]+))?\s*\)""",
        RegexOption.IGNORE_CASE
    )

    fun extractColorHex(el: Element): String? {
        val style = el.attr("style")
        if (style.isNotBlank()) {
            val match = styleColorRegex.find(style)
            if (match != null) {
                parseCssColor(match.groupValues[1])?.let { return it }
            }
        }
        val fontColor = el.attr("color")
        if (fontColor.isNotBlank()) {
            parseCssColor(fontColor)?.let { return it }
        }
        return null
    }

    fun parseCssColor(rawInput: String): String? {
        val raw = rawInput
            .replace("!important", "", ignoreCase = true)
            .trim()
            .lowercase()
        if (
            raw.isBlank() ||
            raw == "inherit" ||
            raw == "initial" ||
            raw == "unset" ||
            raw == "currentcolor" ||
            raw == "transparent"
        ) {
            return null
        }

        // 1. Hex (#RGB, #RRGGBB, #RRGGBBAA)
        if (raw.startsWith("#")) {
            val hex = raw.substring(1)
            return when (hex.length) {
                3 -> if (hex.all { it.isHexDigit() }) {
                    "#${hex[0]}${hex[0]}${hex[1]}${hex[1]}${hex[2]}${hex[2]}".uppercase()
                } else null
                6 -> if (hex.all { it.isHexDigit() }) "#${hex.uppercase()}" else null
                8 -> if (hex.all { it.isHexDigit() }) {
                    // Ignore fully transparent hex colors (`#RRGGBB00`) such as CSS gradient-clipped text
                    if (hex.substring(6, 8) == "00") null else "#${hex.substring(0, 6).uppercase()}"
                } else null
                else -> null
            }
        }

        // 2. rgb() / rgba()
        val rgbMatch = rgbRegex.matchEntire(raw)
        if (rgbMatch != null) {
            val alpha = rgbMatch.groupValues.getOrNull(4)?.takeIf { it.isNotBlank() }?.toFloatOrNull()
            if (alpha != null && alpha <= 0.01f) return null
            val r = rgbMatch.groupValues[1].toIntOrNull()?.coerceIn(0, 255) ?: return null
            val g = rgbMatch.groupValues[2].toIntOrNull()?.coerceIn(0, 255) ?: return null
            val b = rgbMatch.groupValues[3].toIntOrNull()?.coerceIn(0, 255) ?: return null
            return String.format("#%02X%02X%02X", r, g, b)
        }

        // 3. Standard W3C CSS3 named colors
        return CSS_NAMED_COLORS[raw]
    }

    private fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f'

    private val CSS_NAMED_COLORS: Map<String, String> = mapOf(
        "aliceblue" to "#F0F8FF",
        "antiquewhite" to "#FAEBD7",
        "aqua" to "#00FFFF",
        "aquamarine" to "#7FFFD4",
        "azure" to "#F0FFFF",
        "beige" to "#F5F5DC",
        "bisque" to "#FFE4C4",
        "black" to "#000000",
        "blanchedalmond" to "#FFEBCD",
        "blue" to "#1976D2",
        "blueviolet" to "#8A2BE2",
        "brown" to "#A52A2A",
        "burlywood" to "#DEB887",
        "cadetblue" to "#5F9EA0",
        "chartreuse" to "#7FFF00",
        "chocolate" to "#D2691E",
        "coral" to "#FF7F50",
        "cornflowerblue" to "#6495ED",
        "cornsilk" to "#FFF8DC",
        "crimson" to "#C93B52",
        "cyan" to "#00BCD4",
        "darkblue" to "#00008B",
        "darkcyan" to "#008B8B",
        "darkgoldenrod" to "#B8860B",
        "darkgray" to "#8C8C8C",
        "darkgrey" to "#8C8C8C",
        "darkgreen" to "#006400",
        "darkkhaki" to "#BDB76B",
        "darkmagenta" to "#8B008B",
        "darkolivegreen" to "#556B2F",
        "darkorange" to "#FF8C00",
        "darkorchid" to "#9932CC",
        "darkred" to "#8B0000",
        "darksalmon" to "#E9967A",
        "darkseagreen" to "#8FBC8F",
        "darkslateblue" to "#483D8B",
        "darkslategray" to "#2F4F4F",
        "darkslategrey" to "#2F4F4F",
        "darkturquoise" to "#00CED1",
        "darkviolet" to "#9400D3",
        "deeppink" to "#FF1493",
        "deepskyblue" to "#00BFFF",
        "dimgray" to "#696969",
        "dimgrey" to "#696969",
        "dodgerblue" to "#1E90FF",
        "firebrick" to "#B22222",
        "floralwhite" to "#FFFAF0",
        "forestgreen" to "#228B22",
        "fuchsia" to "#FF00FF",
        "gainsboro" to "#DCDCDC",
        "ghostwhite" to "#F8F8FF",
        "gold" to "#D4A017",
        "goldenrod" to "#DAA520",
        "gray" to "#757575",
        "grey" to "#757575",
        "green" to "#2E7D32",
        "greenyellow" to "#ADFF2F",
        "honeydew" to "#F0FFF0",
        "hotpink" to "#FF69B4",
        "indianred" to "#CD5C5C",
        "indigo" to "#4B0082",
        "ivory" to "#FFFFF0",
        "khaki" to "#F0E68C",
        "lavender" to "#E6E6FA",
        "lavenderblush" to "#FFF0F5",
        "lawngreen" to "#7CFC00",
        "lemonchiffon" to "#FFFACD",
        "lightblue" to "#ADD8E6",
        "lightcoral" to "#F08080",
        "lightcyan" to "#E0FFFF",
        "lightgoldenrodyellow" to "#FAFAD2",
        "lightgray" to "#A8A8A8",
        "lightgrey" to "#A8A8A8",
        "lightgreen" to "#90EE90",
        "lightpink" to "#FFB6C1",
        "lightsalmon" to "#FFA07A",
        "lightseagreen" to "#20B2AA",
        "lightskyblue" to "#87CEFA",
        "lightslategray" to "#778899",
        "lightslategrey" to "#778899",
        "lightsteelblue" to "#B0C4DE",
        "lightyellow" to "#FFFFE0",
        "lime" to "#00FF00",
        "limegreen" to "#32CD32",
        "linen" to "#FAF0E6",
        "magenta" to "#FF00FF",
        "maroon" to "#800000",
        "mediumaquamarine" to "#66CDAA",
        "mediumblue" to "#0000CD",
        "mediumorchid" to "#BA55D3",
        "mediumpurple" to "#9370DB",
        "mediumseagreen" to "#3CB371",
        "mediumslateblue" to "#7B68EE",
        "mediumspringgreen" to "#00FA9A",
        "mediumturquoise" to "#48D1CC",
        "mediumvioletred" to "#C71585",
        "midnightblue" to "#191970",
        "mintcream" to "#F5FFFA",
        "mistyrose" to "#FFE4E1",
        "moccasin" to "#FFE4B5",
        "navajowhite" to "#FFDEAD",
        "navy" to "#000080",
        "oldlace" to "#FDF5E6",
        "olive" to "#808000",
        "olivedrab" to "#6B8E23",
        "orange" to "#E65100",
        "orangered" to "#FF4500",
        "orchid" to "#DA70D6",
        "palegoldenrod" to "#EEE8AA",
        "palegreen" to "#98FB98",
        "paleturquoise" to "#AFEEEE",
        "palevioletred" to "#DB7093",
        "papayawhip" to "#FFEFD5",
        "peachpuff" to "#FFDAB9",
        "peru" to "#CD853F",
        "pink" to "#E91E63",
        "plum" to "#DDA0DD",
        "powderblue" to "#B0E0E6",
        "purple" to "#6A1B9A",
        "rebeccapurple" to "#663399",
        "red" to "#D32F2F",
        "rosybrown" to "#BC8F8F",
        "royalblue" to "#4169E1",
        "saddlebrown" to "#8B4513",
        "salmon" to "#FA8072",
        "sandybrown" to "#F4A460",
        "seagreen" to "#2E8B57",
        "seashell" to "#FFF5EE",
        "sienna" to "#A0522D",
        "silver" to "#9E9E9E",
        "skyblue" to "#87CEEB",
        "slateblue" to "#6A5ACD",
        "slategray" to "#708090",
        "slategrey" to "#708090",
        "snow" to "#FFFAFA",
        "springgreen" to "#00FF7F",
        "steelblue" to "#4682B4",
        "tan" to "#D2B48C",
        "teal" to "#008080",
        "thistle" to "#D8BFD8",
        "tomato" to "#FF6347",
        "turquoise" to "#40E0D0",
        "violet" to "#EE82EE",
        "wheat" to "#F5DEB3",
        "white" to "#FFFFFF",
        "whitesmoke" to "#F5F5F5",
        "yellow" to "#FBC02D",
        "yellowgreen" to "#9ACD32"
    )
}
