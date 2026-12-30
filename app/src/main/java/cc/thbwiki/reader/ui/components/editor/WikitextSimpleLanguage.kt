package cc.thbwiki.reader.ui.components.editor

import android.os.Bundle
import cc.thbwiki.reader.data.editor.WikitextAutoCloseEngine
import cc.thbwiki.reader.data.editor.WikitextBlockScanner
import cc.thbwiki.reader.data.editor.WikitextBracketMatcher
import cc.thbwiki.reader.data.editor.WikitextSiteInfo
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.Language
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager
import io.github.rosemoe.sora.lang.analysis.SimpleAnalyzeManager
import io.github.rosemoe.sora.lang.analysis.StyleReceiver
import io.github.rosemoe.sora.lang.brackets.BracketsProvider
import io.github.rosemoe.sora.lang.brackets.PairedBracket
import io.github.rosemoe.sora.lang.completion.CompletionPublisher
import io.github.rosemoe.sora.lang.format.Formatter
import io.github.rosemoe.sora.lang.smartEnter.NewlineHandler
import io.github.rosemoe.sora.lang.styling.CodeBlock
import io.github.rosemoe.sora.lang.styling.MappedSpans
import io.github.rosemoe.sora.lang.styling.SpanFactory
import io.github.rosemoe.sora.lang.styling.Styles
import io.github.rosemoe.sora.lang.styling.span.SpanConstColorResolver
import io.github.rosemoe.sora.lang.styling.span.SpanExtAttrs
import io.github.rosemoe.sora.text.CharPosition
import io.github.rosemoe.sora.text.Content
import io.github.rosemoe.sora.text.ContentLine
import io.github.rosemoe.sora.text.ContentReference
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.SymbolPairMatch

/**
 * Lightweight native Wikitext [Language] backed by [SimpleAnalyzeManager] and [WikitextLexer].
 *
 * Key design choices for MediaWiki Wikitext:
 * - Zero auto-indentation (`getIndentAdvance` always returns `0`, no `NewlineHandler`) so pressing
 *   Enter never inserts leading spaces that MediaWiki interprets as `<pre>` code blocks.
 * - Safe multi-char symbol auto-pairing (`[[`->`]]`, `{{`->`}}`, `<!--`->`-->`, CJK quotes/parens)
 *   strictly guarded against Chinese IME composing state.
 * - Multi-char bracket/tag matching (`{{...}}`, `{{{...}}}`, `[[...]]`, `{|...|}`, `<tag>...</tag>`).
 * - Structural `CodeBlock` spans for indent/block guides and native sticky scroll.
 * - Optional inline `#RGB`/`#RRGGBB` color swatch preview via `SpanConstColorResolver`.
 */
class WikitextSimpleLanguage(
    initialSiteInfo: WikitextSiteInfo = WikitextSiteInfo.BUILTIN_FALLBACK,
    initialAutoCloseEnabled: Boolean = true,
    initialHighlightSpecialChars: Boolean = false,
    initialEnableColorPreview: Boolean = true
) : Language {

    @Volatile
    private var currentSiteInfo: WikitextSiteInfo = initialSiteInfo

    @Volatile
    private var autoCloseEnabled: Boolean = initialAutoCloseEnabled

    @Volatile
    private var highlightSpecialChars: Boolean = initialHighlightSpecialChars

    @Volatile
    private var enableColorPreview: Boolean = initialEnableColorPreview

    @Volatile
    private var destroyed: Boolean = false

    private val symbolPairMatch = WikitextSymbolPairMatch { autoCloseEnabled }

    private val analyzer = WikitextAnalyzeManager(
        siteInfoProvider = { currentSiteInfo },
        highlightSpecialCharsProvider = { highlightSpecialChars },
        enableColorPreviewProvider = { enableColorPreview }
    )

    fun updateSiteInfo(newSiteInfo: WikitextSiteInfo) {
        if (destroyed || newSiteInfo == currentSiteInfo) return
        currentSiteInfo = newSiteInfo
        analyzer.rerun()
    }

    fun updateOptions(
        autoCloseEnabled: Boolean = this.autoCloseEnabled,
        highlightSpecialChars: Boolean = this.highlightSpecialChars,
        enableColorPreview: Boolean = this.enableColorPreview
    ) {
        if (destroyed) return
        val needsReanalyze = this.highlightSpecialChars != highlightSpecialChars ||
            this.enableColorPreview != enableColorPreview
        this.autoCloseEnabled = autoCloseEnabled
        this.highlightSpecialChars = highlightSpecialChars
        this.enableColorPreview = enableColorPreview
        if (needsReanalyze) {
            analyzer.rerun()
        }
    }

    override fun getAnalyzeManager(): AnalyzeManager = analyzer

    override fun getInterruptionLevel(): Int = Language.INTERRUPTION_LEVEL_SLIGHT

    override fun requireAutoComplete(
        content: ContentReference,
        position: CharPosition,
        publisher: CompletionPublisher,
        extraArguments: Bundle
    ) {
        // Auto-completion is handled natively via Compose MD3E floating completion strip
    }

    override fun getIndentAdvance(content: ContentReference, line: Int, column: Int): Int = 0

    override fun getIndentAdvance(
        content: ContentReference,
        line: Int,
        column: Int,
        spaceCountOnLine: Int,
        tabCountOnLine: Int
    ): Int = 0

    override fun useTab(): Boolean = false

    override fun getFormatter(): Formatter = EmptyLanguage.EmptyFormatter.INSTANCE

    override fun getSymbolPairs(): SymbolPairMatch = symbolPairMatch

    override fun getNewlineHandlers(): Array<NewlineHandler> = emptyArray()

    override fun destroy() {
        destroyed = true
        analyzer.destroy()
    }
}

/**
 * Wikitext-aware [SymbolPairMatch] replacing [EmptyLanguage.EMPTY_SYMBOL_PAIRS].
 * Supports multi-char MediaWiki delimiters (`[[`->`]]`, `{{`->`}}`, `<!--`->`-->`) and CJK/ASCII
 * punctuation with strict Chinese IME composing guard via [SymbolPairMatch.SymbolPair.SymbolPairEx].
 */
class WikitextSymbolPairMatch(
    private val autoCloseEnabledProvider: () -> Boolean = { true }
) : SymbolPairMatch() {

    init {
        putGuardedMultiPair("[[", "]]")
        putGuardedMultiPair("{{", "}}")
        putGuardedMultiPair("<!--", "-->")
        putGuardedSinglePair('(', "(", ")")
        putGuardedSinglePair('"', "\"", "\"")
        putGuardedSinglePair('「', "「", "」")
        putGuardedSinglePair('『', "『", "』")
        putGuardedSinglePair('（', "（", "）")
        putGuardedSinglePair('【', "【", "】")
        putGuardedSinglePair('《', "《", "》")
    }

    private fun putGuardedMultiPair(open: String, close: String) {
        putPair(open, SymbolPair(open, close, buildGuard(open, close)))
    }

    private fun putGuardedSinglePair(ch: Char, open: String, close: String) {
        putPair(ch, SymbolPair(open, close, buildGuard(open, close)))
    }

    private fun buildGuard(open: String, close: String): SymbolPair.SymbolPairEx {
        return object : SymbolPair.SymbolPairEx {
            override fun shouldReplace(editor: CodeEditor, currentLine: ContentLine, leftColumn: Int): Boolean {
                if (!autoCloseEnabledProvider()) return false
                val composing = runCatching { editor.hasComposingText() }.getOrDefault(false)
                val fullText = runCatching { editor.text }.getOrNull()
                val absOffset = runCatching { editor.cursor.left }.getOrDefault(leftColumn)
                return WikitextAutoCloseEngine.shouldAutoPairSymbol(
                    lineText = currentLine,
                    column = leftColumn,
                    openDelimiter = open,
                    closeDelimiter = close,
                    isComposingIme = composing,
                    fullText = fullText,
                    absoluteOffset = absOffset
                )
            }

            override fun shouldDoAutoSurround(content: Content): Boolean = autoCloseEnabledProvider()
        }
    }
}

/**
 * Sora [BracketsProvider] delegating to pure-Kotlin [WikitextBracketMatcher] for multi-char
 * Wikitext delimiters (`{{...}}`, `{{{...}}}`, `[[...]]`, `{|...|}`, `<!--...-->`, `<tag>...</tag>`).
 */
internal object WikitextBracketsProvider : BracketsProvider {
    override fun getPairedBracketAt(text: Content, index: Int): PairedBracket? {
        val match = WikitextBracketMatcher.findMatchAt(text, index) ?: return null
        return PairedBracket(
            match.leftStart,
            match.leftLength,
            match.rightStart,
            match.rightLength
        )
    }
}

private class WikitextAnalyzeManager(
    private val siteInfoProvider: () -> WikitextSiteInfo,
    private val highlightSpecialCharsProvider: () -> Boolean,
    private val enableColorPreviewProvider: () -> Boolean
) : SimpleAnalyzeManager<Unit>() {

    override fun setReceiver(receiver: StyleReceiver?) {
        super.setReceiver(receiver)
        receiver?.updateBracketProvider(this, WikitextBracketsProvider)
    }

    override fun analyze(text: StringBuilder, delegate: Delegate<Unit>): Styles {
        val siteInfo = siteInfoProvider()
        val highlightSpecialChars = highlightSpecialCharsProvider()
        val enableColorPreview = enableColorPreviewProvider()
        val spansBuilder = MappedSpans.Builder()
        var lexState: WikitextLexState = WikitextLexState.Normal
        var lineIndex = 0
        var lineStart = 0
        val length = text.length

        while (lineStart <= length) {
            if ((lineIndex and 0x3F) == 0 && delegate.isCancelled) {
                break
            }
            var lineEnd = lineStart
            while (lineEnd < length && text[lineEnd] != '\n') {
                lineEnd++
            }
            val rawEnd = if (lineEnd > lineStart && text[lineEnd - 1] == '\r') lineEnd - 1 else lineEnd
            val lineStr = text.substring(lineStart, rawEnd)
            val result = WikitextLexer.tokenizeLine(
                line = lineStr,
                initialState = lexState,
                siteInfo = siteInfo,
                highlightSpecialChars = highlightSpecialChars
            )
            lexState = result.nextState

            if (result.tokens.isEmpty()) {
                spansBuilder.addIfNeeded(
                    lineIndex,
                    0,
                    WikitextMd3ColorScheme.tokenStyle(WikitextTokenType.NORMAL)
                )
            } else {
                for (tok in result.tokens) {
                    val baseStyle = WikitextMd3ColorScheme.tokenStyle(tok.type)
                    if (tok.type == WikitextTokenType.HEX_COLOR && enableColorPreview) {
                        val hexStr = lineStr.substring(tok.startColumn, tok.endColumn)
                        val bgArgb = WikitextColorUtils.parseHexColorArgb(hexStr)
                        if (bgArgb != null) {
                            val fgArgb = WikitextColorUtils.contrastingForegroundArgb(bgArgb)
                            val span = SpanFactory.obtain(tok.startColumn, baseStyle)
                            span.setSpanExt(
                                SpanExtAttrs.EXT_COLOR_RESOLVER,
                                SpanConstColorResolver(fgArgb, bgArgb)
                            )
                            spansBuilder.add(lineIndex, span)
                        } else {
                            spansBuilder.addIfNeeded(lineIndex, tok.startColumn, baseStyle)
                        }
                    } else {
                        spansBuilder.addIfNeeded(lineIndex, tok.startColumn, baseStyle)
                    }
                }
            }
            spansBuilder.determine(lineIndex)

            if (lineEnd >= length) break
            lineStart = lineEnd + 1
            lineIndex++
        }

        spansBuilder.addNormalIfNull()
        val styles = Styles(spansBuilder.build())

        // Populate CodeBlocks for multi-line templates, tables, sections, and <ref> blocks
        // (drives Sora indent/block guides and native sticky scroll when wordwrap is disabled)
        if (!delegate.isCancelled && length > 0 && length <= 200_000) {
            val blocks = WikitextBlockScanner.scanBlocks(text)
            for (b in blocks) {
                if (b.endLine > b.startLine) {
                    val cb = styles.obtainNewBlock()
                    cb.startLine = b.startLine
                    cb.startColumn = 0
                    cb.endLine = b.endLine
                    cb.endColumn = 0
                    cb.toBottomOfEndLine = true
                    styles.addCodeBlock(cb)
                }
            }
        }

        return styles.apply {
            finishBuilding()
        }
    }
}
