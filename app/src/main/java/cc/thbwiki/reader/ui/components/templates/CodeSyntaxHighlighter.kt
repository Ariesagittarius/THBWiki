package cc.thbwiki.reader.ui.components.templates

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight

/**
 * Fast, single-pass language-aware syntax highlighter for article `<syntaxhighlight>` blocks
 * and documentation code snippets. Zero regex backtracking; pure Kotlin for JVM unit testing.
 */
object CodeSyntaxHighlighter {

    enum class LanguageFamily {
        PHP,
        LUA,
        WIKITEXT,
        HTML_XML,
        CSS,
        JS_TS,
        JSON,
        PYTHON,
        BASH,
        SQL,
        C_LIKE,
        PLAIN
    }

    private data class Palette(
        val keyword: Color,
        val tagOrType: Color,
        val string: Color,
        val comment: Color,
        val number: Color,
        val variable: Color,
        val function: Color,
        val attribute: Color,
        val punctuation: Color
    )

    private val LightPalette = Palette(
        keyword = Color(0xFF8839EF),
        tagOrType = Color(0xFFD20F39),
        string = Color(0xFF2E8540),
        comment = Color(0xFF7C7F93),
        number = Color(0xFFD9531E),
        variable = Color(0xFF0077AA),
        function = Color(0xFF1E66F5),
        attribute = Color(0xFFB36B00),
        punctuation = Color(0xFF6C6F85)
    )

    private val DarkPalette = Palette(
        keyword = Color(0xFFCBA6F7),
        tagOrType = Color(0xFFF38BA8),
        string = Color(0xFFA6E3A1),
        comment = Color(0xFF7F849C),
        number = Color(0xFFFAB387),
        variable = Color(0xFF89DCEB),
        function = Color(0xFF89B4FA),
        attribute = Color(0xFFF9E2AF),
        punctuation = Color(0xFF9399B2)
    )

    private val PHP_KEYWORDS = setOf(
        "abstract", "and", "array", "as", "break", "callable", "case", "catch", "class",
        "clone", "const", "continue", "declare", "default", "do", "echo", "else", "elseif",
        "empty", "enddeclare", "endfor", "endforeach", "endif", "endswitch", "endwhile",
        "enum", "extends", "final", "finally", "fn", "for", "foreach", "function", "global",
        "goto", "if", "implements", "include", "include_once", "instanceof", "interface",
        "isset", "list", "match", "namespace", "new", "or", "print", "private", "protected",
        "public", "readonly", "require", "require_once", "return", "static", "switch",
        "throw", "trait", "try", "unset", "use", "var", "while", "xor", "yield"
    )

    private val LUA_KEYWORDS = setOf(
        "and", "break", "do", "else", "elseif", "end", "false", "for", "function", "goto",
        "if", "in", "local", "nil", "not", "or", "repeat", "return", "then", "true", "until", "while"
    )

    private val JS_KEYWORDS = setOf(
        "async", "await", "break", "case", "catch", "class", "const", "continue", "debugger",
        "default", "delete", "do", "else", "enum", "export", "extends", "finally", "for",
        "from", "function", "get", "if", "implements", "import", "in", "instanceof", "interface",
        "let", "new", "of", "package", "private", "protected", "public", "readonly", "return",
        "set", "static", "super", "switch", "this", "throw", "try", "type", "typeof", "var",
        "void", "while", "with", "yield"
    )

    private val PYTHON_KEYWORDS = setOf(
        "and", "as", "assert", "async", "await", "break", "class", "continue", "def", "del",
        "elif", "else", "except", "finally", "for", "from", "global", "if", "import", "in",
        "is", "lambda", "nonlocal", "not", "or", "pass", "raise", "return", "try", "while",
        "with", "yield"
    )

    private val BASH_KEYWORDS = setOf(
        "case", "do", "done", "elif", "else", "esac", "export", "fi", "for", "function",
        "if", "in", "local", "readonly", "return", "select", "set", "then", "unset", "until", "while"
    )

    private val SQL_KEYWORDS = setOf(
        "select", "from", "where", "insert", "into", "values", "update", "set", "delete",
        "create", "table", "alter", "drop", "index", "join", "inner", "left", "right", "outer",
        "on", "as", "and", "or", "not", "in", "is", "null", "order", "by", "group", "having",
        "limit", "offset", "distinct", "union", "all", "case", "when", "then", "else", "end",
        "asc", "desc", "like", "between", "exists", "primary", "key", "foreign", "references"
    )

    private val C_LIKE_KEYWORDS = setOf(
        "abstract", "as", "auto", "bool", "break", "case", "catch", "char", "class", "companion",
        "const", "continue", "data", "default", "defer", "do", "double", "else", "enum", "explicit",
        "extern", "final", "finally", "float", "fn", "for", "fun", "func", "go", "goto", "if",
        "impl", "implements", "import", "in", "inline", "int", "interface", "internal", "is",
        "let", "long", "match", "mod", "mut", "namespace", "new", "object", "open", "operator",
        "override", "package", "private", "protected", "pub", "public", "return", "sealed",
        "short", "signed", "sizeof", "static", "struct", "super", "suspend", "switch", "template",
        "this", "throw", "trait", "try", "type", "typedef", "typename", "unsigned", "use", "using",
        "val", "var", "virtual", "void", "volatile", "when", "where", "while"
    )

    private val LITERAL_CONSTANTS = setOf("true", "false", "null", "nil", "none", "undefined", "nan", "infinity")

    fun resolveFamily(language: String): LanguageFamily {
        val norm = language.trim().lowercase()
        return when (norm) {
            "php", "php5", "php7", "php8", "phtml" -> LanguageFamily.PHP
            "lua", "scribunto" -> LanguageFamily.LUA
            "wikitext", "wiki", "mediawiki" -> LanguageFamily.WIKITEXT
            "html", "html5", "xml", "svg", "xhtml", "mathml" -> LanguageFamily.HTML_XML
            "css", "scss", "sass", "less" -> LanguageFamily.CSS
            "js", "javascript", "ts", "typescript", "jsx", "tsx", "ecmascript" -> LanguageFamily.JS_TS
            "json", "json5", "jsonc" -> LanguageFamily.JSON
            "py", "python", "python3" -> LanguageFamily.PYTHON
            "bash", "sh", "shell", "zsh", "console", "shell-session" -> LanguageFamily.BASH
            "sql", "mysql", "sqlite", "postgres", "postgresql" -> LanguageFamily.SQL
            "c", "cpp", "c++", "h", "hpp", "java", "kotlin", "kt", "csharp", "cs", "go", "golang", "rust", "rs", "swift", "dart" -> LanguageFamily.C_LIKE
            else -> LanguageFamily.PLAIN
        }
    }

    fun highlight(
        code: String,
        language: String,
        isDark: Boolean
    ): AnnotatedString {
        if (code.isEmpty()) return AnnotatedString("")
        val palette = if (isDark) DarkPalette else LightPalette
        var family = resolveFamily(language)
        if (family == LanguageFamily.PLAIN && (code.contains("{{") || code.contains("[["))) {
            family = LanguageFamily.WIKITEXT
        }
        if (family == LanguageFamily.PLAIN) {
            return AnnotatedString(code)
        }
        return buildAnnotatedString {
            append(code)
            when (family) {
                LanguageFamily.WIKITEXT -> highlightWikitext(code, palette)
                LanguageFamily.HTML_XML -> highlightHtmlXml(code, palette)
                LanguageFamily.CSS -> highlightCss(code, palette)
                LanguageFamily.JSON -> highlightJson(code, palette)
                else -> highlightCodeFamily(code, family, palette)
            }
        }
    }

    private fun AnnotatedString.Builder.highlightCodeFamily(
        code: String,
        family: LanguageFamily,
        p: Palette
    ) {
        val keywords = when (family) {
            LanguageFamily.PHP -> PHP_KEYWORDS
            LanguageFamily.LUA -> LUA_KEYWORDS
            LanguageFamily.JS_TS -> JS_KEYWORDS
            LanguageFamily.PYTHON -> PYTHON_KEYWORDS
            LanguageFamily.BASH -> BASH_KEYWORDS
            LanguageFamily.SQL -> SQL_KEYWORDS
            LanguageFamily.C_LIKE -> C_LIKE_KEYWORDS
            else -> emptySet()
        }
        val n = code.length
        var i = 0
        while (i < n) {
            val ch = code[i]
            // Line comments
            if (ch == '/' && i + 1 < n && code[i + 1] == '/' &&
                family in setOf(LanguageFamily.PHP, LanguageFamily.JS_TS, LanguageFamily.C_LIKE)
            ) {
                val end = code.indexOf('\n', i).let { if (it < 0) n else it }
                addStyle(SpanStyle(color = p.comment, fontStyle = FontStyle.Italic), i, end)
                i = end
                continue
            }
            // Block comments /* ... */
            if (ch == '/' && i + 1 < n && code[i + 1] == '*' &&
                family in setOf(LanguageFamily.PHP, LanguageFamily.JS_TS, LanguageFamily.C_LIKE, LanguageFamily.SQL)
            ) {
                val end = code.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }
                addStyle(SpanStyle(color = p.comment, fontStyle = FontStyle.Italic), i, end)
                i = end
                continue
            }
            // Hash comments (#)
            if (ch == '#' && family in setOf(LanguageFamily.PHP, LanguageFamily.PYTHON, LanguageFamily.BASH)) {
                val end = code.indexOf('\n', i).let { if (it < 0) n else it }
                addStyle(SpanStyle(color = p.comment, fontStyle = FontStyle.Italic), i, end)
                i = end
                continue
            }
            // Lua / SQL -- comments (including Lua --[[ ... ]])
            if (ch == '-' && i + 1 < n && code[i + 1] == '-' &&
                (family == LanguageFamily.LUA || family == LanguageFamily.SQL)
            ) {
                val end = if (family == LanguageFamily.LUA && i + 3 < n && code[i + 2] == '[' && code[i + 3] == '[') {
                    code.indexOf("]]", i + 4).let { if (it < 0) n else it + 2 }
                } else {
                    code.indexOf('\n', i).let { if (it < 0) n else it }
                }
                addStyle(SpanStyle(color = p.comment, fontStyle = FontStyle.Italic), i, end)
                i = end
                continue
            }
            // PHP tags <?php / ?>
            if (family == LanguageFamily.PHP && ch == '<' && code.startsWith("<?", i)) {
                val end = if (code.startsWith("<?php", i, ignoreCase = true)) i + 5 else i + 2
                addStyle(SpanStyle(color = p.tagOrType, fontWeight = FontWeight.SemiBold), i, end)
                i = end
                continue
            }
            if (family == LanguageFamily.PHP && ch == '?' && i + 1 < n && code[i + 1] == '>') {
                addStyle(SpanStyle(color = p.tagOrType, fontWeight = FontWeight.SemiBold), i, i + 2)
                i += 2
                continue
            }
            // Strings ('...', "...", `...`)
            if (ch == '\'' || ch == '"' || (ch == '`' && family in setOf(LanguageFamily.JS_TS, LanguageFamily.BASH))) {
                val end = scanQuotedString(code, i, ch)
                addStyle(SpanStyle(color = p.string), i, end)
                i = end
                continue
            }
            // Variables ($var in PHP/Bash)
            if (ch == '$' && (family == LanguageFamily.PHP || family == LanguageFamily.BASH)) {
                var j = i + 1
                if (j < n && code[j] == '{') {
                    val close = code.indexOf('}', j + 1)
                    j = if (close > 0) close + 1 else j + 1
                } else {
                    while (j < n && (code[j].isLetterOrDigit() || code[j] == '_')) j++
                }
                if (j > i + 1) {
                    addStyle(SpanStyle(color = p.variable), i, j)
                    i = j
                    continue
                }
            }
            // Numbers
            if (ch.isDigit() && (i == 0 || !code[i - 1].isLetterOrDigit() && code[i - 1] != '_')) {
                var j = i + 1
                if (ch == '0' && j < n && (code[j] == 'x' || code[j] == 'X')) {
                    j++
                    while (j < n && (code[j].isDigit() || code[j] in 'a'..'f' || code[j] in 'A'..'F' || code[j] == '_')) j++
                } else {
                    while (j < n && (code[j].isDigit() || code[j] == '.' || code[j] == '_')) j++
                }
                addStyle(SpanStyle(color = p.number), i, j)
                i = j
                continue
            }
            // Identifiers / keywords / functions
            if (ch.isLetter() || ch == '_') {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '_')) j++
                val word = code.substring(i, j)
                val lookup = if (family == LanguageFamily.SQL || family == LanguageFamily.PHP) word.lowercase() else word
                when {
                    lookup in keywords -> {
                        addStyle(SpanStyle(color = p.keyword, fontWeight = FontWeight.SemiBold), i, j)
                    }
                    word.lowercase() in LITERAL_CONSTANTS -> {
                        addStyle(SpanStyle(color = p.number, fontWeight = FontWeight.Medium), i, j)
                    }
                    isFollowedByOpenParen(code, j) -> {
                        addStyle(SpanStyle(color = p.function), i, j)
                    }
                    family == LanguageFamily.C_LIKE && word[0].isUpperCase() && word.any { it.isLowerCase() } -> {
                        addStyle(SpanStyle(color = p.tagOrType), i, j)
                    }
                }
                i = j
                continue
            }
            i++
        }
    }

    private fun AnnotatedString.Builder.highlightJson(code: String, p: Palette) {
        val n = code.length
        var i = 0
        while (i < n) {
            val ch = code[i]
            if (ch == '"') {
                val end = scanQuotedString(code, i, '"')
                var k = end
                while (k < n && code[k].isWhitespace()) k++
                val isKey = k < n && code[k] == ':'
                addStyle(SpanStyle(color = if (isKey) p.attribute else p.string), i, end)
                i = end
                continue
            }
            if (ch.isDigit() || (ch == '-' && i + 1 < n && code[i + 1].isDigit())) {
                var j = i + 1
                while (j < n && (code[j].isDigit() || code[j] in ".eE+-")) j++
                addStyle(SpanStyle(color = p.number), i, j)
                i = j
                continue
            }
            if (ch.isLetter()) {
                var j = i + 1
                while (j < n && code[j].isLetter()) j++
                val word = code.substring(i, j)
                if (word == "true" || word == "false" || word == "null") {
                    addStyle(SpanStyle(color = p.keyword, fontWeight = FontWeight.SemiBold), i, j)
                }
                i = j
                continue
            }
            i++
        }
    }

    private fun AnnotatedString.Builder.highlightHtmlXml(code: String, p: Palette) {
        val n = code.length
        var i = 0
        while (i < n) {
            if (code.startsWith("<!--", i)) {
                val end = code.indexOf("-->", i + 4).let { if (it < 0) n else it + 3 }
                addStyle(SpanStyle(color = p.comment, fontStyle = FontStyle.Italic), i, end)
                i = end
                continue
            }
            if (code[i] == '<') {
                var j = i + 1
                if (j < n && (code[j] == '/' || code[j] == '!')) j++
                val nameStart = j
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '-' || code[j] == ':')) j++
                if (j > nameStart) {
                    addStyle(SpanStyle(color = p.tagOrType, fontWeight = FontWeight.SemiBold), i, j)
                    // Scan attributes until '>'
                    while (j < n && code[j] != '>') {
                        when {
                            code[j] == '"' || code[j] == '\'' -> {
                                val strEnd = scanQuotedString(code, j, code[j])
                                addStyle(SpanStyle(color = p.string), j, strEnd)
                                j = strEnd
                            }
                            code[j].isLetter() -> {
                                val attrStart = j
                                while (j < n && (code[j].isLetterOrDigit() || code[j] == '-' || code[j] == ':')) j++
                                addStyle(SpanStyle(color = p.attribute), attrStart, j)
                            }
                            else -> j++
                        }
                    }
                    if (j < n && code[j] == '>') {
                        addStyle(SpanStyle(color = p.tagOrType), j, j + 1)
                        j++
                    }
                    i = j
                    continue
                }
            }
            i++
        }
    }

    private fun AnnotatedString.Builder.highlightCss(code: String, p: Palette) {
        val n = code.length
        var i = 0
        var insideBlock = false
        while (i < n) {
            val ch = code[i]
            if (ch == '/' && i + 1 < n && code[i + 1] == '*') {
                val end = code.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }
                addStyle(SpanStyle(color = p.comment, fontStyle = FontStyle.Italic), i, end)
                i = end
                continue
            }
            if (ch == '{') {
                insideBlock = true
                i++
                continue
            }
            if (ch == '}') {
                insideBlock = false
                i++
                continue
            }
            if (ch == '"' || ch == '\'') {
                val end = scanQuotedString(code, i, ch)
                addStyle(SpanStyle(color = p.string), i, end)
                i = end
                continue
            }
            if (ch == '@') {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '-')) j++
                addStyle(SpanStyle(color = p.keyword, fontWeight = FontWeight.SemiBold), i, j)
                i = j
                continue
            }
            if (ch == '#' && insideBlock) {
                var j = i + 1
                while (j < n && (code[j].isDigit() || code[j] in 'a'..'f' || code[j] in 'A'..'F')) j++
                if (j > i + 1) {
                    addStyle(SpanStyle(color = p.number), i, j)
                    i = j
                    continue
                }
            }
            if (!insideBlock && (ch == '.' || ch == '#')) {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '-' || code[j] == '_')) j++
                addStyle(SpanStyle(color = p.function, fontWeight = FontWeight.Medium), i, j)
                i = j
                continue
            }
            if (insideBlock && (ch.isLetter() || ch == '-')) {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '-')) j++
                var k = j
                while (k < n && code[k] == ' ') k++
                if (k < n && code[k] == ':') {
                    addStyle(SpanStyle(color = p.variable), i, j)
                }
                i = j
                continue
            }
            if (insideBlock && ch.isDigit()) {
                var j = i + 1
                while (j < n && (code[j].isDigit() || code[j] == '.' || code[j].isLetter() || code[j] == '%')) j++
                addStyle(SpanStyle(color = p.number), i, j)
                i = j
                continue
            }
            i++
        }
    }

    private fun AnnotatedString.Builder.highlightWikitext(code: String, p: Palette) {
        val n = code.length
        var i = 0
        while (i < n) {
            // Comments <!-- ... -->
            if (code.startsWith("<!--", i)) {
                val end = code.indexOf("-->", i + 4).let { if (it < 0) n else it + 3 }
                addStyle(SpanStyle(color = p.comment, fontStyle = FontStyle.Italic), i, end)
                i = end
                continue
            }
            // Template parameters {{{...}}}
            if (code.startsWith("{{{", i)) {
                val end = code.indexOf("}}}", i + 3).let { if (it < 0) i + 3 else it + 3 }
                addStyle(SpanStyle(color = p.variable, fontWeight = FontWeight.Medium), i, end)
                i = end
                continue
            }
            // Template / parser function open {{
            if (code.startsWith("{{", i)) {
                addStyle(SpanStyle(color = p.punctuation, fontWeight = FontWeight.SemiBold), i, i + 2)
                var j = i + 2
                while (j < n && code[j] == ' ') j++
                val nameStart = j
                val isFunc = j < n && code[j] == '#'
                while (j < n && code[j] !in "|}\n:") j++
                if (j > nameStart) {
                    val color = if (isFunc || (j < n && code[j] == ':')) p.keyword else p.function
                    addStyle(SpanStyle(color = color, fontWeight = FontWeight.SemiBold), nameStart, j)
                }
                i = j
                continue
            }
            if (code.startsWith("}}", i)) {
                addStyle(SpanStyle(color = p.punctuation, fontWeight = FontWeight.SemiBold), i, i + 2)
                i += 2
                continue
            }
            // Wiki links [[...]]
            if (code.startsWith("[[", i)) {
                val end = code.indexOf("]]", i + 2).let { if (it < 0) i + 2 else it + 2 }
                addStyle(SpanStyle(color = p.string), i, end)
                i = end
                continue
            }
            // HTML tags inside wikitext
            if (code[i] == '<') {
                val close = code.indexOf('>', i + 1)
                if (close > i + 1 && close - i < 80) {
                    addStyle(SpanStyle(color = p.tagOrType), i, close + 1)
                    i = close + 1
                    continue
                }
            }
            // Pipe separators
            if (code[i] == '|') {
                addStyle(SpanStyle(color = p.punctuation, fontWeight = FontWeight.SemiBold), i, i + 1)
                i++
                continue
            }
            i++
        }
    }

    private fun scanQuotedString(code: String, start: Int, quote: Char): Int {
        var i = start + 1
        val n = code.length
        while (i < n) {
            val ch = code[i]
            if (ch == '\\') {
                i += 2
                continue
            }
            if (ch == quote) return i + 1
            if (ch == '\n' && quote != '`') return i
            i++
        }
        return n
    }

    private fun isFollowedByOpenParen(code: String, pos: Int): Boolean {
        var j = pos
        val n = code.length
        while (j < n && code[j] == ' ') j++
        return j < n && code[j] == '('
    }
}
