package cc.thbwiki.reader.ui.components.editor

import android.content.Context
import android.graphics.Typeface
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import cc.thbwiki.reader.data.editor.EditorCompletionItem
import cc.thbwiki.reader.data.editor.EditorDocumentMode
import cc.thbwiki.reader.data.editor.FoldedRegionEntry
import cc.thbwiki.reader.ui.components.editor.json.JsonSoraLanguage
import cc.thbwiki.reader.ui.components.editor.lua.ScribuntoLuaLanguage
import cc.thbwiki.reader.data.editor.LocalEditorPreferences
import cc.thbwiki.reader.data.editor.ScannedWikitextLink
import cc.thbwiki.reader.data.editor.WikitextAutoCloseEngine
import cc.thbwiki.reader.data.editor.WikitextBlockScanner
import cc.thbwiki.reader.data.editor.WikitextCursorContext
import cc.thbwiki.reader.data.editor.WikitextFoldManager
import cc.thbwiki.reader.data.editor.WikitextFoldableBlock
import cc.thbwiki.reader.data.editor.WikitextLintIssue
import cc.thbwiki.reader.data.editor.WikitextLintSeverity
import cc.thbwiki.reader.data.editor.WikitextSelectionMatcher
import cc.thbwiki.reader.data.editor.WikitextSiteInfo
import cc.thbwiki.reader.data.editor.detectWikitextCursorContext
import cc.thbwiki.reader.data.settings.WikiEditFont
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import cc.thbwiki.reader.ui.theme.loadMapleMonoTypeface
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.event.EditorMotionEvent
import io.github.rosemoe.sora.event.KeyBindingEvent
import io.github.rosemoe.sora.event.LongPressEvent
import io.github.rosemoe.sora.event.PublishSearchResultEvent
import io.github.rosemoe.sora.event.ScrollEvent
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.event.SubscriptionReceipt
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticDetail
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticRegion
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticsContainer
import io.github.rosemoe.sora.lang.diagnostic.Quickfix
import io.github.rosemoe.sora.util.IntPair
import io.github.rosemoe.sora.util.LongArrayList
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.EditorSearcher
import io.github.rosemoe.sora.widget.component.EditorAutoCompletion
import io.github.rosemoe.sora.widget.style.DiagnosticIndicatorStyle
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

@Immutable
data class EditorCursorSnapshot(
    val text: String = "",
    val cursorOffset: Int = 0,
    val selectionEnd: Int = 0,
    val isSelected: Boolean = false,
    val selectedText: String = "",
    val isComposingIme: Boolean = false,
    val revision: Long = 0L
)

/**
 * Pure Kotlin diagnostic entry model used by the multi-channel merger so red-link validation,
 * offline WikiLint, and template static-analysis diagnostics coexist cleanly without overwriting
 * each other.
 */
@Immutable
data class MergedEditorDiagnostic(
    val channel: DiagnosticChannel,
    val startOffset: Int,
    val endOffset: Int,
    val severity: Short,
    val briefMessage: String,
    val detailedMessage: String,
    val quickfixTitle: String? = null,
    val quickfixStart: Int = 0,
    val quickfixEnd: Int = 0,
    val quickfixReplacement: String? = null
)

enum class DiagnosticChannel {
    LINKS,
    LOCAL_LINT,
    TEMPLATE_ANALYSIS
}

/**
 * Pure JVM-testable merger combining independent diagnostic channels while deduplicating
 * identical spans and preserving deterministic ordering.
 */
object EditorDiagnosticsMerger {

    fun merge(
        textLength: Int,
        channels: Map<DiagnosticChannel, List<MergedEditorDiagnostic>>
    ): List<MergedEditorDiagnostic> {
        if (textLength <= 0 || channels.isEmpty()) return emptyList()
        val combined = ArrayList<MergedEditorDiagnostic>()
        for (channel in DiagnosticChannel.entries) {
            val list = channels[channel] ?: continue
            for (d in list) {
                val start = d.startOffset.coerceIn(0, textLength)
                val end = d.endOffset.coerceIn(start, textLength)
                if (end <= start) continue
                combined.add(d.copy(startOffset = start, endOffset = end))
            }
        }
        return combined
            .distinctBy { Triple(it.startOffset, it.endOffset, it.briefMessage) }
            .sortedWith(compareBy<MergedEditorDiagnostic> { it.startOffset }.thenBy { it.severity })
    }

    fun countErrors(diagnostics: List<MergedEditorDiagnostic>): Int =
        diagnostics.count { it.severity == DiagnosticRegion.SEVERITY_ERROR }

    fun resolveLineOneBased(text: CharSequence, offset: Int): Int {
        if (text.isEmpty() || offset <= 0) return 1
        val limit = offset.coerceAtMost(text.length)
        var line = 1
        for (i in 0 until limit) {
            if (text[i] == '\n') line++
        }
        return line
    }
}

/**
 * Pure JVM-testable state machine tracking active CJK/IME pre-edit composition without getting
 * permanently wedged by Sora 0.23.7's `ComposingText.shiftOnDelete` (which leaves 0-length
 * `startIndex == endIndex >= 0` spans marked as composing) or post-commit `setComposingRegion`
 * underlines from Gboard/Sogou/OEM Chinese IMEs.
 */
internal class ImeComposingTracker {
    @Volatile
    private var activeComposing: Boolean = false

    val isComposing: Boolean
        get() = activeComposing

    fun onSetComposingText(text: CharSequence?) {
        activeComposing = !text.isNullOrEmpty()
    }

    fun onCommitText() {
        activeComposing = false
    }

    fun onFinishComposingText() {
        activeComposing = false
    }

    fun onDeleteSurroundingText() {
        activeComposing = false
    }

    fun onSetComposingRegion() {
        // Post-commit underline / prediction region is not active pinyin composition;
        // do not lock out WikiLink/Template completion because of it.
    }

    fun onResetOrProgrammaticEdit() {
        activeComposing = false
    }
}

/**
 * [CodeEditor] subclass with:
 * 1. Immediate, non-sticky IME composition tracking (`setComposingText`, `finishComposingText`,
 *    `commitText`, `deleteSurroundingText`) so Chinese IME composing guards stay exact without
 *    permanently blocking WikiLink completion after accepting a completion item.
 * 2. Native `highlightSelectionMatches` via `computeMatchedPositions` without interfering with
 *    `editorSearcher`.
 */
private class ThbSoraCodeEditor(
    context: Context,
    private val onImeCompositionEvent: () -> Unit
) : CodeEditor(context) {

    @Volatile
    var highlightSelectionMatchesEnabled: Boolean = true

    val imeComposingTracker = ImeComposingTracker()

    fun isActivelyComposingIme(): Boolean = imeComposingTracker.isComposing

    fun resetImeComposingState() {
        imeComposingTracker.onResetOrProgrammaticEdit()
    }

    override fun computeMatchedPositions(line: Int, positions: LongArrayList) {
        super.computeMatchedPositions(line, positions)
        if (positions.size() > 0 || !highlightSelectionMatchesEnabled) return
        val cur = cursor ?: return
        if (!cur.isSelected || cur.leftLine != cur.rightLine) return
        val contentLine = runCatching { text.getLine(cur.leftLine) }.getOrNull() ?: return
        val leftCol = cur.leftColumn.coerceIn(0, contentLine.length)
        val rightCol = cur.rightColumn.coerceIn(leftCol, contentLine.length)
        if (rightCol <= leftCol) return
        val needle = contentLine.subSequence(leftCol, rightCol).toString()
        if (!WikitextSelectionMatcher.isEligibleSelection(needle)) return
        val targetLine = runCatching { text.getLine(line) }.getOrNull() ?: return
        val ranges = WikitextSelectionMatcher.findLineMatches(targetLine, needle)
        for (range in ranges) {
            positions.add(IntPair.pack(range.first, range.last + 1))
        }
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        imeComposingTracker.onResetOrProgrammaticEdit()
        val base = super.onCreateInputConnection(outAttrs) ?: return null
        return object : InputConnectionWrapper(base, false) {
            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                imeComposingTracker.onSetComposingText(text)
                return super.setComposingText(text, newCursorPosition).also {
                    onImeCompositionEvent()
                }
            }

            override fun finishComposingText(): Boolean {
                imeComposingTracker.onFinishComposingText()
                return super.finishComposingText().also {
                    onImeCompositionEvent()
                }
            }

            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                imeComposingTracker.onCommitText()
                return super.commitText(text, newCursorPosition).also {
                    onImeCompositionEvent()
                }
            }

            override fun setComposingRegion(start: Int, end: Int): Boolean {
                imeComposingTracker.onSetComposingRegion()
                return super.setComposingRegion(start, end).also {
                    onImeCompositionEvent()
                }
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                imeComposingTracker.onDeleteSurroundingText()
                return super.deleteSurroundingText(beforeLength, afterLength).also {
                    onImeCompositionEvent()
                }
            }

            override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean {
                imeComposingTracker.onDeleteSurroundingText()
                return super.deleteSurroundingTextInCodePoints(beforeLength, afterLength).also {
                    onImeCompositionEvent()
                }
            }

            override fun endBatchEdit(): Boolean {
                return super.endBatchEdit().also { stillInBatch ->
                    if (!stillInBatch) {
                        onImeCompositionEvent()
                    }
                }
            }
        }
    }
}

/**
 * Lifecycle-safe owner of a single Sora [CodeEditor] instance powered by [WikitextSimpleLanguage]
 * and [WikitextMd3ColorScheme].
 *
 * Guarantees:
 * - Preserves Undo/Redo stack, cursor position, scroll state, and fold state across Edit / Preview / Diff
 *   tab switches and non-destructive overlay jumps.
 * - Always expands active folds via [foldManager] before reporting canonical Wikitext via [onUserTextChanged]
 *   so Preview, Diff, Draft persistence, and Publish are 100% lossless.
 * - Merges link diagnostics, local WikiLint diagnostics, and template static-analysis diagnostics in a
 *   single [DiagnosticsContainer] without overwriting one another.
 */
@Stable
class WikitextEditorController(
    context: Context,
    initialColorScheme: ColorScheme,
    initialDark: Boolean,
    initialFontScale: Float,
    initialEditFont: WikiEditFont = WikiEditFont.MONOSPACE,
    initialSiteInfo: WikitextSiteInfo = WikitextSiteInfo.BUILTIN_FALLBACK,
    initialLocalPrefs: LocalEditorPreferences = LocalEditorPreferences(),
    private val onUserTextChanged: (String) -> Unit,
    private val onJumpShortcutTriggered: () -> Unit = {},
    private val onFindShortcutTriggered: (openReplace: Boolean) -> Unit = {},
    private val onLongPressAtOffset: (Int) -> Unit = {}
) {
    private val contextSyncRunnable = Runnable { syncCursorSnapshot() }
    private val structureRefreshRunnable = Runnable { refreshStructuralBlocksAndSticky() }

    private val thbEditor = ThbSoraCodeEditor(context) {
        scheduleContextSync()
    }
    val editor: CodeEditor = thbEditor

    val foldManager = WikitextFoldManager()

    private var md3ColorScheme: WikitextMd3ColorScheme? = null
    private var wikitextLanguage: WikitextSimpleLanguage? = null
    private var luaLanguage: ScribuntoLuaLanguage? = null
    private var jsonLanguage: JsonSoraLanguage? = null
    private var activeDocumentMode: EditorDocumentMode = EditorDocumentMode.WIKITEXT
    private val receipts = mutableListOf<SubscriptionReceipt<*>>()

    private var currentLocalPrefs: LocalEditorPreferences = initialLocalPrefs
    private var currentSiteInfo: WikitextSiteInfo = initialSiteInfo
    private var imeFocusMode: Boolean = false

    // Multi-channel diagnostic cache keyed by DiagnosticChannel + document text snapshot
    private val channelDiagnostics = LinkedHashMap<DiagnosticChannel, List<MergedEditorDiagnostic>>()
    private val channelExpectedText = HashMap<DiagnosticChannel, String>()

    @Volatile
    private var suppressChangeCallbacks = false

    @Volatile
    private var isApplyingAutoClose = false

    @Volatile
    private var released = false

    val isReleased: Boolean
        get() = released

    private var lastAppliedThemeSignature: Int = 0
    private var snapshotRevision: Long = 0L
    private var cachedContentRef: Any? = null
    private var cachedDocumentVersion: Long = Long.MIN_VALUE
    private var cachedDocumentText: String = ""
    private var lastSelectionNeedle: String = ""

    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set
    var cursorLine by mutableIntStateOf(1)
        private set
    var cursorColumn by mutableIntStateOf(1)
        private set
    var cursorSnapshot by mutableStateOf(EditorCursorSnapshot())
        private set
    var activeFoldCount by mutableIntStateOf(0)
        private set
    var firstVisibleLine by mutableIntStateOf(0)
        private set
    var scannedBlocks by mutableStateOf<List<WikitextFoldableBlock>>(emptyList())
        private set
    var activeStickyScopes by mutableStateOf<List<WikitextFoldableBlock>>(emptyList())
        private set
    var totalDiagnosticCount by mutableIntStateOf(0)
        private set
    var errorDiagnosticCount by mutableIntStateOf(0)
        private set
    var mergedDiagnostics by mutableStateOf<List<MergedEditorDiagnostic>>(emptyList())
        private set
    var searchMatchCount by mutableIntStateOf(0)
        private set
    var searchCurrentIndex by mutableIntStateOf(-1)
        private set
    var searchRegexError by mutableStateOf(false)
        private set
    var hasActiveSearch by mutableStateOf(false)
        private set

    init {
        configureEditorSurface(initialFontScale, initialEditFont, initialLocalPrefs)
        setupWikitextEngine(initialColorScheme, initialDark, initialSiteInfo, initialLocalPrefs)
        subscribeEditorEvents()
    }

    private fun configureEditorSurface(
        fontScale: Float,
        editFont: WikiEditFont,
        prefs: LocalEditorPreferences
    ) {
        runCatching {
            editor.apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setLineSpacing(0f, 1.30f)
                typefaceText = editFont.toAndroidTypeface(editor.context)
                typefaceLineNumber = loadMapleMonoTypeface(editor.context)
                setTextSize((14.5f * fontScale).coerceIn(12f, 21f))
                isUndoEnabled = true
                isEditable = true
                searcher.setCyclicJumping(true)
                diagnosticIndicatorStyle = DiagnosticIndicatorStyle.WAVY_LINE
                getComponent(EditorAutoCompletion::class.java).isEnabled = false
                props.autoIndent = false
                props.stickyScrollMaxLines = 1
                props.stickyScrollPreferInnerScope = false
                props.stickyScrollAutoCollapse = true
            }
            applyLocalPreferencesInternal(prefs)
        }
    }

    private fun setupWikitextEngine(
        colorScheme: ColorScheme,
        isDark: Boolean,
        siteInfo: WikitextSiteInfo,
        prefs: LocalEditorPreferences
    ) {
        runCatching {
            val scheme = WikitextMd3ColorScheme(colorScheme, isDark)
            val lang = WikitextSimpleLanguage(
                initialSiteInfo = siteInfo,
                initialAutoCloseEnabled = prefs.autoCloseBracketsAndTags,
                initialHighlightSpecialChars = prefs.showInvisibleChars,
                initialEnableColorPreview = prefs.enableColorPreview
            )
            editor.colorScheme = scheme
            editor.setEditorLanguage(lang)
            md3ColorScheme = scheme
            wikitextLanguage = lang
            lastAppliedThemeSignature = computeThemeSignature(colorScheme, isDark)
        }
    }

    fun updateDocumentMode(mode: EditorDocumentMode) {
        if (released || activeDocumentMode == mode) return
        activeDocumentMode = mode
        runCatching {
            when (mode) {
                EditorDocumentMode.SCRIBUNTO_LUA -> {
                    val lang = luaLanguage ?: ScribuntoLuaLanguage().also { luaLanguage = it }
                    editor.setEditorLanguage(lang)
                    editor.props.autoIndent = true
                    scannedBlocks = emptyList()
                    activeStickyScopes = emptyList()
                }
                EditorDocumentMode.JSON -> {
                    val lang = jsonLanguage ?: JsonSoraLanguage().also { jsonLanguage = it }
                    editor.setEditorLanguage(lang)
                    editor.props.autoIndent = true
                    scannedBlocks = emptyList()
                    activeStickyScopes = emptyList()
                }
                EditorDocumentMode.WIKITEXT -> {
                    wikitextLanguage?.let { editor.setEditorLanguage(it) }
                    editor.props.autoIndent = false
                    scheduleStructureRefresh()
                }
            }
        }
    }

    private fun subscribeEditorEvents() {
        runCatching {
            receipts += editor.subscribeEvent(ContentChangeEvent::class.java) { event, _ ->
                if (released) return@subscribeEvent
                // Always invalidate before reading: Sora's Content.replace() increments
                // documentVersion once before firing both ACTION_DELETE and ACTION_INSERT.
                invalidateLiveTextCache()
                refreshToolbarMetrics()
                if (!suppressChangeCallbacks) {
                    val liveDisplay = readLiveTextCached()
                    // Handle safe post-insert auto-closing (`>` closing tags & `{{{` upgrade) — Wikitext only
                    if (activeDocumentMode == EditorDocumentMode.WIKITEXT &&
                        !isApplyingAutoClose &&
                        currentLocalPrefs.autoCloseBracketsAndTags &&
                        event.action == ContentChangeEvent.ACTION_INSERT &&
                        event.changedText.length == 1
                    ) {
                        val autoClose = WikitextAutoCloseEngine.computeAutoCloseAfterInsert(
                            textAfterInsert = liveDisplay,
                            insertStart = event.changeStart.index,
                            insertedText = event.changedText,
                            isComposingIme = thbEditor.isActivelyComposingIme(),
                            extensionTags = currentSiteInfo.extensionTags
                        )
                        if (autoClose != null) {
                            isApplyingAutoClose = true
                            try {
                                val content = editor.text
                                val safePos = autoClose.insertOffset.coerceIn(0, content.length)
                                val posObj = content.indexer.getCharPosition(safePos)
                                content.beginBatchEdit()
                                try {
                                    content.insert(posObj.line, posObj.column, autoClose.textToInsert)
                                } finally {
                                    content.endBatchEdit()
                                }
                                val targetPos = content.indexer.getCharPosition(
                                    autoClose.cursorOffsetAfter.coerceIn(0, content.length)
                                )
                                editor.setSelection(targetPos.line, targetPos.column)
                            } finally {
                                isApplyingAutoClose = false
                            }
                            return@subscribeEvent
                        }
                    }

                    activeFoldCount = foldManager.syncWithDisplayText(liveDisplay)
                    val canonicalText = foldManager.expandAll(liveDisplay)
                    onUserTextChanged(canonicalText)
                    scheduleContextSync()
                    scheduleStructureRefresh()
                }
            }

            receipts += editor.subscribeEvent(SelectionChangeEvent::class.java) { event, _ ->
                if (released) return@subscribeEvent
                if (event.cause == SelectionChangeEvent.CAUSE_TAP ||
                    event.cause == SelectionChangeEvent.CAUSE_LONG_PRESS ||
                    event.cause == SelectionChangeEvent.CAUSE_SEARCH
                ) {
                    thbEditor.resetImeComposingState()
                }
                refreshToolbarMetrics()
                if (hasActiveSearch) {
                    refreshSearchMetrics()
                }
                if (currentLocalPrefs.highlightSelectionMatches) {
                    val sel = getSelectedText()
                    if (sel != lastSelectionNeedle) {
                        lastSelectionNeedle = sel
                        editor.invalidate()
                    }
                }
                if (!suppressChangeCallbacks) {
                    scheduleContextSync()
                }
            }

            receipts += editor.subscribeEvent(LongPressEvent::class.java) { event, _ ->
                if (released) return@subscribeEvent
                if (event.motionRegion == EditorMotionEvent.REGION_TEXT &&
                    event.motionBound == EditorMotionEvent.IN_BOUND
                ) {
                    thbEditor.resetImeComposingState()
                    onLongPressAtOffset(event.index)
                }
            }

            receipts += editor.subscribeEvent(ScrollEvent::class.java) { _, _ ->
                if (released) return@subscribeEvent
                val topLine = runCatching { editor.firstVisibleLine }.getOrDefault(0)
                if (topLine != firstVisibleLine) {
                    firstVisibleLine = topLine
                    if (currentLocalPrefs.stickyScroll) {
                        activeStickyScopes = WikitextBlockScanner.findStickyScopes(scannedBlocks, topLine, maxScopes = 2)
                    }
                }
            }

            receipts += editor.subscribeEvent(PublishSearchResultEvent::class.java) { _, _ ->
                if (released) return@subscribeEvent
                refreshSearchMetrics()
            }

            receipts += editor.subscribeEvent(KeyBindingEvent::class.java) { event, _ ->
                if (released || !editor.isEditable) return@subscribeEvent
                if (handleExternalKeyboardShortcut(event)) {
                    event.intercept()
                }
            }
        }
    }

    private fun handleExternalKeyboardShortcut(event: KeyBindingEvent): Boolean {
        val ctrl = event.isCtrlPressed
        val shift = event.isShiftPressed
        val keyCode = event.keyCode
        return when {
            ctrl && !shift && keyCode == KeyEvent.KEYCODE_F -> {
                onFindShortcutTriggered(false)
                true
            }
            ctrl && !shift && keyCode == KeyEvent.KEYCODE_H -> {
                onFindShortcutTriggered(true)
                true
            }
            ctrl && !shift && keyCode == KeyEvent.KEYCODE_B -> {
                insertOrWrap("'''", "'''")
                true
            }
            ctrl && !shift && keyCode == KeyEvent.KEYCODE_I -> {
                insertOrWrap("''", "''")
                true
            }
            ctrl && shift && keyCode == KeyEvent.KEYCODE_X -> {
                insertOrWrap("<s>", "</s>")
                true
            }
            ctrl && !shift && keyCode == KeyEvent.KEYCODE_K -> {
                insertOrWrap("[[", "]]")
                true
            }
            ctrl && !shift && keyCode == KeyEvent.KEYCODE_SLASH -> {
                insertOrWrap("<!-- ", " -->")
                true
            }
            ctrl && shift && keyCode == KeyEvent.KEYCODE_R -> {
                insertOrWrap("<ref>", "</ref>")
                true
            }
            ctrl && !shift && keyCode in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_4 -> {
                val level = (keyCode - KeyEvent.KEYCODE_1) + 2 // Ctrl+1 -> H2 (==), Ctrl+2 -> H3 (===)...
                toggleHeadingLevelAtCursor(level)
                true
            }
            (ctrl && shift && keyCode == KeyEvent.KEYCODE_O) || keyCode == KeyEvent.KEYCODE_F12 -> {
                onJumpShortcutTriggered()
                true
            }
            else -> false
        }
    }

    private fun scheduleContextSync() {
        if (released) return
        editor.removeCallbacks(contextSyncRunnable)
        editor.post(contextSyncRunnable)
    }

    private fun scheduleStructureRefresh() {
        if (released) return
        editor.removeCallbacks(structureRefreshRunnable)
        editor.postDelayed(structureRefreshRunnable, 220L)
    }

    private fun refreshStructuralBlocksAndSticky() {
        if (released) return
        if (activeDocumentMode != EditorDocumentMode.WIKITEXT) {
            scannedBlocks = emptyList()
            activeStickyScopes = emptyList()
            return
        }
        runCatching {
            val text = readLiveTextCached()
            val blocks = if (text.length <= 200_000) {
                WikitextBlockScanner.scanBlocks(text)
            } else {
                emptyList()
            }
            scannedBlocks = blocks
            val topLine = runCatching { editor.firstVisibleLine }.getOrDefault(0)
            firstVisibleLine = topLine
            activeStickyScopes = if (currentLocalPrefs.stickyScroll) {
                WikitextBlockScanner.findStickyScopes(blocks, topLine, maxScopes = 2)
            } else {
                emptyList()
            }
        }
    }

    private fun invalidateLiveTextCache() {
        cachedContentRef = null
        cachedDocumentVersion = Long.MIN_VALUE
    }

    private fun readLiveTextCached(): String {
        val content = editor.text
        val version = content.documentVersion
        if (cachedContentRef !== content || version != cachedDocumentVersion) {
            cachedDocumentText = content.toString()
            cachedContentRef = content
            cachedDocumentVersion = version
        }
        return cachedDocumentText
    }

    /**
     * Atomically flushes the final post-edit canonical text after a programmatic `content.replace`
     * batch so intermediate `ACTION_DELETE` events never leak empty/partial text to ViewModel.
     */
    private fun commitProgrammaticUserEdit() {
        invalidateLiveTextCache()
        val liveDisplay = readLiveTextCached()
        activeFoldCount = foldManager.syncWithDisplayText(liveDisplay)
        val canonicalText = foldManager.expandAll(liveDisplay)
        onUserTextChanged(canonicalText)
        refreshToolbarMetrics()
        syncCursorSnapshot()
        scheduleContextSync()
        scheduleStructureRefresh()
    }

    private fun syncCursorSnapshot() {
        if (released) return
        runCatching {
            val composing = thbEditor.isActivelyComposingIme()
            val cursor = editor.cursor
            val textStr = readLiveTextCached()
            val selStart = cursor.left.coerceIn(0, textStr.length)
            val selEnd = cursor.right.coerceIn(selStart, textStr.length)
            val selected = if (cursor.isSelected && selEnd > selStart) {
                textStr.substring(selStart, selEnd)
            } else {
                ""
            }
            snapshotRevision += 1L
            cursorSnapshot = EditorCursorSnapshot(
                text = textStr,
                cursorOffset = selStart,
                selectionEnd = selEnd,
                isSelected = cursor.isSelected,
                selectedText = selected,
                isComposingIme = composing,
                revision = snapshotRevision
            )
        }
    }

    private fun refreshToolbarMetrics() {
        if (released) return
        runCatching {
            canUndo = editor.canUndo()
            canRedo = editor.canRedo()
            val cursor = editor.cursor
            cursorLine = cursor.leftLine + 1
            cursorColumn = cursor.leftColumn + 1
        }
    }

    private fun computeThemeSignature(cs: ColorScheme, isDark: Boolean): Int {
        var h = if (isDark) 1 else 0
        h = 31 * h + cs.primary.toArgb()
        h = 31 * h + cs.secondary.toArgb()
        h = 31 * h + cs.tertiary.toArgb()
        h = 31 * h + cs.surfaceContainerLowest.toArgb()
        h = 31 * h + cs.onSurface.toArgb()
        h = 31 * h + cs.error.toArgb()
        return h
    }

    fun applyTheme(colorScheme: ColorScheme, isDark: Boolean) {
        if (released) return
        val sig = computeThemeSignature(colorScheme, isDark)
        if (sig == lastAppliedThemeSignature) return
        lastAppliedThemeSignature = sig
        runCatching {
            val scheme = md3ColorScheme
            if (scheme != null) {
                scheme.updateMd3Palette(colorScheme, isDark)
            } else {
                val created = WikitextMd3ColorScheme(colorScheme, isDark)
                md3ColorScheme = created
                editor.colorScheme = created
            }
            wikitextLanguage?.analyzeManager?.rerun()
            editor.invalidate()
        }
    }

    fun applySiteInfo(siteInfo: WikitextSiteInfo) {
        if (released) return
        currentSiteInfo = siteInfo
        runCatching {
            wikitextLanguage?.updateSiteInfo(siteInfo)
        }
    }

    fun applyLocalPreferences(prefs: LocalEditorPreferences) {
        if (released || prefs == currentLocalPrefs) return
        currentLocalPrefs = prefs
        runCatching {
            applyLocalPreferencesInternal(prefs)
            wikitextLanguage?.updateOptions(
                autoCloseEnabled = prefs.autoCloseBracketsAndTags,
                highlightSpecialChars = prefs.showInvisibleChars,
                enableColorPreview = prefs.enableColorPreview
            )
            if (!prefs.stickyScroll) {
                activeStickyScopes = emptyList()
            } else {
                activeStickyScopes = WikitextBlockScanner.findStickyScopes(scannedBlocks, firstVisibleLine, maxScopes = 2)
            }
            editor.invalidate()
        }
    }

    fun setCompactFocusMode(imeVisible: Boolean) {
        if (released || imeFocusMode == imeVisible) return
        imeFocusMode = imeVisible
        runCatching {
            editor.props.stickyScroll = currentLocalPrefs.stickyScroll && !imeFocusMode
            editor.invalidate()
        }
    }

    private fun applyLocalPreferencesInternal(prefs: LocalEditorPreferences) {
        editor.isLineNumberEnabled = prefs.showLineNumbers
        editor.setPinLineNumber(prefs.showLineNumbers)
        editor.isWordwrap = prefs.wordWrap
        editor.setHighlightCurrentLine(prefs.highlightCurrentLine)
        editor.nonPrintablePaintingFlags = if (prefs.showInvisibleChars) {
            CodeEditor.FLAG_DRAW_WHITESPACE_LEADING or
                CodeEditor.FLAG_DRAW_WHITESPACE_TRAILING or
                CodeEditor.FLAG_DRAW_WHITESPACE_INNER or
                CodeEditor.FLAG_DRAW_WHITESPACE_FOR_EMPTY_LINE or
                CodeEditor.FLAG_DRAW_LINE_SEPARATOR
        } else {
            0
        }
        editor.props.symbolPairAutoCompletion = prefs.autoCloseBracketsAndTags
        editor.isHighlightBracketPair = prefs.bracketMatching
        editor.props.highlightMatchingDelimiters = prefs.bracketMatching
        editor.props.boldMatchingDelimiters = prefs.bracketMatching
        thbEditor.highlightSelectionMatchesEnabled = prefs.highlightSelectionMatches
        editor.props.stickyScroll = prefs.stickyScroll && !imeFocusMode
        editor.isBlockLineEnabled = prefs.showIndentGuides
        editor.isHighlightCurrentBlock = prefs.showIndentGuides
        editor.props.drawSideBlockLine = prefs.showIndentGuides
    }

    fun applyFontScale(fontScale: Float) {
        if (released) return
        runCatching {
            editor.setTextSize((14.5f * fontScale).coerceIn(12f, 21f))
        }
    }

    fun applyEditFont(editFont: WikiEditFont) {
        if (released) return
        runCatching {
            val target = editFont.toAndroidTypeface(editor.context)
            if (editor.typefaceText != target) {
                editor.typefaceText = target
                editor.invalidate()
            }
        }
    }

    fun setEditable(editable: Boolean) {
        if (released) return
        runCatching {
            editor.isEditable = editable
        }
    }

    /**
     * Loads external text (from server or draft restore) into Sora Editor without echoing back
     * into the user-edit state handler. Clears any previous fold session.
     */
    fun setTextProgrammatically(newText: String) {
        if (released) return
        runCatching {
            val currentCanonical = foldManager.expandAll(readLiveTextCached())
            if (foldManager.activeFoldCount == 0 && currentCanonical == newText) {
                refreshToolbarMetrics()
                return
            }
            foldManager.clear()
            activeFoldCount = 0
            suppressChangeCallbacks = true
            try {
                editor.setText(newText)
            } finally {
                suppressChangeCallbacks = false
                invalidateLiveTextCache()
            }
            thbEditor.resetImeComposingState()
            editor.restartInput()
            val actualText = readLiveTextCached()
            refreshToolbarMetrics()
            refreshStructuralBlocksAndSticky()
            cursorSnapshot = EditorCursorSnapshot(
                text = actualText,
                cursorOffset = editor.cursor.left,
                selectionEnd = editor.cursor.right,
                isSelected = editor.cursor.isSelected,
                selectedText = "",
                isComposingIme = false,
                revision = ++snapshotRevision
            )
        }
    }

    /**
     * Replaces the entire document in a single atomic batch edit so Sora Editor's Undo/Redo stack
     * preserves the change (used by single-hunk revert in Diff mode).
     */
    fun applyUndoableFullTextChange(newText: String) {
        if (released || !editor.isEditable) return
        runCatching {
            foldManager.clear()
            activeFoldCount = 0
            val content = editor.text
            if (content.toString() == newText) {
                refreshToolbarMetrics()
                return
            }
            suppressChangeCallbacks = true
            try {
                content.beginBatchEdit()
                try {
                    content.replace(0, content.length, newText)
                } finally {
                    content.endBatchEdit()
                }
            } finally {
                suppressChangeCallbacks = false
            }
            thbEditor.resetImeComposingState()
            editor.restartInput()
            commitProgrammaticUserEdit()
        }
    }

    fun getSelectedText(): String {
        if (released) return ""
        return runCatching {
            val cursor = editor.cursor
            if (!cursor.isSelected) return ""
            val content = editor.text
            val start = cursor.left.coerceIn(0, content.length)
            val end = cursor.right.coerceIn(start, content.length)
            content.subSequence(start, end).toString()
        }.getOrDefault("")
    }

    /**
     * Returns the full lossless canonical Wikitext (expanding any active fold placeholders).
     */
    fun getCanonicalText(): String {
        if (released) return ""
        return foldManager.expandAll(readLiveTextCached())
    }

    // --- Lossless Code Folding Actions ---

    fun foldAllRefs(): Int {
        if (released || !editor.isEditable) return 0
        return runCatching {
            val currentDisplay = readLiveTextCached()
            val result = foldManager.foldAllRefs(currentDisplay)
            if (result.foldedCount <= 0) return 0
            applyFoldDisplayTransform(result.newDisplayText)
            result.foldedCount
        }.getOrDefault(0)
    }

    fun foldBlock(block: WikitextFoldableBlock): Boolean {
        if (released || !editor.isEditable) return false
        return runCatching {
            val currentDisplay = readLiveTextCached()
            val result = foldManager.foldBlock(currentDisplay, block)
            if (result.foldedCount <= 0) return false
            applyFoldDisplayTransform(result.newDisplayText)
            true
        }.getOrDefault(false)
    }

    fun unfoldById(foldId: Int): Boolean {
        if (released || !editor.isEditable) return false
        return runCatching {
            val currentDisplay = readLiveTextCached()
            val next = foldManager.unfoldById(currentDisplay, foldId)
            if (next == currentDisplay) return false
            applyFoldDisplayTransform(next)
            true
        }.getOrDefault(false)
    }

    fun unfoldAll(): Boolean {
        if (released || !editor.isEditable || foldManager.activeFoldCount == 0) return false
        return runCatching {
            val currentDisplay = readLiveTextCached()
            val expanded = foldManager.unfoldAll(currentDisplay)
            if (expanded == currentDisplay) {
                activeFoldCount = 0
                return false
            }
            applyFoldDisplayTransform(expanded)
            true
        }.getOrDefault(false)
    }

    fun findFoldAtCursor(): FoldedRegionEntry? {
        if (released || foldManager.activeFoldCount == 0) return null
        val snap = cursorSnapshot
        return foldManager.findFoldAtOffset(snap.text, snap.cursorOffset)
    }

    private fun applyFoldDisplayTransform(newDisplayText: String) {
        val content = editor.text
        val prevCursorOffset = editor.cursor.left.coerceIn(0, newDisplayText.length)
        suppressChangeCallbacks = true
        try {
            content.beginBatchEdit()
            try {
                content.replace(0, content.length, newDisplayText)
            } finally {
                content.endBatchEdit()
            }
            val pos = content.indexer.getCharPosition(prevCursorOffset.coerceIn(0, content.length))
            editor.setSelection(pos.line, pos.column)
        } finally {
            suppressChangeCallbacks = false
        }
        val live = readLiveTextCached()
        activeFoldCount = foldManager.syncWithDisplayText(live)
        thbEditor.resetImeComposingState()
        editor.restartInput()
        refreshToolbarMetrics()
        refreshStructuralBlocksAndSticky()
        syncCursorSnapshot()
    }

    // --- Navigation & Formatting ---

    fun jumpToLine(lineZeroBased: Int) {
        if (released) return
        runCatching {
            val safeLine = lineZeroBased.coerceIn(0, (editor.lineCount - 1).coerceAtLeast(0))
            editor.jumpToLine(safeLine)
            editor.setSelection(safeLine, 0)
            editor.requestFocus()
            refreshToolbarMetrics()
            scheduleContextSync()
        }
    }

    fun jumpToOffset(offset: Int) {
        if (released) return
        runCatching {
            val content = editor.text
            val pos = content.indexer.getCharPosition(offset.coerceIn(0, content.length))
            editor.jumpToLine(pos.line)
            editor.setSelection(pos.line, pos.column)
            editor.requestFocus()
            refreshToolbarMetrics()
            scheduleContextSync()
        }
    }

    fun toggleHeadingLevelAtCursor(level: Int) {
        if (released || !editor.isEditable) return
        runCatching {
            val content = editor.text
            val line = editor.cursor.leftLine.coerceIn(0, (content.lineCount - 1).coerceAtLeast(0))
            val lineStart = content.getCharIndex(line, 0)
            val lineLen = content.getColumnCount(line)
            val lineEnd = lineStart + lineLen
            val rawLine = content.subSequence(lineStart, lineEnd).toString()
            val formatted = WikitextAutoCloseEngine.toggleHeadingLine(rawLine, level)
            if (formatted == rawLine) return
            suppressChangeCallbacks = true
            try {
                content.beginBatchEdit()
                try {
                    content.replace(lineStart, lineEnd, formatted)
                } finally {
                    content.endBatchEdit()
                }
            } finally {
                suppressChangeCallbacks = false
            }
            val targetOffset = (lineStart + formatted.length).coerceIn(0, content.length)
            val pos = content.indexer.getCharPosition(targetOffset)
            editor.setSelection(pos.line, pos.column)
            thbEditor.resetImeComposingState()
            editor.restartInput()
            editor.requestFocus()
            commitProgrammaticUserEdit()
        }
    }

    // --- Unified Multi-Channel Diagnostics (Links + Local WikiLint + Template Static Analysis) ---

    fun applyLinkDiagnostics(
        expectedText: String,
        scannedLinks: List<ScannedWikitextLink>,
        missingTitles: Set<String>
    ) {
        if (released) return
        runCatching {
            if (editor.text.length != expectedText.length) return
            val currentText = readLiveTextCached()
            if (currentText != expectedText) return

            val entries = ArrayList<MergedEditorDiagnostic>()
            if (missingTitles.isNotEmpty() && scannedLinks.isNotEmpty()) {
                for (link in scannedLinks) {
                    if (link.normalizedTitle !in missingTitles) continue
                    val severity = if (link.isFile) {
                        DiagnosticRegion.SEVERITY_WARNING
                    } else {
                        DiagnosticRegion.SEVERITY_ERROR
                    }
                    val cleanDisplay = if (link.isFile) {
                        link.normalizedTitle.removePrefix("File:")
                    } else {
                        link.normalizedTitle
                    }
                    entries.add(
                        MergedEditorDiagnostic(
                            channel = DiagnosticChannel.LINKS,
                            startOffset = link.startIndex,
                            endOffset = link.endIndex,
                            severity = severity,
                            briefMessage = if (link.isFile) "缺失文件：$cleanDisplay" else "红链：$cleanDisplay",
                            detailedMessage = if (link.isFile) {
                                "THBWiki 暂未找到文件「$cleanDisplay」，请核对文件名或确认是否尚待上传。"
                            } else {
                                "词条「$cleanDisplay」在 THBWiki 上尚未创建（红链）。"
                            }
                        )
                    )
                }
            }
            channelDiagnostics[DiagnosticChannel.LINKS] = entries
            channelExpectedText[DiagnosticChannel.LINKS] = expectedText
            rebuildMergedDiagnostics(currentText)
        }
    }

    fun applyLocalLintDiagnostics(
        expectedText: String,
        issues: List<WikitextLintIssue>
    ) {
        applyLintChannelDiagnostics(DiagnosticChannel.LOCAL_LINT, expectedText, issues)
    }

    fun applyTemplateDiagnostics(
        expectedText: String,
        issues: List<WikitextLintIssue>
    ) {
        applyLintChannelDiagnostics(DiagnosticChannel.TEMPLATE_ANALYSIS, expectedText, issues)
    }

    private fun applyLintChannelDiagnostics(
        channel: DiagnosticChannel,
        expectedText: String,
        issues: List<WikitextLintIssue>
    ) {
        if (released) return
        runCatching {
            if (editor.text.length != expectedText.length) return
            val currentText = readLiveTextCached()
            if (currentText != expectedText) return
            channelDiagnostics[channel] = issues.map { issue ->
                MergedEditorDiagnostic(
                    channel = channel,
                    startOffset = issue.startOffset,
                    endOffset = issue.endOffset,
                    severity = when (issue.severity) {
                        WikitextLintSeverity.ERROR -> DiagnosticRegion.SEVERITY_ERROR
                        WikitextLintSeverity.WARNING -> DiagnosticRegion.SEVERITY_WARNING
                        WikitextLintSeverity.INFO -> DiagnosticRegion.SEVERITY_TYPO
                    },
                    briefMessage = issue.briefMessage,
                    detailedMessage = issue.detailedMessage,
                    quickfixTitle = issue.quickfix?.title,
                    quickfixStart = issue.quickfix?.replaceStart ?: 0,
                    quickfixEnd = issue.quickfix?.replaceEnd ?: 0,
                    quickfixReplacement = issue.quickfix?.replacement
                )
            }
            channelExpectedText[channel] = expectedText
            rebuildMergedDiagnostics(currentText)
        }
    }

    fun clearDiagnosticChannel(channel: DiagnosticChannel) {
        if (released) return
        runCatching {
            channelDiagnostics.remove(channel)
            channelExpectedText.remove(channel)
            rebuildMergedDiagnostics(readLiveTextCached())
        }
    }

    fun clearDiagnostics() {
        if (released) return
        runCatching {
            channelDiagnostics.clear()
            channelExpectedText.clear()
            mergedDiagnostics = emptyList()
            totalDiagnosticCount = 0
            errorDiagnosticCount = 0
            editor.diagnostics = null
        }
    }

    fun applyQuickfix(diagnostic: MergedEditorDiagnostic) {
        val replacement = diagnostic.quickfixReplacement ?: return
        applyCompletionReplacement(
            replaceStart = diagnostic.quickfixStart,
            replaceEnd = diagnostic.quickfixEnd,
            insertion = replacement,
            cursorOffsetInInsertion = replacement.length
        )
    }

    private fun rebuildMergedDiagnostics(currentText: String) {
        // Keep only channels whose snapshot still matches currentText
        val activeChannels = LinkedHashMap<DiagnosticChannel, List<MergedEditorDiagnostic>>()
        for ((ch, list) in channelDiagnostics) {
            if (channelExpectedText[ch] == currentText && list.isNotEmpty()) {
                activeChannels[ch] = list
            }
        }
        val merged = EditorDiagnosticsMerger.merge(currentText.length, activeChannels)
        mergedDiagnostics = merged
        totalDiagnosticCount = merged.size
        errorDiagnosticCount = EditorDiagnosticsMerger.countErrors(merged)
        if (merged.isEmpty()) {
            editor.diagnostics = null
            return
        }
        val docVer = editor.text.documentVersion
        val container = DiagnosticsContainer()
        var nextId = 1L
        for (item in merged) {
            val quickfixes = if (!item.quickfixTitle.isNullOrBlank() && item.quickfixReplacement != null) {
                val title = item.quickfixTitle
                val rStart = item.quickfixStart
                val rEnd = item.quickfixEnd
                val rep = item.quickfixReplacement
                listOf(
                    Quickfix(title, docVer) {
                        applyCompletionReplacement(
                            replaceStart = rStart,
                            replaceEnd = rEnd,
                            insertion = rep,
                            cursorOffsetInInsertion = rep.length
                        )
                    }
                )
            } else {
                emptyList()
            }
            val detail = DiagnosticDetail(
                briefMessage = item.briefMessage,
                detailedMessage = item.detailedMessage,
                quickfixes = quickfixes
            )
            container.addDiagnostic(
                DiagnosticRegion(item.startOffset, item.endOffset, item.severity, nextId++, detail)
            )
        }
        editor.diagnostics = container
    }

    // --- Completions & Edits ---

    fun applyCompletion(
        expectedContext: WikitextCursorContext,
        item: EditorCompletionItem
    ) {
        if (released || !editor.isEditable || thbEditor.isActivelyComposingIme()) return
        runCatching {
            val cursor = editor.cursor
            if (cursor.isSelected) return
            val liveText = readLiveTextCached()
            val liveCtx = detectWikitextCursorContext(
                text = liveText,
                cursorIndex = cursor.left,
                isComposingIme = false
            ) ?: return
            if (liveCtx::class != expectedContext::class) return
            if (liveCtx is WikitextCursorContext.TemplateParam &&
                expectedContext is WikitextCursorContext.TemplateParam &&
                liveCtx.templateName != expectedContext.templateName
            ) {
                return
            }
            val (insertion, cursorOffset) = computeCompletionInsertion(
                context = liveCtx,
                item = item,
                fullText = liveText
            )
            if (insertion.isNotEmpty()) {
                applyCompletionReplacement(
                    replaceStart = liveCtx.replaceStart,
                    replaceEnd = liveCtx.replaceEnd,
                    insertion = insertion,
                    cursorOffsetInInsertion = cursorOffset
                )
            }
        }
    }

    fun applyCompletionReplacement(
        replaceStart: Int,
        replaceEnd: Int,
        insertion: String,
        cursorOffsetInInsertion: Int = insertion.length
    ) {
        if (released || !editor.isEditable || thbEditor.isActivelyComposingIme()) return
        runCatching {
            val content = editor.text
            val safeStart = replaceStart.coerceIn(0, content.length)
            val safeEnd = replaceEnd.coerceIn(safeStart, content.length)
            suppressChangeCallbacks = true
            try {
                content.beginBatchEdit()
                try {
                    content.replace(safeStart, safeEnd, insertion)
                } finally {
                    content.endBatchEdit()
                }
            } finally {
                suppressChangeCallbacks = false
            }
            val targetOffset = (safeStart + cursorOffsetInInsertion).coerceIn(0, content.length)
            val pos = content.indexer.getCharPosition(targetOffset)
            editor.setSelection(pos.line, pos.column)
            // Always reset both Sora's internal ComposingText and Android IME state after
            // programmatic replacement so subsequent `[[...` completions never wedge permanently.
            thbEditor.resetImeComposingState()
            editor.restartInput()
            editor.requestFocus()
            commitProgrammaticUserEdit()
        }
    }

    fun insertOrWrap(prefix: String, suffix: String = "") {
        if (released || !editor.isEditable) return
        runCatching {
            val cursor = editor.cursor
            if (cursor.isSelected && suffix.isNotEmpty()) {
                val content = editor.text
                val selected = runCatching {
                    content.subSequence(cursor.left, cursor.right).toString()
                }.getOrDefault("")
                val wrapped = prefix + selected + suffix
                editor.insertText(wrapped, wrapped.length)
            } else {
                val combined = prefix + suffix
                val cursorPos = prefix.length.coerceIn(0, combined.length)
                editor.insertText(combined, cursorPos)
            }
            thbEditor.resetImeComposingState()
            editor.restartInput()
            editor.requestFocus()
            refreshToolbarMetrics()
            syncCursorSnapshot()
            scheduleContextSync()
        }
    }

    fun undo() {
        if (released || !editor.isEditable) return
        runCatching {
            if (editor.canUndo()) {
                editor.undo()
                refreshToolbarMetrics()
                scheduleContextSync()
                scheduleStructureRefresh()
            }
        }
    }

    fun redo() {
        if (released || !editor.isEditable) return
        runCatching {
            if (editor.canRedo()) {
                editor.redo()
                refreshToolbarMetrics()
                scheduleContextSync()
                scheduleStructureRefresh()
            }
        }
    }

    fun updateSearch(
        query: String,
        matchCase: Boolean,
        useRegex: Boolean,
        wholeWord: Boolean
    ) {
        if (released) return
        if (query.isEmpty()) {
            stopSearch()
            return
        }
        if (useRegex) {
            try {
                Pattern.compile(query)
            } catch (_: PatternSyntaxException) {
                runCatching { editor.searcher.stopSearch() }
                hasActiveSearch = false
                searchMatchCount = 0
                searchCurrentIndex = -1
                searchRegexError = true
                return
            }
        }
        val searchType = when {
            useRegex -> EditorSearcher.SearchOptions.TYPE_REGULAR_EXPRESSION
            wholeWord -> EditorSearcher.SearchOptions.TYPE_WHOLE_WORD
            else -> EditorSearcher.SearchOptions.TYPE_NORMAL
        }
        searchRegexError = false
        hasActiveSearch = true
        runCatching {
            editor.searcher.search(
                query,
                EditorSearcher.SearchOptions(searchType, !matchCase)
            )
            refreshSearchMetrics()
        }.onFailure {
            searchRegexError = useRegex
            hasActiveSearch = false
            searchMatchCount = 0
            searchCurrentIndex = -1
        }
    }

    fun stopSearch() {
        if (released) return
        runCatching { editor.searcher.stopSearch() }
        hasActiveSearch = false
        searchMatchCount = 0
        searchCurrentIndex = -1
        searchRegexError = false
    }

    fun gotoNextSearchMatch(): Boolean {
        if (released || !hasActiveSearch) return false
        return runCatching {
            val searcher = editor.searcher
            if (!searcher.hasQuery()) return@runCatching false
            val moved = searcher.gotoNext()
            refreshSearchMetrics()
            moved
        }.getOrDefault(false)
    }

    fun gotoPreviousSearchMatch(): Boolean {
        if (released || !hasActiveSearch) return false
        return runCatching {
            val searcher = editor.searcher
            if (!searcher.hasQuery()) return@runCatching false
            val moved = searcher.gotoPrevious()
            refreshSearchMetrics()
            moved
        }.getOrDefault(false)
    }

    fun replaceCurrentSearchMatch(replacement: String): Boolean {
        if (released || !editor.isEditable || !hasActiveSearch) return false
        return runCatching {
            val searcher = editor.searcher
            if (!searcher.hasQuery() || searcher.matchedPositionCount <= 0) return@runCatching false
            if (!searcher.isMatchedPositionSelected()) {
                if (!searcher.gotoNext()) return@runCatching false
            }
            searcher.replaceCurrentMatch(replacement)
            refreshToolbarMetrics()
            refreshSearchMetrics()
            true
        }.getOrDefault(false)
    }

    fun replaceAllSearchMatches(replacement: String): Boolean {
        if (released || !editor.isEditable || !hasActiveSearch) return false
        return runCatching {
            val searcher = editor.searcher
            if (!searcher.hasQuery() || searcher.matchedPositionCount <= 0) return@runCatching false
            searcher.replaceAll(replacement) {
                refreshToolbarMetrics()
                refreshSearchMetrics()
            }
            true
        }.getOrDefault(false)
    }

    private fun refreshSearchMetrics() {
        if (released) return
        runCatching {
            val searcher = editor.searcher
            if (!searcher.hasQuery()) {
                searchMatchCount = 0
                searchCurrentIndex = -1
                return
            }
            searchMatchCount = searcher.matchedPositionCount.coerceAtLeast(0)
            searchCurrentIndex = searcher.currentMatchedPositionIndex
        }
    }

    fun release() {
        if (released) return
        released = true
        runCatching { editor.searcher.stopSearch() }
        editor.removeCallbacks(contextSyncRunnable)
        editor.removeCallbacks(structureRefreshRunnable)
        receipts.forEach { runCatching { it.unsubscribe() } }
        receipts.clear()
        foldManager.clear()
        channelDiagnostics.clear()
        channelExpectedText.clear()
        runCatching { (editor.parent as? ViewGroup)?.removeView(editor) }
        runCatching { editor.setEditorLanguage(null) }
        runCatching { wikitextLanguage?.destroy() }
        wikitextLanguage = null
        md3ColorScheme = null
        runCatching { editor.release() }
    }
}

private fun WikiEditFont.toAndroidTypeface(context: Context): Typeface = when (this) {
    WikiEditFont.MONOSPACE -> loadMapleMonoTypeface(context)
    WikiEditFont.SANS_SERIF -> Typeface.SANS_SERIF
    WikiEditFont.SERIF -> Typeface.SERIF
}

@Composable
fun rememberWikitextEditorController(
    fontScale: Float,
    editFont: WikiEditFont = WikiEditFont.MONOSPACE,
    siteInfo: WikitextSiteInfo = WikitextSiteInfo.BUILTIN_FALLBACK,
    localPrefs: LocalEditorPreferences = LocalEditorPreferences(),
    onUserTextChanged: (String) -> Unit,
    onJumpShortcutTriggered: () -> Unit = {},
    onFindShortcutTriggered: (openReplace: Boolean) -> Unit = {},
    onLongPressAtOffset: (Int) -> Unit = {}
): WikitextEditorController {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val isDark = LocalThbDarkTheme.current
    val latestCallback by rememberUpdatedState(onUserTextChanged)
    val latestJumpCallback by rememberUpdatedState(onJumpShortcutTriggered)
    val latestFindCallback by rememberUpdatedState(onFindShortcutTriggered)
    val latestLongPressCallback by rememberUpdatedState(onLongPressAtOffset)

    val controller = remember {
        WikitextEditorController(
            context = context,
            initialColorScheme = colorScheme,
            initialDark = isDark,
            initialFontScale = fontScale,
            initialEditFont = editFont,
            initialSiteInfo = siteInfo,
            initialLocalPrefs = localPrefs,
            onUserTextChanged = { latestCallback(it) },
            onJumpShortcutTriggered = { latestJumpCallback() },
            onFindShortcutTriggered = { latestFindCallback(it) },
            onLongPressAtOffset = { latestLongPressCallback(it) }
        )
    }

    LaunchedEffect(colorScheme, isDark) {
        controller.applyTheme(colorScheme, isDark)
    }

    LaunchedEffect(siteInfo) {
        controller.applySiteInfo(siteInfo)
    }

    LaunchedEffect(localPrefs) {
        controller.applyLocalPreferences(localPrefs)
    }

    LaunchedEffect(fontScale) {
        controller.applyFontScale(fontScale)
    }

    LaunchedEffect(editFont) {
        controller.applyEditFont(editFont)
    }

    DisposableEffect(controller) {
        onDispose {
            controller.release()
        }
    }

    return controller
}

@Composable
fun WikitextSoraEditorView(
    controller: WikitextEditorController,
    modifier: Modifier = Modifier
) {
    if (controller.isReleased) return
    AndroidView(
        factory = {
            val view = controller.editor
            (view.parent as? ViewGroup)?.removeView(view)
            view
        },
        update = { view ->
            if (!controller.isReleased && view.parent == null) {
                view.requestLayout()
            }
        },
        onRelease = { view ->
            // Detach cleanly without releasing Sora Editor so Edit/Preview/Diff switches preserve undo stack
            (view.parent as? ViewGroup)?.removeView(view)
        },
        modifier = modifier.fillMaxSize()
    )
}
