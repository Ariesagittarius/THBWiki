package cc.thbwiki.reader.ui.components.editor

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cc.thbwiki.reader.data.editor.ActiveParserFunctionContext
import cc.thbwiki.reader.data.editor.WikitextJumpKind
import cc.thbwiki.reader.data.editor.WikitextJumpTarget
import cc.thbwiki.reader.data.editor.WikitextJumpTargetResolver
import cc.thbwiki.reader.data.editor.WikitextParserFunctionCallContextResolver
import cc.thbwiki.reader.data.editor.WikitextSiteInfo
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily
import cc.thbwiki.reader.ui.theme.loadMapleMonoTypeface
import io.github.rosemoe.sora.event.SelectionChangeEvent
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
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.SymbolPairMatch
import io.github.rosemoe.sora.widget.component.EditorAutoCompletion
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

/**
 * Lightweight native Lua [Language] for read-only Sora Editor module inspection.
 */
internal class LuaSimpleLanguage : Language {

    private val analyzer = LuaAnalyzeManager()

    override fun getAnalyzeManager(): AnalyzeManager = analyzer

    override fun getInterruptionLevel(): Int = Language.INTERRUPTION_LEVEL_SLIGHT

    override fun requireAutoComplete(
        content: ContentReference,
        position: CharPosition,
        publisher: CompletionPublisher,
        extraArguments: Bundle
    ) = Unit

    override fun getIndentAdvance(content: ContentReference, line: Int, column: Int): Int = 0

    override fun useTab(): Boolean = false

    override fun getFormatter(): Formatter = EmptyLanguage.EmptyFormatter.INSTANCE

    override fun getSymbolPairs(): SymbolPairMatch = SymbolPairMatch.DefaultSymbolPairs()

    override fun getNewlineHandlers(): Array<NewlineHandler> = emptyArray()

    override fun destroy() {
        analyzer.destroy()
    }

    private class LuaAnalyzeManager : SimpleAnalyzeManager<Unit>() {
        override fun analyze(text: StringBuilder, delegate: Delegate<Unit>): Styles {
            val styles = Styles()
            val spans = MappedSpans.Builder()
            val src = text.toString()
            val lines = src.split('\n')
            var inBlockComment = false

            for (lineIdx in lines.indices) {
                if (delegate.isCancelled) break
                val line = lines[lineIdx]
                val n = line.length
                var i = 0
                if (n == 0) {
                    spans.addNormalIfNull()
                    continue
                }
                while (i < n) {
                    if (inBlockComment) {
                        val end = line.indexOf("]]", i)
                        if (end >= 0) {
                            spans.addIfNeeded(lineIdx, i, TextStyle.makeStyle(EditorColorScheme.COMMENT, 0, false, true, false))
                            i = end + 2
                            inBlockComment = false
                        } else {
                            spans.addIfNeeded(lineIdx, i, TextStyle.makeStyle(EditorColorScheme.COMMENT, 0, false, true, false))
                            i = n
                        }
                        continue
                    }
                    val ch = line[i]
                    if (ch == '-' && i + 1 < n && line[i + 1] == '-') {
                        if (i + 3 < n && line[i + 2] == '[' && line[i + 3] == '[') {
                            val end = line.indexOf("]]", i + 4)
                            spans.addIfNeeded(lineIdx, i, TextStyle.makeStyle(EditorColorScheme.COMMENT, 0, false, true, false))
                            if (end >= 0) {
                                i = end + 2
                            } else {
                                inBlockComment = true
                                i = n
                            }
                        } else {
                            spans.addIfNeeded(lineIdx, i, TextStyle.makeStyle(EditorColorScheme.COMMENT, 0, false, true, false))
                            i = n
                        }
                        continue
                    }
                    if (ch == '"' || ch == '\'') {
                        val start = i
                        i++
                        while (i < n) {
                            if (line[i] == '\\') {
                                i += 2
                            } else if (line[i] == ch) {
                                i++
                                break
                            } else {
                                i++
                            }
                        }
                        spans.addIfNeeded(lineIdx, start, TextStyle.makeStyle(EditorColorScheme.LITERAL))
                        continue
                    }
                    if (ch.isDigit() && (i == 0 || !line[i - 1].isLetterOrDigit() && line[i - 1] != '_')) {
                        val start = i
                        i++
                        while (i < n && (line[i].isLetterOrDigit() || line[i] == '.')) i++
                        spans.addIfNeeded(lineIdx, start, TextStyle.makeStyle(EditorColorScheme.ATTRIBUTE_VALUE))
                        continue
                    }
                    if (ch.isLetter() || ch == '_') {
                        val start = i
                        i++
                        while (i < n && (line[i].isLetterOrDigit() || line[i] == '_')) i++
                        val word = line.substring(start, i)
                        val style = when {
                            word in LUA_KEYWORDS -> TextStyle.makeStyle(EditorColorScheme.KEYWORD, 0, true, false, false)
                            word in LUA_BUILTINS -> TextStyle.makeStyle(EditorColorScheme.FUNCTION_NAME)
                            i < n && line[i] == '(' -> TextStyle.makeStyle(EditorColorScheme.FUNCTION_NAME)
                            else -> TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL)
                        }
                        spans.addIfNeeded(lineIdx, start, style)
                        continue
                    }
                    spans.addIfNeeded(lineIdx, i, TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL))
                    i++
                }
            }
            spans.determine(lines.size)
            styles.spans = spans.build()
            return styles
        }

        companion object {
            private val LUA_KEYWORDS = setOf(
                "and", "break", "do", "else", "elseif", "end", "false", "for", "function", "goto",
                "if", "in", "local", "nil", "not", "or", "repeat", "return", "then", "true", "until", "while"
            )
            private val LUA_BUILTINS = setOf(
                "mw", "pairs", "ipairs", "next", "tostring", "tonumber", "type", "pcall", "xpcall",
                "error", "assert", "require", "select", "unpack", "string", "table", "math", "ustring"
            )
        }
    }
}

/**
 * Read-only Sora Editor source viewer for Template Inspector (`源码预览`) and full-screen inspection.
 * Supports Maple Mono typography, Wikitext/Lua syntax highlighting, line numbers, bracket matching,
 * tap-to-inspect `[[WikiLink]]` / `{{Template}}` / `{{#parserFunc}}` jump bar, word-wrap toggle,
 * and full-screen expansion.
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
fun WikitextReadOnlySoraView(
    title: String,
    code: String,
    isLua: Boolean,
    fontScale: Float,
    modifier: Modifier = Modifier,
    height: Dp = 320.dp,
    allowFullscreen: Boolean = true,
    onOpenArticle: (String) -> Unit = {},
    onOpenTemplateInspector: (String) -> Unit = {},
    onOpenParserFunctionHelp: (functionName: String, hasHash: Boolean, argIndex: Int) -> Unit = { _, _, _ -> },
    onCopy: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val isDark = LocalThbDarkTheme.current

    var wordWrap by remember(title, isLua) { mutableStateOf(!isLua) }
    var cursorLine by remember(title) { mutableIntStateOf(1) }
    var cursorCol by remember(title) { mutableIntStateOf(1) }
    var jumpTarget by remember(title) { mutableStateOf<WikitextJumpTarget?>(null) }
    var activeParserFn by remember(title) { mutableStateOf<ActiveParserFunctionContext?>(null) }
    var showFullscreen by remember(title) { mutableStateOf(false) }

    val latestCode by rememberUpdatedState(code)
    val latestIsLua by rememberUpdatedState(isLua)

    val soraEditor = remember(title, isLua) {
        CodeEditor(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setLineSpacing(0f, 1.28f)
            val maple = loadMapleMonoTypeface(context)
            typefaceText = maple
            typefaceLineNumber = maple
            setTextSize((13.0f * fontScale).coerceIn(11f, 19f))
            isEditable = false
            isUndoEnabled = false
            isLineNumberEnabled = true
            isWordwrap = !isLua
            isHighlightCurrentLine = true
            isBlockLineEnabled = true
            isHighlightCurrentBlock = true
            getComponent(EditorAutoCompletion::class.java).isEnabled = false
            this.colorScheme = WikitextMd3ColorScheme(colorScheme, isDark)
            setEditorLanguage(
                if (isLua) {
                    LuaSimpleLanguage()
                } else {
                    WikitextSimpleLanguage(
                        initialSiteInfo = WikitextSiteInfo.BUILTIN_FALLBACK,
                        initialAutoCloseEnabled = false,
                        initialHighlightSpecialChars = false,
                        initialEnableColorPreview = true
                    )
                }
            )
            setText(code.ifBlank { "（空）" })
            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
                false
            }
        }
    }

    // Sync theme, font scale, word wrap, and code updates
    LaunchedEffect(colorScheme, isDark) {
        runCatching {
            soraEditor.colorScheme = WikitextMd3ColorScheme(colorScheme, isDark)
            soraEditor.invalidate()
        }
    }
    LaunchedEffect(fontScale) {
        runCatching {
            soraEditor.setTextSize((13.0f * fontScale).coerceIn(11f, 19f))
        }
    }
    LaunchedEffect(wordWrap) {
        runCatching {
            if (soraEditor.isWordwrap != wordWrap) {
                soraEditor.isWordwrap = wordWrap
            }
        }
    }
    LaunchedEffect(code) {
        runCatching {
            val targetText = code.ifBlank { "（空）" }
            if (soraEditor.text.toString() != targetText) {
                soraEditor.setText(targetText)
            }
        }
    }

    DisposableEffect(soraEditor) {
        val receipt = runCatching {
            soraEditor.subscribeEvent(SelectionChangeEvent::class.java) { event, _ ->
                val left = event.left
                val right = event.right
                cursorLine = left.line + 1
                cursorCol = left.column + 1
                if (!latestIsLua && latestCode.isNotEmpty()) {
                    jumpTarget = runCatching {
                        WikitextJumpTargetResolver.resolve(
                            text = latestCode,
                            selectionStart = left.index,
                            selectionEnd = right.index,
                            pageTitle = title
                        )
                    }.getOrNull()
                    activeParserFn = runCatching {
                        WikitextParserFunctionCallContextResolver.resolve(
                            text = latestCode,
                            cursorIndex = left.index
                        )
                    }.getOrNull()
                } else {
                    jumpTarget = null
                    activeParserFn = null
                }
            }
        }.getOrNull()

        onDispose {
            runCatching { receipt?.unsubscribe() }
            runCatching { (soraEditor.parent as? ViewGroup)?.removeView(soraEditor) }
            runCatching { soraEditor.setEditorLanguage(null) }
            runCatching { soraEditor.release() }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // Compact Sora analysis bar: line:col, cursor jump chips, word wrap, fullscreen
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "$cursorLine:$cursorCol",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val target = jumpTarget
                if (target != null) {
                    if (target.kind == WikitextJumpKind.TEMPLATE) {
                        Surface(
                            onClick = { onOpenTemplateInspector(target.bareName) },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccountTree,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "分析 {{${target.bareName}}}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = ThbCodeFontFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 160.dp)
                                )
                            }
                        }
                    } else {
                        Surface(
                            onClick = { onOpenArticle(target.routeTarget) },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "${target.kind.badge}: ${target.displayLabel}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 170.dp)
                                )
                            }
                        }
                    }
                }

                val fnCtx = activeParserFn
                if (fnCtx != null) {
                    Surface(
                        onClick = {
                            onOpenParserFunctionHelp(fnCtx.normalizedName, fnCtx.hasHashPrefix, fnCtx.activeArgIndex)
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Functions,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "${fnCtx.displayName} · 参数 ${fnCtx.activeArgIndex + 1}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = ThbCodeFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (target == null && fnCtx == null && !isLua) {
                    Text(
                        text = "点击模板/链接/函数可快速跳转",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        maxLines = 1
                    )
                }
            }

            IconButton(
                onClick = { wordWrap = !wordWrap },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.WrapText,
                    contentDescription = if (wordWrap) "关闭自动换行" else "开启自动换行",
                    tint = if (wordWrap) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }

            if (allowFullscreen) {
                IconButton(
                    onClick = { showFullscreen = true },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Fullscreen,
                        contentDescription = "全屏源码查看",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        )

        AndroidView(
            factory = { soraEditor },
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
        )
    }

    if (showFullscreen) {
        Dialog(
            onDismissRequest = { showFullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(onClick = { showFullscreen = false }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "关闭全屏"
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = ThbCodeFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isLua) "Lua 模块源码 · Sora 只读视图" else "Wikitext 源码 · Sora 只读视图",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (onCopy != null) {
                            IconButton(onClick = onCopy) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "复制源码",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    HorizontalDivider(
                        thickness = 0.6.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    WikitextReadOnlySoraView(
                        title = title,
                        code = code,
                        isLua = isLua,
                        fontScale = fontScale,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        height = 900.dp,
                        allowFullscreen = false,
                        onOpenArticle = { target ->
                            showFullscreen = false
                            onOpenArticle(target)
                        },
                        onOpenTemplateInspector = { tpl ->
                            showFullscreen = false
                            onOpenTemplateInspector(tpl)
                        },
                        onOpenParserFunctionHelp = { fn, hasHash, argIdx ->
                            showFullscreen = false
                            onOpenParserFunctionHelp(fn, hasHash, argIdx)
                        },
                        onCopy = onCopy
                    )
                }
            }
        }
    }
}
