package cc.thbwiki.reader.data.lua.ast

enum class LuaTokenType {
    // Keywords (Lua 5.1)
    KW_AND, KW_BREAK, KW_DO, KW_ELSE, KW_ELSEIF, KW_END,
    KW_FALSE, KW_FOR, KW_FUNCTION, KW_IF, KW_IN, KW_LOCAL,
    KW_NIL, KW_NOT, KW_OR, KW_REPEAT, KW_RETURN, KW_THEN,
    KW_TRUE, KW_UNTIL, KW_WHILE,

    // Literals & Identifiers
    IDENT,
    NUMBER,
    STRING,

    // Operators
    PLUS,       // +
    MINUS,      // -
    STAR,       // *
    SLASH,      // /
    PERCENT,    // %
    CARET,      // ^
    HASH,       // #
    EQ,         // ==
    NEQ,        // ~=
    LTE,        // <=
    GTE,        // >=
    LT,         // <
    GT,         // >
    ASSIGN,     // =
    DOT,        // .
    CONCAT,     // ..
    VARARG,     // ...

    // Delimiters
    LPAREN,     // (
    RPAREN,     // )
    LBRACE,     // {
    RBRACE,     // }
    LBRACKET,   // [
    RBRACKET,   // ]
    SEMICOLON,  // ;
    COLON,      // :
    COMMA,      // ,

    // Trivia (emitted when includeTrivia = true, skipped by parser)
    COMMENT,
    UNKNOWN,
    EOF
}

data class LuaToken(
    val type: LuaTokenType,
    val text: String,
    val startOffset: Int,
    val endOffset: Int,
    val line: Int,
    val column: Int,
    val stringValue: String? = null
)

/**
 * Pure Kotlin Lua 5.1 (MediaWiki Scribunto) lexer.
 * Supports short/long strings (`'...'`, `"..."`, `[[...]]`, `[=[...]=]`),
 * single-line and multi-line comments (`--`, `--[=[...]=]`), hex/float numbers,
 * and UTF-8 identifiers.
 */
object LuaLexer {

    private val KEYWORDS: Map<String, LuaTokenType> = mapOf(
        "and" to LuaTokenType.KW_AND,
        "break" to LuaTokenType.KW_BREAK,
        "do" to LuaTokenType.KW_DO,
        "else" to LuaTokenType.KW_ELSE,
        "elseif" to LuaTokenType.KW_ELSEIF,
        "end" to LuaTokenType.KW_END,
        "false" to LuaTokenType.KW_FALSE,
        "for" to LuaTokenType.KW_FOR,
        "function" to LuaTokenType.KW_FUNCTION,
        "if" to LuaTokenType.KW_IF,
        "in" to LuaTokenType.KW_IN,
        "local" to LuaTokenType.KW_LOCAL,
        "nil" to LuaTokenType.KW_NIL,
        "not" to LuaTokenType.KW_NOT,
        "or" to LuaTokenType.KW_OR,
        "repeat" to LuaTokenType.KW_REPEAT,
        "return" to LuaTokenType.KW_RETURN,
        "then" to LuaTokenType.KW_THEN,
        "true" to LuaTokenType.KW_TRUE,
        "until" to LuaTokenType.KW_UNTIL,
        "while" to LuaTokenType.KW_WHILE
    )

    data class LexResult(
        val tokens: List<LuaToken>,
        val errors: List<LuaSyntaxError>
    )

    fun tokenize(source: String, includeComments: Boolean = false): LexResult {
        val tokens = ArrayList<LuaToken>((source.length / 4).coerceAtLeast(16))
        val errors = ArrayList<LuaSyntaxError>()
        val len = source.length
        var i = 0
        var line = 1
        var col = 1

        fun advance(): Char {
            val ch = source[i++]
            if (ch == '\n') {
                line++
                col = 1
            } else {
                col++
            }
            return ch
        }

        fun peek(offset: Int = 0): Char =
            if (i + offset < len) source[i + offset] else '\u0000'

        fun matchLongBracketLevel(): Int {
            if (peek(0) != '[') return -1
            var eqCount = 0
            while (peek(1 + eqCount) == '=') eqCount++
            return if (peek(1 + eqCount) == '[') eqCount else -1
        }

        fun readLongBracket(level: Int, startOff: Int, startLine: Int, startCol: Int, isComment: Boolean): String {
            // Consume opening `[` + `=`*level + `[`
            repeat(level + 2) { advance() }
            val bodyStart = i
            // Lua 5.1 strips an immediately following newline inside long strings
            val sb = StringBuilder()
            if (!isComment && peek() == '\r') {
                advance()
                if (peek() == '\n') advance()
            } else if (!isComment && peek() == '\n') {
                advance()
            }
            while (i < len) {
                if (peek() == ']') {
                    var eq = 0
                    while (peek(1 + eq) == '=') eq++
                    if (eq == level && peek(1 + eq) == ']') {
                        repeat(level + 2) { advance() }
                        return sb.toString()
                    }
                }
                sb.append(advance())
            }
            errors.add(
                LuaSyntaxError(
                    message = if (isComment) "未闭合的长注释" else "未闭合的长字符串",
                    startOffset = startOff,
                    endOffset = i.coerceAtLeast(startOff + 1).coerceAtMost(len),
                    line = startLine,
                    column = startCol
                )
            )
            return if (bodyStart <= len) sb.toString() else ""
        }

        fun readShortString(quote: Char, startOff: Int, startLine: Int, startCol: Int): String {
            advance() // opening quote
            val sb = StringBuilder()
            while (i < len) {
                val ch = peek()
                if (ch == quote) {
                    advance()
                    return sb.toString()
                }
                if (ch == '\n' || ch == '\r') {
                    errors.add(
                        LuaSyntaxError(
                            message = "未闭合的字符串字面量",
                            startOffset = startOff,
                            endOffset = i.coerceAtLeast(startOff + 1),
                            line = startLine,
                            column = startCol
                        )
                    )
                    return sb.toString()
                }
                if (ch == '\\') {
                    advance()
                    if (i < len) {
                        val esc = advance()
                        when (esc) {
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            '\\' -> sb.append('\\')
                            '\'' -> sb.append('\'')
                            '"' -> sb.append('"')
                            '\n' -> sb.append('\n')
                            else -> sb.append(esc)
                        }
                    }
                } else {
                    sb.append(advance())
                }
            }
            errors.add(
                LuaSyntaxError(
                    message = "未闭合的字符串字面量",
                    startOffset = startOff,
                    endOffset = i.coerceAtLeast(startOff + 1),
                    line = startLine,
                    column = startCol
                )
            )
            return sb.toString()
        }

        while (i < len) {
            val ch = peek()
            if (ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n' || ch == '\u000C') {
                advance()
                continue
            }

            val startOff = i
            val startLine = line
            val startCol = col

            // Comment: -- or --[=[...]=]
            if (ch == '-' && peek(1) == '-') {
                advance()
                advance()
                val level = matchLongBracketLevel()
                if (level >= 0) {
                    readLongBracket(level, startOff, startLine, startCol, isComment = true)
                } else {
                    while (i < len && peek() != '\n') advance()
                }
                if (includeComments) {
                    tokens.add(
                        LuaToken(
                            type = LuaTokenType.COMMENT,
                            text = source.substring(startOff, i),
                            startOffset = startOff,
                            endOffset = i,
                            line = startLine,
                            column = startCol
                        )
                    )
                }
                continue
            }

            // Long string: [[...]] or [=[...]=]
            if (ch == '[') {
                val level = matchLongBracketLevel()
                if (level >= 0) {
                    val value = readLongBracket(level, startOff, startLine, startCol, isComment = false)
                    tokens.add(
                        LuaToken(
                            type = LuaTokenType.STRING,
                            text = source.substring(startOff, i),
                            startOffset = startOff,
                            endOffset = i,
                            line = startLine,
                            column = startCol,
                            stringValue = value
                        )
                    )
                    continue
                }
            }

            // Short string
            if (ch == '\'' || ch == '"') {
                val value = readShortString(ch, startOff, startLine, startCol)
                tokens.add(
                    LuaToken(
                        type = LuaTokenType.STRING,
                        text = source.substring(startOff, i),
                        startOffset = startOff,
                        endOffset = i,
                        line = startLine,
                        column = startCol,
                        stringValue = value
                    )
                )
                continue
            }

            // Number: 0x..., 123, 12.34, .5, 1e-3
            if (ch.isDigit() || (ch == '.' && peek(1).isDigit())) {
                if (ch == '0' && (peek(1) == 'x' || peek(1) == 'X')) {
                    advance()
                    advance()
                    while (i < len && isHexDigit(peek())) advance()
                } else {
                    while (i < len && peek().isDigit()) advance()
                    if (peek() == '.' && peek(1) != '.') {
                        advance()
                        while (i < len && peek().isDigit()) advance()
                    }
                    if (peek() == 'e' || peek() == 'E') {
                        advance()
                        if (peek() == '+' || peek() == '-') advance()
                        while (i < len && peek().isDigit()) advance()
                    }
                }
                tokens.add(
                    LuaToken(
                        type = LuaTokenType.NUMBER,
                        text = source.substring(startOff, i),
                        startOffset = startOff,
                        endOffset = i,
                        line = startLine,
                        column = startCol
                    )
                )
                continue
            }

            // Identifier / Keyword (allow ASCII + non-ASCII letters for CJK safety)
            if (isIdentStart(ch)) {
                while (i < len && isIdentPart(peek())) advance()
                val raw = source.substring(startOff, i)
                val type = KEYWORDS[raw] ?: LuaTokenType.IDENT
                tokens.add(
                    LuaToken(
                        type = type,
                        text = raw,
                        startOffset = startOff,
                        endOffset = i,
                        line = startLine,
                        column = startCol
                    )
                )
                continue
            }

            // Multi-char & single-char operators/delimiters
            val type: LuaTokenType = when (ch) {
                '+' -> { advance(); LuaTokenType.PLUS }
                '-' -> { advance(); LuaTokenType.MINUS }
                '*' -> { advance(); LuaTokenType.STAR }
                '/' -> { advance(); LuaTokenType.SLASH }
                '%' -> { advance(); LuaTokenType.PERCENT }
                '^' -> { advance(); LuaTokenType.CARET }
                '#' -> { advance(); LuaTokenType.HASH }
                '(' -> { advance(); LuaTokenType.LPAREN }
                ')' -> { advance(); LuaTokenType.RPAREN }
                '{' -> { advance(); LuaTokenType.LBRACE }
                '}' -> { advance(); LuaTokenType.RBRACE }
                '[' -> { advance(); LuaTokenType.LBRACKET }
                ']' -> { advance(); LuaTokenType.RBRACKET }
                ';' -> { advance(); LuaTokenType.SEMICOLON }
                ':' -> { advance(); LuaTokenType.COLON }
                ',' -> { advance(); LuaTokenType.COMMA }
                '=' -> {
                    advance()
                    if (peek() == '=') { advance(); LuaTokenType.EQ } else LuaTokenType.ASSIGN
                }
                '~' -> {
                    advance()
                    if (peek() == '=') {
                        advance()
                        LuaTokenType.NEQ
                    } else {
                        errors.add(LuaSyntaxError("意外字符 '~'（不等于应写为 '~='）", startOff, i, startLine, startCol))
                        LuaTokenType.UNKNOWN
                    }
                }
                '<' -> {
                    advance()
                    if (peek() == '=') { advance(); LuaTokenType.LTE } else LuaTokenType.LT
                }
                '>' -> {
                    advance()
                    if (peek() == '=') { advance(); LuaTokenType.GTE } else LuaTokenType.GT
                }
                '.' -> {
                    advance()
                    if (peek() == '.') {
                        advance()
                        if (peek() == '.') { advance(); LuaTokenType.VARARG } else LuaTokenType.CONCAT
                    } else {
                        LuaTokenType.DOT
                    }
                }
                else -> {
                    advance()
                    errors.add(LuaSyntaxError("无法识别的字符 '$ch'", startOff, i, startLine, startCol))
                    LuaTokenType.UNKNOWN
                }
            }
            tokens.add(
                LuaToken(
                    type = type,
                    text = source.substring(startOff, i),
                    startOffset = startOff,
                    endOffset = i,
                    line = startLine,
                    column = startCol
                )
            )
        }

        tokens.add(
            LuaToken(
                type = LuaTokenType.EOF,
                text = "",
                startOffset = len,
                endOffset = len,
                line = line,
                column = col
            )
        )
        return LexResult(tokens = tokens, errors = errors)
    }

    private fun isHexDigit(ch: Char): Boolean =
        ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F'

    private fun isIdentStart(ch: Char): Boolean =
        ch == '_' || ch in 'a'..'z' || ch in 'A'..'Z' || ch.code >= 0x80 && ch.isLetter()

    private fun isIdentPart(ch: Char): Boolean =
        isIdentStart(ch) || ch in '0'..'9'
}
