package cc.thbwiki.reader.ui.components.editor.lua

import android.os.Bundle
import cc.thbwiki.reader.data.lua.ast.LuaLexer
import cc.thbwiki.reader.data.lua.ast.LuaTokenType
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.Language
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager
import io.github.rosemoe.sora.lang.analysis.SimpleAnalyzeManager
import io.github.rosemoe.sora.lang.completion.CompletionPublisher
import io.github.rosemoe.sora.lang.format.Formatter
import io.github.rosemoe.sora.lang.smartEnter.NewlineHandler
import io.github.rosemoe.sora.lang.styling.MappedSpans
import io.github.rosemoe.sora.lang.styling.SpanFactory
import io.github.rosemoe.sora.lang.styling.Styles
import io.github.rosemoe.sora.lang.styling.TextStyle
import io.github.rosemoe.sora.text.CharPosition
import io.github.rosemoe.sora.text.ContentReference
import io.github.rosemoe.sora.widget.SymbolPairMatch
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

/**
 * Full editable Sora Editor [Language] for MediaWiki Scribunto Lua 5.1 modules.
 * Powered by [LuaLexer] for accurate long-string/long-comment/semantic highlighting and smart indent.
 */
class ScribuntoLuaLanguage : Language {

    private val analyzer = ScribuntoLuaAnalyzeManager()

    override fun getAnalyzeManager(): AnalyzeManager = analyzer

    override fun getInterruptionLevel(): Int = Language.INTERRUPTION_LEVEL_SLIGHT

    override fun requireAutoComplete(
        content: ContentReference,
        position: CharPosition,
        publisher: CompletionPublisher,
        extraArguments: Bundle
    ) = Unit

    override fun getIndentAdvance(content: ContentReference, line: Int, column: Int): Int {
        val lineStr = runCatching { content.getLine(line).substring(0, column.coerceAtMost(content.getColumnCount(line))) }
            .getOrDefault("")
            .trim()
        if (lineStr.isEmpty()) return 0
        val opensBlock = lineStr.endsWith("then") ||
            lineStr.endsWith("do") ||
            lineStr.endsWith("else") ||
            lineStr.endsWith("repeat") ||
            lineStr.endsWith("{") ||
            Regex("""\bfunction\b[^()]*\([^)]*\)\s*$""").containsMatchIn(lineStr)
        return if (opensBlock) 4 else 0
    }

    override fun useTab(): Boolean = false

    override fun getFormatter(): Formatter = EmptyLanguage.EmptyFormatter.INSTANCE

    override fun getSymbolPairs(): SymbolPairMatch = SymbolPairMatch.DefaultSymbolPairs()

    override fun getNewlineHandlers(): Array<NewlineHandler> = emptyArray()

    override fun destroy() {
        analyzer.destroy()
    }

    private class ScribuntoLuaAnalyzeManager : SimpleAnalyzeManager<Unit>() {
        override fun analyze(text: StringBuilder, delegate: Delegate<Unit>): Styles {
            val styles = Styles()
            val spans = MappedSpans.Builder()
            val src = text.toString()
            if (src.isEmpty()) {
                spans.addNormalIfNull()
                styles.spans = spans.build()
                return styles
            }

            // Build line start index table so multi-line tokens (long strings / long comments) highlight per line cleanly
            val lineStarts = ArrayList<Int>(64).apply { add(0) }
            for (idx in src.indices) {
                if (src[idx] == '\n') lineStarts.add(idx + 1)
            }

            fun offsetToLineCol(offset: Int): Pair<Int, Int> {
                var lo = 0
                var hi = lineStarts.lastIndex
                while (lo <= hi) {
                    val mid = (lo + hi) ushr 1
                    if (lineStarts[mid] <= offset) lo = mid + 1 else hi = mid - 1
                }
                val lineIdx = hi.coerceAtLeast(0)
                return lineIdx to (offset - lineStarts[lineIdx]).coerceAtLeast(0)
            }

            val tokens = LuaLexer.tokenize(src, includeComments = true).tokens
            var prevLine = 0

            for (tok in tokens) {
                if (delegate.isCancelled) break
                if (tok.type == LuaTokenType.EOF || tok.endOffset <= tok.startOffset) continue

                val style = styleForToken(tok.type, tok.text)
                val (startLine, startCol) = offsetToLineCol(tok.startOffset)
                val (endLine, endCol) = offsetToLineCol(tok.endOffset)

                if (startLine == endLine) {
                    if (startLine > prevLine) {
                        prevLine = startLine
                    }
                    spans.addIfNeeded(startLine, startCol, style)
                    spans.addIfNeeded(startLine, endCol, TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL))
                } else {
                    for (ln in startLine..endLine) {
                        val segStart = if (ln == startLine) startCol else 0
                        val segEnd = if (ln == endLine) endCol else {
                            val nextLineStart = if (ln + 1 < lineStarts.size) lineStarts[ln + 1] - 1 else src.length
                            (nextLineStart - lineStarts[ln]).coerceAtLeast(0)
                        }
                        if (segEnd > segStart) {
                            spans.addIfNeeded(ln, segStart, style)
                            spans.addIfNeeded(ln, segEnd, TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL))
                        }
                    }
                    prevLine = endLine
                }
            }

            spans.addNormalIfNull()
            spans.determine(lineStarts.size)
            styles.spans = spans.build()
            return styles
        }

        private fun styleForToken(type: LuaTokenType, text: String): Long = when (type) {
            LuaTokenType.COMMENT -> TextStyle.makeStyle(EditorColorScheme.COMMENT, 0, false, true, false)
            LuaTokenType.STRING -> TextStyle.makeStyle(EditorColorScheme.LITERAL)
            LuaTokenType.NUMBER -> TextStyle.makeStyle(EditorColorScheme.ATTRIBUTE_VALUE)
            LuaTokenType.KW_AND, LuaTokenType.KW_BREAK, LuaTokenType.KW_DO,
            LuaTokenType.KW_ELSE, LuaTokenType.KW_ELSEIF, LuaTokenType.KW_END,
            LuaTokenType.KW_FALSE, LuaTokenType.KW_FOR, LuaTokenType.KW_FUNCTION,
            LuaTokenType.KW_IF, LuaTokenType.KW_IN, LuaTokenType.KW_LOCAL,
            LuaTokenType.KW_NIL, LuaTokenType.KW_NOT, LuaTokenType.KW_OR,
            LuaTokenType.KW_REPEAT, LuaTokenType.KW_RETURN, LuaTokenType.KW_THEN,
            LuaTokenType.KW_TRUE, LuaTokenType.KW_UNTIL, LuaTokenType.KW_WHILE ->
                TextStyle.makeStyle(EditorColorScheme.KEYWORD, 0, true, false, false)
            LuaTokenType.IDENT -> when (text) {
                "mw", "frame", "require", "pairs", "ipairs", "pcall", "xpcall",
                "tonumber", "tostring", "type", "string", "table", "math", "os", "unpack", "select" ->
                    TextStyle.makeStyle(EditorColorScheme.FUNCTION_NAME)
                else -> TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL)
            }
            LuaTokenType.PLUS, LuaTokenType.MINUS, LuaTokenType.STAR, LuaTokenType.SLASH,
            LuaTokenType.PERCENT, LuaTokenType.CARET, LuaTokenType.HASH,
            LuaTokenType.EQ, LuaTokenType.NEQ, LuaTokenType.LTE, LuaTokenType.GTE,
            LuaTokenType.LT, LuaTokenType.GT, LuaTokenType.ASSIGN, LuaTokenType.CONCAT, LuaTokenType.VARARG ->
                TextStyle.makeStyle(EditorColorScheme.OPERATOR)
            else -> TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL)
        }
    }
}
