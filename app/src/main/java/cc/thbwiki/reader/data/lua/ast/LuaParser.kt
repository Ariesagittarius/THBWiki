package cc.thbwiki.reader.data.lua.ast

/**
 * Pure Kotlin recursive-descent + precedence-climbing parser for Lua 5.1 (MediaWiki Scribunto).
 * Designed for resilience during live editing: collects [LuaSyntaxError] diagnostics while
 * recovering cleanly so downstream static analysis, symbol extraction, and folding continue working.
 */
object LuaParser {

    private const val MAX_RECURSION_DEPTH = 128

    fun parse(source: String): LuaChunk {
        val lex = LuaLexer.tokenize(source, includeComments = false)
        val parser = ParserSession(lex.tokens, lex.errors.toMutableList())
        return parser.parseChunk()
    }

    private class ParserSession(
        private val tokens: List<LuaToken>,
        private val errors: MutableList<LuaSyntaxError>
    ) {
        private var pos = 0
        private var depth = 0

        private fun current(): LuaToken = tokens[pos.coerceAtMost(tokens.lastIndex)]
        private fun peek(offset: Int = 1): LuaToken = tokens[(pos + offset).coerceAtMost(tokens.lastIndex)]
        private fun previous(): LuaToken = tokens[(pos - 1).coerceAtLeast(0)]

        private fun check(type: LuaTokenType): Boolean = current().type == type

        private fun advance(): LuaToken {
            val tok = current()
            if (tok.type != LuaTokenType.EOF) pos++
            return tok
        }

        private fun match(type: LuaTokenType): Boolean {
            if (check(type)) {
                advance()
                return true
            }
            return false
        }

        private fun expect(type: LuaTokenType, message: String): LuaToken {
            if (check(type)) return advance()
            reportError(message, current())
            return current()
        }

        private fun reportError(message: String, tok: LuaToken) {
            if (errors.size >= 40) return
            // Avoid duplicate errors on the exact same token offset
            if (errors.any { it.startOffset == tok.startOffset && it.message == message }) return
            val end = tok.endOffset.coerceAtLeast(tok.startOffset + 1)
            errors.add(
                LuaSyntaxError(
                    message = message,
                    startOffset = tok.startOffset,
                    endOffset = end,
                    line = tok.line,
                    column = tok.column
                )
            )
        }

        private fun spanFrom(startTok: LuaToken, endTok: LuaToken = previous()): LuaSpan =
            LuaSpan(
                startOffset = startTok.startOffset,
                endOffset = endTok.endOffset.coerceAtLeast(startTok.endOffset),
                startLine = startTok.line,
                endLine = endTok.line.coerceAtLeast(startTok.line)
            )

        fun parseChunk(): LuaChunk {
            val startTok = current()
            val stmts = parseBlock(stopTokens = setOf(LuaTokenType.EOF))
            val endTok = previous()
            return LuaChunk(
                statements = stmts,
                errors = errors.toList(),
                span = spanFrom(startTok, endTok)
            )
        }

        private fun parseBlock(stopTokens: Set<LuaTokenType>): List<LuaStmt> {
            val stmts = ArrayList<LuaStmt>()
            while (!check(LuaTokenType.EOF) && current().type !in stopTokens) {
                while (match(LuaTokenType.SEMICOLON)) { /* empty stmt */ }
                if (check(LuaTokenType.EOF) || current().type in stopTokens) break
                val beforePos = pos
                val stmt = parseStatement()
                if (stmt != null) {
                    stmts.add(stmt)
                }
                match(LuaTokenType.SEMICOLON)
                if (stmt is LuaStmt.ReturnStmt || stmt is LuaStmt.BreakStmt) {
                    // In Lua 5.1, return/break must be the last statement of a block
                    while (match(LuaTokenType.SEMICOLON)) { /* ok */ }
                    if (!check(LuaTokenType.EOF) && current().type !in stopTokens) {
                        reportError("return/break 之后存在不可达语句", current())
                        synchronize(stopTokens)
                    }
                    break
                }
                if (pos == beforePos) {
                    // Guaranteed forward progress on syntax error
                    reportError("意外的语法标记 '${current().text}'", current())
                    advance()
                }
            }
            return stmts
        }

        private fun synchronize(stopTokens: Set<LuaTokenType>) {
            val syncStarters = setOf(
                LuaTokenType.KW_LOCAL,
                LuaTokenType.KW_FUNCTION,
                LuaTokenType.KW_IF,
                LuaTokenType.KW_FOR,
                LuaTokenType.KW_WHILE,
                LuaTokenType.KW_REPEAT,
                LuaTokenType.KW_RETURN,
                LuaTokenType.KW_END,
                LuaTokenType.KW_ELSE,
                LuaTokenType.KW_ELSEIF,
                LuaTokenType.KW_UNTIL
            )
            while (!check(LuaTokenType.EOF) && current().type !in stopTokens && current().type !in syncStarters) {
                advance()
            }
        }

        private fun parseStatement(): LuaStmt? {
            if (depth >= MAX_RECURSION_DEPTH) {
                reportError("语法嵌套层级过深", current())
                advance()
                return null
            }
            depth++
            try {
                return when (current().type) {
                    LuaTokenType.KW_LOCAL -> parseLocalStmt()
                    LuaTokenType.KW_FUNCTION -> parseFuncDecl()
                    LuaTokenType.KW_IF -> parseIfStmt()
                    LuaTokenType.KW_WHILE -> parseWhileStmt()
                    LuaTokenType.KW_REPEAT -> parseRepeatStmt()
                    LuaTokenType.KW_FOR -> parseForStmt()
                    LuaTokenType.KW_DO -> parseDoBlock()
                    LuaTokenType.KW_RETURN -> parseReturnStmt()
                    LuaTokenType.KW_BREAK -> {
                        val tok = advance()
                        LuaStmt.BreakStmt(spanFrom(tok, tok))
                    }
                    LuaTokenType.IDENT, LuaTokenType.LPAREN -> parseExprOrAssignStmt()
                    else -> {
                        reportError("预期语句，但遇到 '${current().text}'", current())
                        advance()
                        null
                    }
                }
            } finally {
                depth--
            }
        }

        private fun parseLocalStmt(): LuaStmt {
            val startTok = advance() // 'local'
            if (match(LuaTokenType.KW_FUNCTION)) {
                val nameTok = expect(LuaTokenType.IDENT, "预期局部函数名")
                val (params, hasVararg, body) = parseFuncBody()
                return LuaStmt.LocalFuncDecl(
                    name = nameTok.text,
                    params = params,
                    hasVararg = hasVararg,
                    body = body,
                    span = spanFrom(startTok)
                )
            }
            val names = ArrayList<String>()
            val first = expect(LuaTokenType.IDENT, "预期局部变量名")
            if (first.type == LuaTokenType.IDENT) names.add(first.text)
            while (match(LuaTokenType.COMMA)) {
                val next = expect(LuaTokenType.IDENT, "预期局部变量名")
                if (next.type == LuaTokenType.IDENT) names.add(next.text)
            }
            val values = if (match(LuaTokenType.ASSIGN)) parseExprList() else emptyList()
            return LuaStmt.LocalDecl(names = names, values = values, span = spanFrom(startTok))
        }

        private fun parseFuncDecl(): LuaStmt {
            val startTok = advance() // 'function'
            val path = ArrayList<String>()
            val first = expect(LuaTokenType.IDENT, "预期函数名")
            if (first.type == LuaTokenType.IDENT) path.add(first.text)
            while (match(LuaTokenType.DOT)) {
                val seg = expect(LuaTokenType.IDENT, "预期成员名")
                if (seg.type == LuaTokenType.IDENT) path.add(seg.text)
            }
            val methodName = if (match(LuaTokenType.COLON)) {
                expect(LuaTokenType.IDENT, "预期方法名").text
            } else null
            val (params, hasVararg, body) = parseFuncBody()
            return LuaStmt.FuncDecl(
                path = path,
                methodName = methodName,
                params = params,
                hasVararg = hasVararg,
                body = body,
                span = spanFrom(startTok)
            )
        }

        private fun parseFuncBody(): Triple<List<String>, Boolean, List<LuaStmt>> {
            expect(LuaTokenType.LPAREN, "预期 '(' 开始参数列表")
            val params = ArrayList<String>()
            var hasVararg = false
            if (!check(LuaTokenType.RPAREN) && !check(LuaTokenType.EOF)) {
                while (true) {
                    if (match(LuaTokenType.VARARG)) {
                        hasVararg = true
                        break
                    }
                    val p = expect(LuaTokenType.IDENT, "预期参数名")
                    if (p.type == LuaTokenType.IDENT) {
                        params.add(p.text)
                    } else {
                        break
                    }
                    if (!match(LuaTokenType.COMMA)) break
                }
            }
            expect(LuaTokenType.RPAREN, "预期 ')' 结束参数列表")
            val body = parseBlock(stopTokens = setOf(LuaTokenType.KW_END))
            expect(LuaTokenType.KW_END, "函数体缺少闭合的 'end'")
            return Triple(params, hasVararg, body)
        }

        private fun parseIfStmt(): LuaStmt {
            val startTok = advance() // 'if'
            val branches = ArrayList<LuaStmt.IfBranch>()
            val cond1 = parseExpr()
            expect(LuaTokenType.KW_THEN, "if 条件后缺少 'then'")
            val body1 = parseBlock(
                stopTokens = setOf(LuaTokenType.KW_ELSEIF, LuaTokenType.KW_ELSE, LuaTokenType.KW_END)
            )
            branches.add(LuaStmt.IfBranch(cond1, body1, spanFrom(startTok)))
            while (check(LuaTokenType.KW_ELSEIF)) {
                val elifTok = advance()
                val cond = parseExpr()
                expect(LuaTokenType.KW_THEN, "elseif 条件后缺少 'then'")
                val body = parseBlock(
                    stopTokens = setOf(LuaTokenType.KW_ELSEIF, LuaTokenType.KW_ELSE, LuaTokenType.KW_END)
                )
                branches.add(LuaStmt.IfBranch(cond, body, spanFrom(elifTok)))
            }
            val elseBody = if (match(LuaTokenType.KW_ELSE)) {
                parseBlock(stopTokens = setOf(LuaTokenType.KW_END))
            } else emptyList()
            expect(LuaTokenType.KW_END, "if 语句缺少闭合的 'end'")
            return LuaStmt.IfStmt(branches = branches, elseBody = elseBody, span = spanFrom(startTok))
        }

        private fun parseWhileStmt(): LuaStmt {
            val startTok = advance() // 'while'
            val cond = parseExpr()
            expect(LuaTokenType.KW_DO, "while 条件后缺少 'do'")
            val body = parseBlock(stopTokens = setOf(LuaTokenType.KW_END))
            expect(LuaTokenType.KW_END, "while 循环缺少闭合的 'end'")
            return LuaStmt.WhileStmt(condition = cond, body = body, span = spanFrom(startTok))
        }

        private fun parseRepeatStmt(): LuaStmt {
            val startTok = advance() // 'repeat'
            val body = parseBlock(stopTokens = setOf(LuaTokenType.KW_UNTIL))
            expect(LuaTokenType.KW_UNTIL, "repeat 循环缺少 'until'")
            val cond = parseExpr()
            return LuaStmt.RepeatStmt(body = body, condition = cond, span = spanFrom(startTok))
        }

        private fun parseForStmt(): LuaStmt {
            val startTok = advance() // 'for'
            val firstVar = expect(LuaTokenType.IDENT, "for 语句缺少循环变量名").text
            if (match(LuaTokenType.ASSIGN)) {
                // Numeric for: for i = start, limit [, step] do ... end
                val startExpr = parseExpr()
                expect(LuaTokenType.COMMA, "数值 for 缺少 ','")
                val limitExpr = parseExpr()
                val stepExpr = if (match(LuaTokenType.COMMA)) parseExpr() else null
                expect(LuaTokenType.KW_DO, "for 语句缺少 'do'")
                val body = parseBlock(stopTokens = setOf(LuaTokenType.KW_END))
                expect(LuaTokenType.KW_END, "for 循环缺少闭合的 'end'")
                return LuaStmt.NumericForStmt(
                    varName = firstVar,
                    start = startExpr,
                    limit = limitExpr,
                    step = stepExpr,
                    body = body,
                    span = spanFrom(startTok)
                )
            }
            // Generic for: for k, v in iter do ... end
            val vars = arrayListOf(firstVar)
            while (match(LuaTokenType.COMMA)) {
                vars.add(expect(LuaTokenType.IDENT, "预期循环变量名").text)
            }
            expect(LuaTokenType.KW_IN, "泛型 for 缺少 'in'")
            val iterators = parseExprList()
            expect(LuaTokenType.KW_DO, "for 语句缺少 'do'")
            val body = parseBlock(stopTokens = setOf(LuaTokenType.KW_END))
            expect(LuaTokenType.KW_END, "for 循环缺少闭合的 'end'")
            return LuaStmt.GenericForStmt(
                varNames = vars,
                iterators = iterators,
                body = body,
                span = spanFrom(startTok)
            )
        }

        private fun parseDoBlock(): LuaStmt {
            val startTok = advance() // 'do'
            val body = parseBlock(stopTokens = setOf(LuaTokenType.KW_END))
            expect(LuaTokenType.KW_END, "do 语句块缺少闭合的 'end'")
            return LuaStmt.DoBlock(body = body, span = spanFrom(startTok))
        }

        private fun parseReturnStmt(): LuaStmt {
            val startTok = advance() // 'return'
            val values = if (
                check(LuaTokenType.EOF) ||
                check(LuaTokenType.SEMICOLON) ||
                check(LuaTokenType.KW_END) ||
                check(LuaTokenType.KW_ELSE) ||
                check(LuaTokenType.KW_ELSEIF) ||
                check(LuaTokenType.KW_UNTIL)
            ) {
                emptyList()
            } else {
                parseExprList()
            }
            return LuaStmt.ReturnStmt(values = values, span = spanFrom(startTok))
        }

        private fun parseExprOrAssignStmt(): LuaStmt {
            val startTok = current()
            val first = parsePrefixExpr()
            if (check(LuaTokenType.COMMA) || check(LuaTokenType.ASSIGN)) {
                val targets = arrayListOf(first)
                while (match(LuaTokenType.COMMA)) {
                    targets.add(parsePrefixExpr())
                }
                expect(LuaTokenType.ASSIGN, "赋值语句缺少 '='")
                val values = parseExprList()
                return LuaStmt.Assign(targets = targets, values = values, span = spanFrom(startTok))
            }
            if (first !is LuaExpr.CallExpr && first !is LuaExpr.MethodCallExpr) {
                reportError("无效的表达式语句（缺少赋值或函数调用）", startTok)
            }
            return LuaStmt.CallStmt(call = first, span = spanFrom(startTok))
        }

        private fun parseExprList(): List<LuaExpr> {
            val list = ArrayList<LuaExpr>()
            list.add(parseExpr())
            while (match(LuaTokenType.COMMA)) {
                list.add(parseExpr())
            }
            return list
        }

        private fun parseExpr(minPrec: Int = 1): LuaExpr {
            if (depth >= MAX_RECURSION_DEPTH) {
                val t = current()
                return LuaExpr.NilLit(spanFrom(t, t))
            }
            depth++
            try {
                var left = parseUnaryOrAtom()
                while (true) {
                    val tok = current()
                    val prec = binaryPrecedence(tok.type)
                    if (prec < minPrec) break
                    advance()
                    val nextMinPrec = if (isRightAssociative(tok.type)) prec else prec + 1
                    val right = parseExpr(nextMinPrec)
                    left = LuaExpr.BinaryExpr(
                        op = tok.text,
                        left = left,
                        right = right,
                        span = LuaSpan(left.span.startOffset, right.span.endOffset, left.span.startLine, right.span.endLine)
                    )
                }
                return left
            } finally {
                depth--
            }
        }

        private fun parseUnaryOrAtom(): LuaExpr {
            val tok = current()
            if (tok.type == LuaTokenType.KW_NOT || tok.type == LuaTokenType.MINUS || tok.type == LuaTokenType.HASH) {
                advance()
                val operand = parseExpr(minPrec = 8)
                return LuaExpr.UnaryExpr(
                    op = tok.text,
                    operand = operand,
                    span = LuaSpan(tok.startOffset, operand.span.endOffset, tok.line, operand.span.endLine)
                )
            }
            return when (tok.type) {
                LuaTokenType.KW_NIL -> { advance(); LuaExpr.NilLit(spanFrom(tok, tok)) }
                LuaTokenType.KW_TRUE -> { advance(); LuaExpr.BoolLit(true, spanFrom(tok, tok)) }
                LuaTokenType.KW_FALSE -> { advance(); LuaExpr.BoolLit(false, spanFrom(tok, tok)) }
                LuaTokenType.NUMBER -> { advance(); LuaExpr.NumberLit(tok.text, spanFrom(tok, tok)) }
                LuaTokenType.STRING -> { advance(); LuaExpr.StringLit(tok.stringValue ?: "", spanFrom(tok, tok)) }
                LuaTokenType.VARARG -> { advance(); LuaExpr.VarargLit(spanFrom(tok, tok)) }
                LuaTokenType.LBRACE -> parseTableLiteral()
                LuaTokenType.KW_FUNCTION -> {
                    advance()
                    val (params, hasVararg, body) = parseFuncBody()
                    LuaExpr.FunctionExpr(params = params, hasVararg = hasVararg, body = body, span = spanFrom(tok))
                }
                LuaTokenType.IDENT, LuaTokenType.LPAREN -> parsePrefixExpr()
                else -> {
                    reportError("预期表达式，但遇到 '${tok.text}'", tok)
                    LuaExpr.NilLit(spanFrom(tok, tok))
                }
            }
        }

        private fun parsePrefixExpr(): LuaExpr {
            val startTok = current()
            var expr: LuaExpr = when (startTok.type) {
                LuaTokenType.IDENT -> {
                    advance()
                    LuaExpr.IdentExpr(startTok.text, spanFrom(startTok, startTok))
                }
                LuaTokenType.LPAREN -> {
                    advance()
                    val inner = parseExpr()
                    expect(LuaTokenType.RPAREN, "括号表达式缺少 ')'")
                    inner
                }
                else -> {
                    reportError("预期标识符或 '('", startTok)
                    LuaExpr.NilLit(spanFrom(startTok, startTok))
                }
            }

            while (true) {
                when (current().type) {
                    LuaTokenType.DOT -> {
                        advance()
                        val field = expect(LuaTokenType.IDENT, "'.' 后预期成员名")
                        expr = LuaExpr.MemberExpr(
                            receiver = expr,
                            member = field.text,
                            span = LuaSpan(expr.span.startOffset, field.endOffset, expr.span.startLine, field.line)
                        )
                    }
                    LuaTokenType.LBRACKET -> {
                        advance()
                        val key = parseExpr()
                        val close = expect(LuaTokenType.RBRACKET, "索引访问缺少 ']'")
                        expr = LuaExpr.IndexExpr(
                            receiver = expr,
                            key = key,
                            span = LuaSpan(expr.span.startOffset, close.endOffset, expr.span.startLine, close.line)
                        )
                    }
                    LuaTokenType.COLON -> {
                        advance()
                        val method = expect(LuaTokenType.IDENT, "':' 后预期方法名")
                        val args = parseCallArgs()
                        val endTok = previous()
                        expr = LuaExpr.MethodCallExpr(
                            receiver = expr,
                            method = method.text,
                            args = args,
                            span = LuaSpan(expr.span.startOffset, endTok.endOffset, expr.span.startLine, endTok.line)
                        )
                    }
                    LuaTokenType.LPAREN, LuaTokenType.LBRACE, LuaTokenType.STRING -> {
                        val args = parseCallArgs()
                        val endTok = previous()
                        expr = LuaExpr.CallExpr(
                            callee = expr,
                            args = args,
                            span = LuaSpan(expr.span.startOffset, endTok.endOffset, expr.span.startLine, endTok.line)
                        )
                    }
                    else -> break
                }
            }
            return expr
        }

        private fun parseCallArgs(): List<LuaExpr> {
            return when (current().type) {
                LuaTokenType.LPAREN -> {
                    advance()
                    val args = if (check(LuaTokenType.RPAREN)) emptyList() else parseExprList()
                    expect(LuaTokenType.RPAREN, "函数调用缺少 ')'")
                    args
                }
                LuaTokenType.LBRACE -> listOf(parseTableLiteral())
                LuaTokenType.STRING -> {
                    val str = advance()
                    listOf(LuaExpr.StringLit(str.stringValue ?: "", spanFrom(str, str)))
                }
                else -> {
                    reportError("预期函数调用参数", current())
                    emptyList()
                }
            }
        }

        private fun parseTableLiteral(): LuaExpr.TableLit {
            val startTok = advance() // '{'
            val fields = ArrayList<LuaExpr.TableField>()
            while (!check(LuaTokenType.RBRACE) && !check(LuaTokenType.EOF)) {
                val fieldStart = current()
                val field = when {
                    check(LuaTokenType.LBRACKET) -> {
                        advance()
                        val key = parseExpr()
                        expect(LuaTokenType.RBRACKET, "表键缺少 ']'")
                        expect(LuaTokenType.ASSIGN, "表字段缺少 '='")
                        val value = parseExpr()
                        LuaExpr.TableField(key = key, value = value, span = spanFrom(fieldStart))
                    }
                    check(LuaTokenType.IDENT) && peek().type == LuaTokenType.ASSIGN -> {
                        val keyTok = advance()
                        advance() // '='
                        val value = parseExpr()
                        LuaExpr.TableField(
                            key = LuaExpr.StringLit(keyTok.text, spanFrom(keyTok, keyTok)),
                            value = value,
                            span = spanFrom(fieldStart)
                        )
                    }
                    else -> {
                        val value = parseExpr()
                        LuaExpr.TableField(key = null, value = value, span = spanFrom(fieldStart))
                    }
                }
                fields.add(field)
                if (!match(LuaTokenType.COMMA) && !match(LuaTokenType.SEMICOLON)) break
            }
            expect(LuaTokenType.RBRACE, "表字面量缺少闭合的 '}'")
            return LuaExpr.TableLit(fields = fields, span = spanFrom(startTok))
        }

        private fun binaryPrecedence(type: LuaTokenType): Int = when (type) {
            LuaTokenType.KW_OR -> 1
            LuaTokenType.KW_AND -> 2
            LuaTokenType.LT, LuaTokenType.GT, LuaTokenType.LTE, LuaTokenType.GTE,
            LuaTokenType.NEQ, LuaTokenType.EQ -> 3
            LuaTokenType.CONCAT -> 4
            LuaTokenType.PLUS, LuaTokenType.MINUS -> 5
            LuaTokenType.STAR, LuaTokenType.SLASH, LuaTokenType.PERCENT -> 6
            LuaTokenType.CARET -> 9
            else -> 0
        }

        private fun isRightAssociative(type: LuaTokenType): Boolean =
            type == LuaTokenType.CONCAT || type == LuaTokenType.CARET
    }
}
