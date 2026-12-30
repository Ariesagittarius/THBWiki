package cc.thbwiki.reader.ui.components.editor.json

import android.os.Bundle
import cc.thbwiki.reader.data.json.JsonLexer
import cc.thbwiki.reader.data.json.JsonTokenType
import cc.thbwiki.reader.ui.components.editor.WikitextColorIds
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.Language
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager
import io.github.rosemoe.sora.lang.analysis.SimpleAnalyzeManager
import io.github.rosemoe.sora.lang.completion.CompletionPublisher
import io.github.rosemoe.sora.lang.format.Formatter
import io.github.rosemoe.sora.lang.smartEnter.NewlineHandler
import io.github.rosemoe.sora.lang.styling.MappedSpans
import io.github.rosemoe.sora.lang.styling.Styles
import io.github.rosemoe.sora.lang.styling.TextStyle
import io.github.rosemoe.sora.text.CharPosition
import io.github.rosemoe.sora.text.ContentReference
import io.github.rosemoe.sora.widget.SymbolPairMatch
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

/**
 * Editable Sora Editor [Language] for MediaWiki / THBWiki JSON pages.
 * Powered by [JsonLexer] with MD3E semantic syntax colors and bracket-aware auto-indent.
 */
class JsonSoraLanguage : Language {

    private val analyzer = JsonAnalyzeManager()

    override fun getAnalyzeManager(): AnalyzeManager = analyzer

    override fun getInterruptionLevel(): Int = Language.INTERRUPTION_LEVEL_SLIGHT

    override fun requireAutoComplete(
        content: ContentReference,
        position: CharPosition,
        publisher: CompletionPublisher,
        extraArguments: Bundle
    ) = Unit

    override fun getIndentAdvance(content: ContentReference, line: Int, column: Int): Int {
        val lineStr = runCatching {
            content.getLine(line).substring(0, column.coerceAtMost(content.getColumnCount(line)))
        }.getOrDefault("").trimEnd()
        if (lineStr.isEmpty()) return 0
        val last = lineStr.last()
        return if (last == '{' || last == '[') 2 else 0
    }

    override fun useTab(): Boolean = false

    override fun getFormatter(): Formatter = EmptyLanguage.EmptyFormatter.INSTANCE

    override fun getSymbolPairs(): SymbolPairMatch = SymbolPairMatch.DefaultSymbolPairs()

    override fun getNewlineHandlers(): Array<NewlineHandler> = emptyArray()

    override fun destroy() {
        analyzer.destroy()
    }

    private class JsonAnalyzeManager : SimpleAnalyzeManager<Unit>() {
        override fun analyze(text: StringBuilder, delegate: Delegate<Unit>): Styles {
            val styles = Styles()
            val spans = MappedSpans.Builder()
            val src = text.toString()
            if (src.isEmpty()) {
                spans.addNormalIfNull()
                styles.spans = spans.build()
                return styles
            }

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

            val tokens = JsonLexer.tokenize(src)
            for (tok in tokens) {
                if (delegate.isCancelled) break
                if (tok.endOffset <= tok.startOffset) continue

                val style = styleForToken(tok.type)
                val (startLine, startCol) = offsetToLineCol(tok.startOffset)
                val (endLine, endCol) = offsetToLineCol(tok.endOffset)

                if (startLine == endLine) {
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
                }
            }

            spans.addNormalIfNull()
            spans.determine(lineStarts.size)
            styles.spans = spans.build()
            return styles
        }

        private fun styleForToken(type: JsonTokenType): Long = when (type) {
            JsonTokenType.KEY -> TextStyle.makeStyle(WikitextColorIds.JSON_KEY, 0, true, false, false)
            JsonTokenType.STRING -> TextStyle.makeStyle(WikitextColorIds.JSON_STRING)
            JsonTokenType.NUMBER -> TextStyle.makeStyle(WikitextColorIds.JSON_NUMBER)
            JsonTokenType.BOOLEAN -> TextStyle.makeStyle(WikitextColorIds.JSON_BOOL, 0, true, false, false)
            JsonTokenType.NULL -> TextStyle.makeStyle(WikitextColorIds.JSON_NULL, 0, true, true, false)
            JsonTokenType.LBRACE, JsonTokenType.RBRACE,
            JsonTokenType.LBRACKET, JsonTokenType.RBRACKET,
            JsonTokenType.COLON, JsonTokenType.COMMA -> TextStyle.makeStyle(WikitextColorIds.JSON_PUNCT)
            JsonTokenType.ERROR -> TextStyle.makeStyle(WikitextColorIds.JSON_ERROR, 0, true, false, false)
        }
    }
}
