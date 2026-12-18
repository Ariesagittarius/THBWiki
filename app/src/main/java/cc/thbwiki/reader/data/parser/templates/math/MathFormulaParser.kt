package cc.thbwiki.reader.data.parser.templates.math

import cc.thbwiki.reader.data.model.WikiInlineSpan
import org.jsoup.nodes.Element

/**
 * Decoupled parser & lightweight Unicode formatter for THBWiki SimpleMathJax (`<math>` / `.smj-container`)
 * inline formulas, stripping `[math]\displaystyle{ ... }[/math]` wrappers into clean readable math.
 */
object MathFormulaParser {

    private val SUPERSCRIPT_MAP = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
        '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
        '+' to '⁺', '-' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾',
        'n' to 'ⁿ', 'i' to 'ⁱ'
    )

    private val SUBSCRIPT_MAP = mapOf(
        '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
        '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
        '+' to '₊', '-' to '₋', '=' to '₌', '(' to '₍', ')' to '₎',
        'i' to 'ᵢ', 'j' to 'ⱼ', 'n' to 'ₙ', 'k' to 'ₖ', 'x' to 'ₓ'
    )

    private val SYMBOL_REPLACEMENTS: List<Pair<Regex, String>> = listOf(
        Regex("""\\times\b""") to "×",
        Regex("""\\cdot\b""") to "·",
        Regex("""\\div\b""") to "÷",
        Regex("""\\pm\b""") to "±",
        Regex("""\\mp\b""") to "∓",
        Regex("""\\leq?\b""") to "≤",
        Regex("""\\geq?\b""") to "≥",
        Regex("""\\neq?\b""") to "≠",
        Regex("""\\approx\b""") to "≈",
        Regex("""\\equiv\b""") to "≡",
        Regex("""\\sim\b""") to "∼",
        Regex("""\\infty\b""") to "∞",
        Regex("""\\to\b|\\rightarrow\b""") to "→",
        Regex("""\\leftarrow\b""") to "←",
        Regex("""\\Rightarrow\b""") to "⇒",
        Regex("""\\Leftrightarrow\b""") to "⇔",
        Regex("""\\sum\b""") to "∑",
        Regex("""\\prod\b""") to "∏",
        Regex("""\\int\b""") to "∫",
        Regex("""\\partial\b""") to "∂",
        Regex("""\\nabla\b""") to "∇",
        Regex("""\\forall\b""") to "∀",
        Regex("""\\exists\b""") to "∃",
        Regex("""\\in\b""") to "∈",
        Regex("""\\notin\b""") to "∉",
        Regex("""\\subset\b""") to "⊂",
        Regex("""\\subseteq\b""") to "⊆",
        Regex("""\\cup\b""") to "∪",
        Regex("""\\cap\b""") to "∩",
        Regex("""\\alpha\b""") to "α",
        Regex("""\\beta\b""") to "β",
        Regex("""\\gamma\b""") to "γ",
        Regex("""\\delta\b""") to "δ",
        Regex("""\\epsilon\b|\\varepsilon\b""") to "ε",
        Regex("""\\theta\b""") to "θ",
        Regex("""\\lambda\b""") to "λ",
        Regex("""\\mu\b""") to "μ",
        Regex("""\\pi\b""") to "π",
        Regex("""\\rho\b""") to "ρ",
        Regex("""\\sigma\b""") to "σ",
        Regex("""\\tau\b""") to "τ",
        Regex("""\\phi\b|\\varphi\b""") to "φ",
        Regex("""\\omega\b""") to "ω",
        Regex("""\\Delta\b""") to "Δ",
        Regex("""\\Sigma\b""") to "Σ",
        Regex("""\\Omega\b""") to "Ω",
        Regex("""\\Pi\b""") to "Π",
        Regex("""\\ldots\b|\\dots\b""") to "…",
        Regex("""\\cdots\b""") to "⋯",
        Regex("""\\left|\\right""") to "",
        Regex("""\\,|\\;|\\:|\\!|\\quad|\\qquad""") to " "
    )

    fun parse(el: Element): WikiInlineSpan.MathFormula? {
        val raw = el.text().trim()
        if (raw.isBlank()) return null
        val latex = extractLatex(raw)
        if (latex.isBlank()) return null
        return WikiInlineSpan.MathFormula(
            latex = latex,
            displayText = formatUnicode(latex)
        )
    }

    fun extractLatex(raw: String): String {
        var s = raw.trim()
        if (s.startsWith("[math]") && s.endsWith("[/math]")) {
            s = s.removePrefix("[math]").removeSuffix("[/math]").trim()
        }
        val dispPrefix = "\\displaystyle"
        if (s.startsWith(dispPrefix)) {
            s = s.removePrefix(dispPrefix).trim()
            if (s.startsWith("{") && s.endsWith("}")) {
                s = s.substring(1, s.length - 1).trim()
            }
        }
        return s
    }

    fun formatUnicode(latex: String): String {
        var s = latex

        // \frac{a}{b} -> (a)/(b) or a/b for simple tokens
        val fracRegex = Regex("""\\frac\{([^{}]+)\}\{([^{}]+)\}""")
        repeat(3) {
            s = fracRegex.replace(s) { m ->
                val num = m.groupValues[1].trim()
                val den = m.groupValues[2].trim()
                val numPart = if (num.length <= 2 && !num.contains(' ')) num else "($num)"
                val denPart = if (den.length <= 2 && !den.contains(' ')) den else "($den)"
                "$numPart/$denPart"
            }
        }

        // \sqrt{x} -> √(x)
        val sqrtRegex = Regex("""\\sqrt\{([^{}]+)\}""")
        s = sqrtRegex.replace(s) { m ->
            val inner = m.groupValues[1].trim()
            if (inner.length <= 2 && !inner.contains(' ')) "√$inner" else "√($inner)"
        }

        // \text{...}, \mathrm{...}, \mathbf{...}
        s = Regex("""\\(?:text|mathrm|mathbf|mathit|operatorname)\{([^{}]*)\}""").replace(s) { it.groupValues[1] }

        // Apply LaTeX symbol replacements
        for ((regex, replacement) in SYMBOL_REPLACEMENTS) {
            s = regex.replace(s, replacement)
        }

        // Superscripts: ^{abc} or ^2
        s = Regex("""\^\{([^{}]+)\}""").replace(s) { m ->
            val content = m.groupValues[1]
            if (content.all { it in SUPERSCRIPT_MAP }) {
                content.map { SUPERSCRIPT_MAP[it]!! }.joinToString("")
            } else {
                "^($content)"
            }
        }
        s = Regex("""\^([0-9ni+\-])""").replace(s) { m ->
            SUPERSCRIPT_MAP[m.groupValues[1][0]]?.toString() ?: m.value
        }

        // Subscripts: _{abc} or _2
        s = Regex("""_\{([^{}]+)\}""").replace(s) { m ->
            val content = m.groupValues[1]
            if (content.all { it in SUBSCRIPT_MAP }) {
                content.map { SUBSCRIPT_MAP[it]!! }.joinToString("")
            } else {
                "_($content)"
            }
        }
        s = Regex("""_([0-9ijnkx+\-])""").replace(s) { m ->
            SUBSCRIPT_MAP[m.groupValues[1][0]]?.toString() ?: m.value
        }

        // Clean leftover grouping braces & collapse spaces
        s = s.replace("{", "").replace("}", "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return s.ifBlank { latex }
    }
}
