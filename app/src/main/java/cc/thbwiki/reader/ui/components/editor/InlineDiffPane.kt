package cc.thbwiki.reader.ui.components.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.editor.DiffCollapsedGap
import cc.thbwiki.reader.data.editor.DiffHunk
import cc.thbwiki.reader.data.editor.DiffInlineSpan
import cc.thbwiki.reader.data.editor.DiffLineType
import cc.thbwiki.reader.data.editor.EditConflictPrecheckResult
import cc.thbwiki.reader.data.editor.EditorDiffMode
import cc.thbwiki.reader.data.editor.EditorDocumentMode
import cc.thbwiki.reader.data.editor.ServerCompareDiffResult
import cc.thbwiki.reader.data.editor.WikitextDiffResult
import cc.thbwiki.reader.data.json.JsonLexer
import cc.thbwiki.reader.data.json.JsonTokenType
import cc.thbwiki.reader.data.lua.ast.LuaLexer
import cc.thbwiki.reader.data.lua.ast.LuaTokenType
import cc.thbwiki.reader.data.model.RevisionDiffHunk
import cc.thbwiki.reader.data.model.RevisionDiffLineKind
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily
import kotlinx.coroutines.launch

private val DIFF_FIXED_ROW_HEIGHT = 21.dp
private val DIFF_GUTTER_COL_WIDTH = 28.dp
private val DIFF_GUTTER_TOTAL_WIDTH = 58.dp
private val DIFF_SIGN_WIDTH = 16.dp

private data class DiffPalette(
    val addedRowBg: Color,
    val addedGutterBg: Color,
    val addedInlineBg: Color,
    val addedSignFg: Color,
    val addedBadgeBg: Color,
    val removedRowBg: Color,
    val removedGutterBg: Color,
    val removedInlineBg: Color,
    val removedSignFg: Color,
    val removedBadgeBg: Color,
    val contextRowBg: Color,
    val contextGutterBg: Color,
    val hunkHeaderBg: Color,
    val hunkHeaderFg: Color,
    val gutterText: Color,
    val divider: Color,
    val codeFg: Color,
    val synKeyword: Color,
    val synString: Color,
    val synNumber: Color,
    val synComment: Color,
    val synSymbol: Color
)

@Composable
private fun rememberDiffPalette(isDark: Boolean): DiffPalette {
    val cs = MaterialTheme.colorScheme
    return remember(isDark, cs) {
        if (isDark) {
            DiffPalette(
                addedRowBg = Color(0xFF12261E),
                addedGutterBg = Color(0xFF193627),
                addedInlineBg = Color(0xFF2EA043).copy(alpha = 0.45f),
                addedSignFg = Color(0xFF3FB950),
                addedBadgeBg = Color(0xFF1B3B2B),
                removedRowBg = Color(0xFF2C161A),
                removedGutterBg = Color(0xFF3F1D22),
                removedInlineBg = Color(0xFFF85149).copy(alpha = 0.42f),
                removedSignFg = Color(0xFFF85149),
                removedBadgeBg = Color(0xFF421C22),
                contextRowBg = cs.surface,
                contextGutterBg = cs.surfaceContainerLow,
                hunkHeaderBg = Color(0xFF132238),
                hunkHeaderFg = Color(0xFF58A6FF),
                gutterText = cs.onSurfaceVariant.copy(alpha = 0.65f),
                divider = cs.outlineVariant.copy(alpha = 0.45f),
                codeFg = cs.onSurface,
                synKeyword = Color(0xFFFF7B72),
                synString = Color(0xFFA5D6FF),
                synNumber = Color(0xFF79C0FF),
                synComment = Color(0xFF8B949E),
                synSymbol = Color(0xFFD2A8FF)
            )
        } else {
            DiffPalette(
                addedRowBg = Color(0xFFE6FFEC),
                addedGutterBg = Color(0xFFCCFFD8),
                addedInlineBg = Color(0xFFABF2BC),
                addedSignFg = Color(0xFF1A7F37),
                addedBadgeBg = Color(0xFFDAFBE1),
                removedRowBg = Color(0xFFFFEBE9),
                removedGutterBg = Color(0xFFFFD7D5),
                removedInlineBg = Color(0xFFFF8182).copy(alpha = 0.40f),
                removedSignFg = Color(0xFFCF222E),
                removedBadgeBg = Color(0xFFFFEBE9),
                contextRowBg = cs.surface,
                contextGutterBg = cs.surfaceContainerLow,
                hunkHeaderBg = Color(0xFFDDF4FF),
                hunkHeaderFg = Color(0xFF0969DA),
                gutterText = cs.onSurfaceVariant.copy(alpha = 0.68f),
                divider = cs.outlineVariant.copy(alpha = 0.55f),
                codeFg = cs.onSurface,
                synKeyword = Color(0xFFCF222E),
                synString = Color(0xFF0A3069),
                synNumber = Color(0xFF0550AE),
                synComment = Color(0xFF6E7781),
                synSymbol = Color(0xFF8250DF)
            )
        }
    }
}

private data class UnifiedRenderRow(
    val oldNum: String,
    val newNum: String,
    val sign: String,
    val rawText: String,
    val rowBg: Color,
    val gutterBg: Color,
    val signFg: Color,
    val inlineBg: Color,
    val spans: List<DiffInlineSpan>
)

/**
 * GitHub / VS Code-style native Compose Unified Diff Pane:
 * - Zero per-line card gaps: continuous bordered hunk containers with ~21dp compact line height
 * - Pinned dual-column line number gutter (`old | new`) with lockstep horizontal scrolling (or 1-tap wrap)
 * - Two-tier diff tinting (soft row background + stronger inline word/char highlight)
 * - Syntax highlighting overlaid via [LuaLexer] (in Lua mode) or Wikitext tokenizer
 * - Single-hunk revert (`撤销`) wired to Sora Editor's undo stack
 */
@Composable
fun InlineDiffPane(
    diffMode: EditorDiffMode,
    onDiffModeChange: (EditorDiffMode) -> Unit,
    localDiff: WikitextDiffResult,
    serverDiff: ServerCompareDiffResult?,
    isLoadingServerDiff: Boolean,
    serverDiffError: String?,
    onRetryServerDiff: () -> Unit,
    conflictPrecheck: EditConflictPrecheckResult?,
    onCopyAndReloadConflict: () -> Unit,
    isDark: Boolean,
    canRevertHunk: Boolean,
    onRevertHunk: (hunkIndex: Int) -> Unit,
    onCopyLine: (String) -> Unit,
    isLuaMode: Boolean = false,
    documentMode: EditorDocumentMode = if (isLuaMode) EditorDocumentMode.SCRIBUNTO_LUA else EditorDocumentMode.WIKITEXT,
    modifier: Modifier = Modifier
) {
    val palette = rememberDiffPalette(isDark)
    val reduceMotion = LocalThbReduceMotion.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var expandedGapIds by remember(localDiff) { mutableStateOf<Set<String>>(emptySet()) }
    var wordWrap by remember { mutableStateOf(false) }
    var activeHunkIndex by remember(diffMode, localDiff.hunks.size, serverDiff?.hunks?.size) {
        mutableIntStateOf(0)
    }

    val totalHunks = when (diffMode) {
        EditorDiffMode.LOCAL_INSTANT -> localDiff.hunks.size
        EditorDiffMode.SERVER_PST -> serverDiff?.hunks?.size ?: 0
    }
    val addedCount = when (diffMode) {
        EditorDiffMode.LOCAL_INSTANT -> localDiff.addedCount
        EditorDiffMode.SERVER_PST -> serverDiff?.addedCount ?: 0
    }
    val removedCount = when (diffMode) {
        EditorDiffMode.LOCAL_INSTANT -> localDiff.removedCount
        EditorDiffMode.SERVER_PST -> serverDiff?.removedCount ?: 0
    }

    val localGapByBeforeHunk = remember(localDiff.collapsedGaps) {
        localDiff.collapsedGaps.associateBy { it.beforeHunkIndex }
    }
    val localHunkLazyIndices = remember(localDiff.hunks.size, localGapByBeforeHunk) {
        val map = IntArray(localDiff.hunks.size)
        var cursor = 0
        for (h in 0 until localDiff.hunks.size) {
            if (localGapByBeforeHunk.containsKey(h)) {
                cursor += 1
            }
            map[h] = cursor
            cursor += 1
        }
        map
    }

    LaunchedEffect(totalHunks) {
        if (totalHunks == 0) {
            activeHunkIndex = 0
        } else if (activeHunkIndex >= totalHunks) {
            activeHunkIndex = totalHunks - 1
        }
    }

    fun jumpToHunk(targetIndex: Int) {
        if (totalHunks <= 0) return
        val clamped = targetIndex.coerceIn(0, totalHunks - 1)
        activeHunkIndex = clamped
        val lazyIdx = when (diffMode) {
            EditorDiffMode.LOCAL_INSTANT -> localHunkLazyIndices.getOrElse(clamped) { clamped }
            EditorDiffMode.SERVER_PST -> clamped
        }
        scope.launch {
            if (reduceMotion) {
                listState.scrollToItem(lazyIdx)
            } else {
                listState.animateScrollToItem(lazyIdx)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        if (conflictPrecheck?.hasConflict == true) {
            ConflictWarningBanner(
                conflict = conflictPrecheck,
                onCopyAndReload = onCopyAndReloadConflict,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        // Compact GitHub-style top diff toolbar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "$totalHunks 处改动",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (addedCount > 0 || removedCount > 0) {
                        DiffCountBadge(
                            text = "+$addedCount",
                            bg = palette.addedBadgeBg,
                            fg = palette.addedSignFg
                        )
                        DiffCountBadge(
                            text = "-$removedCount",
                            bg = palette.removedBadgeBg,
                            fg = palette.removedSignFg
                        )
                    }

                    if (totalHunks > 1) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(0.dp)
                        ) {
                            IconButton(
                                onClick = { jumpToHunk((activeHunkIndex - 1 + totalHunks) % totalHunks) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = "上一处",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = "${activeHunkIndex + 1}/$totalHunks",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = ThbCodeFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            IconButton(
                                onClick = { jumpToHunk((activeHunkIndex + 1) % totalHunks) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "下一处",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    EditorDiffMode.entries.forEach { mode ->
                        FilterChip(
                            selected = diffMode == mode,
                            onClick = { onDiffModeChange(mode) },
                            label = {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (diffMode == mode) FontWeight.Bold else FontWeight.Medium
                                    )
                                )
                            },
                            modifier = Modifier.height(28.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    FilterChip(
                        selected = wordWrap,
                        onClick = { wordWrap = !wordWrap },
                        label = { Text("换行", style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.WrapText,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        modifier = Modifier.height(28.dp)
                    )
                    if (diffMode == EditorDiffMode.SERVER_PST) {
                        IconButton(
                            onClick = onRetryServerDiff,
                            enabled = !isLoadingServerDiff,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "刷新",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(thickness = 0.75.dp, color = palette.divider)

        when (diffMode) {
            EditorDiffMode.LOCAL_INSTANT -> {
                if (!localDiff.hasChanges) {
                    EmptyDiffStateView(message = "暂无改动")
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        for (hunkIdx in localDiff.hunks.indices) {
                            val leadingGap = localGapByBeforeHunk[hunkIdx]
                            if (leadingGap != null) {
                                item(key = leadingGap.id) {
                                    CollapsedGapBlock(
                                        gap = leadingGap,
                                        expanded = leadingGap.id in expandedGapIds,
                                        palette = palette,
                                        wordWrap = wordWrap,
                                        documentMode = documentMode,
                                        onToggle = {
                                            expandedGapIds = if (leadingGap.id in expandedGapIds) {
                                                expandedGapIds - leadingGap.id
                                            } else {
                                                expandedGapIds + leadingGap.id
                                            }
                                        },
                                        onCopyLine = onCopyLine
                                    )
                                }
                            }
                            val hunk = localDiff.hunks[hunkIdx]
                            item(key = "local_hunk_${hunkIdx}_${hunk.oldStart}_${hunk.newStart}") {
                                LocalInlineDiffHunkCard(
                                    hunk = hunk,
                                    isActive = hunkIdx == activeHunkIndex && totalHunks > 1,
                                    palette = palette,
                                    wordWrap = wordWrap,
                                    documentMode = documentMode,
                                    canRevert = canRevertHunk,
                                    onRevert = { onRevertHunk(hunkIdx) },
                                    onCopyLine = onCopyLine
                                )
                            }
                        }

                        val trailingGap = localGapByBeforeHunk[localDiff.hunks.size]
                        if (trailingGap != null) {
                            item(key = trailingGap.id) {
                                CollapsedGapBlock(
                                    gap = trailingGap,
                                    expanded = trailingGap.id in expandedGapIds,
                                    palette = palette,
                                    wordWrap = wordWrap,
                                    documentMode = documentMode,
                                    onToggle = {
                                        expandedGapIds = if (trailingGap.id in expandedGapIds) {
                                            expandedGapIds - trailingGap.id
                                        } else {
                                            expandedGapIds + trailingGap.id
                                        }
                                    },
                                    onCopyLine = onCopyLine
                                )
                            }
                        }
                    }
                }
            }

            EditorDiffMode.SERVER_PST -> {
                when {
                    isLoadingServerDiff -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(bottom = 84.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                LinearWavyProgressIndicator(
                                    modifier = Modifier.width(160.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    amplitude = if (reduceMotion) 0f else 1f,
                                    wavelength = 22.dp
                                )
                                Text(
                                    text = "正在计算服务端 PST 差异…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    !serverDiffError.isNullOrBlank() -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "服务端 PST 对比失败",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                    Text(
                                        text = serverDiffError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    FilledTonalButton(
                                        onClick = onRetryServerDiff,
                                        shape = CircleShape
                                    ) {
                                        Text("重试")
                                    }
                                }
                            }
                        }
                    }

                    serverDiff == null || !serverDiff.hasChanges -> {
                        EmptyDiffStateView(message = "PST 展开后暂无改动")
                    }

                    else -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(
                                count = serverDiff.hunks.size,
                                key = { idx -> "srv_hunk_${idx}_${serverDiff.hunks[idx].header}" }
                            ) { idx ->
                                ServerCompareHunkCard(
                                    hunk = serverDiff.hunks[idx],
                                    isActive = idx == activeHunkIndex && totalHunks > 1,
                                    palette = palette,
                                    wordWrap = wordWrap,
                                    documentMode = documentMode,
                                    onCopyLine = onCopyLine
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UnifiedDiffCodeBlock(
    headerText: String,
    rows: List<UnifiedRenderRow>,
    isActive: Boolean,
    palette: DiffPalette,
    wordWrap: Boolean,
    documentMode: EditorDocumentMode,
    showDualLineNumbers: Boolean,
    canRevert: Boolean = false,
    onRevert: (() -> Unit)? = null,
    onCopyLine: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val borderColor = if (isActive) {
        cs.primary.copy(alpha = 0.7f)
    } else {
        palette.divider
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.contextRowBg,
        border = BorderStroke(if (isActive) 1.25.dp else 0.8.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Classic GitHub blue hunk header bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.hunkHeaderBg)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = headerText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = ThbCodeFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = palette.hunkHeaderFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (canRevert && onRevert != null) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(role = Role.Button, onClick = onRevert)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Undo,
                            contentDescription = null,
                            tint = palette.hunkHeaderFg,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "撤销",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = palette.hunkHeaderFg
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 0.6.dp, color = palette.divider)

            if (!wordWrap) {
                // Pinned left gutter + lockstep horizontal scrolling code canvas (GitHub / VS Code style)
                val hScroll = rememberScrollState()
                Row(modifier = Modifier.fillMaxWidth()) {
                    if (showDualLineNumbers) {
                        Column(modifier = Modifier.width(DIFF_GUTTER_TOTAL_WIDTH)) {
                            rows.forEach { row ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(DIFF_FIXED_ROW_HEIGHT)
                                        .background(row.gutterBg)
                                        .padding(horizontal = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = row.oldNum,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = ThbCodeFontFamily,
                                            fontSize = 10.sp
                                        ),
                                        color = palette.gutterText,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier
                                            .width(DIFF_GUTTER_COL_WIDTH)
                                            .padding(end = 3.dp)
                                    )
                                    Text(
                                        text = row.newNum,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = ThbCodeFontFamily,
                                            fontSize = 10.sp
                                        ),
                                        color = palette.gutterText,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier
                                            .width(DIFF_GUTTER_COL_WIDTH)
                                            .padding(end = 3.dp)
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .width(0.8.dp)
                                .height(DIFF_FIXED_ROW_HEIGHT * rows.size)
                                .background(palette.divider)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(hScroll)
                    ) {
                        Column(modifier = Modifier.width(IntrinsicSize.Max)) {
                            rows.forEach { row ->
                                val annotated = remember(row.rawText, row.spans, row.inlineBg, documentMode, palette) {
                                    buildHighlightedDiffLine(
                                        fallbackText = row.rawText,
                                        spans = row.spans,
                                        inlineBg = row.inlineBg,
                                        documentMode = documentMode,
                                        palette = palette
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(DIFF_FIXED_ROW_HEIGHT)
                                        .background(row.rowBg)
                                        .clickable { onCopyLine(row.rawText) }
                                        .padding(end = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = row.sign,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = ThbCodeFontFamily,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = row.signFg,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.width(DIFF_SIGN_WIDTH)
                                    )
                                    Text(
                                        text = annotated,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = ThbCodeFontFamily,
                                            fontSize = 12.sp,
                                            lineHeight = 19.sp
                                        ),
                                        color = palette.codeFg,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // Wrapped mode: dynamic row height with continuous gutter
                Column(modifier = Modifier.fillMaxWidth()) {
                    rows.forEach { row ->
                        val annotated = remember(row.rawText, row.spans, row.inlineBg, documentMode, palette) {
                            buildHighlightedDiffLine(
                                fallbackText = row.rawText,
                                spans = row.spans,
                                inlineBg = row.inlineBg,
                                documentMode = documentMode,
                                palette = palette
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .background(row.rowBg)
                                .clickable { onCopyLine(row.rawText) }
                        ) {
                            if (showDualLineNumbers) {
                                Row(
                                    modifier = Modifier
                                        .width(DIFF_GUTTER_TOTAL_WIDTH)
                                        .fillMaxHeight()
                                        .background(row.gutterBg)
                                        .padding(horizontal = 2.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = row.oldNum,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = ThbCodeFontFamily,
                                            fontSize = 10.sp,
                                            lineHeight = 18.sp
                                        ),
                                        color = palette.gutterText,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier
                                            .width(DIFF_GUTTER_COL_WIDTH)
                                            .padding(end = 3.dp)
                                    )
                                    Text(
                                        text = row.newNum,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = ThbCodeFontFamily,
                                            fontSize = 10.sp,
                                            lineHeight = 18.sp
                                        ),
                                        color = palette.gutterText,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier
                                            .width(DIFF_GUTTER_COL_WIDTH)
                                            .padding(end = 3.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .width(0.8.dp)
                                        .fillMaxHeight()
                                        .background(palette.divider)
                                )
                            }
                            Text(
                                text = row.sign,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = ThbCodeFontFamily,
                                    fontSize = 11.sp,
                                    lineHeight = 18.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = row.signFg,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .width(DIFF_SIGN_WIDTH)
                                    .padding(vertical = 2.dp)
                            )
                            Text(
                                text = annotated,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = ThbCodeFontFamily,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp
                                ),
                                color = palette.codeFg,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(top = 2.dp, bottom = 2.dp, end = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalInlineDiffHunkCard(
    hunk: DiffHunk,
    isActive: Boolean,
    palette: DiffPalette,
    wordWrap: Boolean,
    documentMode: EditorDocumentMode,
    canRevert: Boolean,
    onRevert: () -> Unit,
    onCopyLine: (String) -> Unit
) {
    val rows = remember(hunk, palette) {
        hunk.lines.map { line ->
            when (line.type) {
                DiffLineType.ADDED -> UnifiedRenderRow(
                    oldNum = "",
                    newNum = line.newLineNumber?.toString().orEmpty(),
                    sign = "+",
                    rawText = line.text,
                    rowBg = palette.addedRowBg,
                    gutterBg = palette.addedGutterBg,
                    signFg = palette.addedSignFg,
                    inlineBg = palette.addedInlineBg,
                    spans = line.inlineSpans
                )
                DiffLineType.REMOVED -> UnifiedRenderRow(
                    oldNum = line.oldLineNumber?.toString().orEmpty(),
                    newNum = "",
                    sign = "-",
                    rawText = line.text,
                    rowBg = palette.removedRowBg,
                    gutterBg = palette.removedGutterBg,
                    signFg = palette.removedSignFg,
                    inlineBg = palette.removedInlineBg,
                    spans = line.inlineSpans
                )
                DiffLineType.CONTEXT -> UnifiedRenderRow(
                    oldNum = line.oldLineNumber?.toString().orEmpty(),
                    newNum = line.newLineNumber?.toString().orEmpty(),
                    sign = " ",
                    rawText = line.text,
                    rowBg = palette.contextRowBg,
                    gutterBg = palette.contextGutterBg,
                    signFg = palette.gutterText,
                    inlineBg = Color.Transparent,
                    spans = line.inlineSpans
                )
            }
        }
    }

    UnifiedDiffCodeBlock(
        headerText = hunk.headerLabel,
        rows = rows,
        isActive = isActive,
        palette = palette,
        wordWrap = wordWrap,
        documentMode = documentMode,
        showDualLineNumbers = true,
        canRevert = canRevert,
        onRevert = onRevert,
        onCopyLine = onCopyLine
    )
}

@Composable
private fun ServerCompareHunkCard(
    hunk: RevisionDiffHunk,
    isActive: Boolean,
    palette: DiffPalette,
    wordWrap: Boolean,
    documentMode: EditorDocumentMode,
    onCopyLine: (String) -> Unit
) {
    val rows = remember(hunk, palette) {
        hunk.lines.map { line ->
            val mappedSpans = line.spans.map { DiffInlineSpan(text = it.text, isChanged = it.isEmphasized) }
            when (line.kind) {
                RevisionDiffLineKind.ADDED -> UnifiedRenderRow(
                    oldNum = "",
                    newNum = "",
                    sign = "+",
                    rawText = line.plainText,
                    rowBg = palette.addedRowBg,
                    gutterBg = palette.addedGutterBg,
                    signFg = palette.addedSignFg,
                    inlineBg = palette.addedInlineBg,
                    spans = mappedSpans
                )
                RevisionDiffLineKind.DELETED -> UnifiedRenderRow(
                    oldNum = "",
                    newNum = "",
                    sign = "-",
                    rawText = line.plainText,
                    rowBg = palette.removedRowBg,
                    gutterBg = palette.removedGutterBg,
                    signFg = palette.removedSignFg,
                    inlineBg = palette.removedInlineBg,
                    spans = mappedSpans
                )
                RevisionDiffLineKind.CONTEXT -> UnifiedRenderRow(
                    oldNum = "",
                    newNum = "",
                    sign = " ",
                    rawText = line.plainText,
                    rowBg = palette.contextRowBg,
                    gutterBg = palette.contextGutterBg,
                    signFg = palette.gutterText,
                    inlineBg = Color.Transparent,
                    spans = mappedSpans
                )
            }
        }
    }

    UnifiedDiffCodeBlock(
        headerText = hunk.header,
        rows = rows,
        isActive = isActive,
        palette = palette,
        wordWrap = wordWrap,
        documentMode = documentMode,
        showDualLineNumbers = false,
        canRevert = false,
        onRevert = null,
        onCopyLine = onCopyLine
    )
}

@Composable
private fun CollapsedGapBlock(
    gap: DiffCollapsedGap,
    expanded: Boolean,
    palette: DiffPalette,
    wordWrap: Boolean,
    documentMode: EditorDocumentMode,
    onToggle: () -> Unit,
    onCopyLine: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = cs.surfaceContainerHigh.copy(alpha = 0.72f),
            border = BorderStroke(0.6.dp, palette.divider),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onToggle)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.UnfoldLess else Icons.Rounded.UnfoldMore,
                    contentDescription = null,
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (expanded) "收起 ${gap.lineCount} 行" else "展开 ${gap.lineCount} 行未改动",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                    color = cs.onSurfaceVariant
                )
            }
        }

        if (expanded) {
            val rows = remember(gap, palette) {
                gap.lines.map { line ->
                    UnifiedRenderRow(
                        oldNum = line.oldLineNumber?.toString().orEmpty(),
                        newNum = line.newLineNumber?.toString().orEmpty(),
                        sign = " ",
                        rawText = line.text,
                        rowBg = palette.contextRowBg,
                        gutterBg = palette.contextGutterBg,
                        signFg = palette.gutterText,
                        inlineBg = Color.Transparent,
                        spans = emptyList()
                    )
                }
            }
            UnifiedDiffCodeBlock(
                headerText = "上下文 (${gap.lineCount} 行)",
                rows = rows,
                isActive = false,
                palette = palette,
                wordWrap = wordWrap,
                documentMode = documentMode,
                showDualLineNumbers = true,
                onCopyLine = onCopyLine
            )
        }
    }
}

private val WIKITEXT_SYNTAX_REGEX = Regex(
    """(<!--.*?-->)|(\{\{\{[^}]*\}\}\})|(\{\{[#a-zA-Z0-9_\u4e00-\u9fff: -]+)|(\}\})|(\[\[[^\]|]+(?:\|[^\]]+)?\]\])|(</?[a-zA-Z][a-zA-Z0-9:-]*[^>]*>)|(^={2,6}[^=]+={2,6})"""
)

private fun buildHighlightedDiffLine(
    fallbackText: String,
    spans: List<DiffInlineSpan>,
    inlineBg: Color,
    documentMode: EditorDocumentMode,
    palette: DiffPalette
): AnnotatedString {
    val fullText = if (spans.isNotEmpty()) {
        val sb = StringBuilder()
        spans.forEach { sb.append(it.text) }
        sb.toString()
    } else {
        fallbackText
    }
    if (fullText.isEmpty()) return AnnotatedString(" ")

    return buildAnnotatedString {
        append(fullText)

        // 1. Syntax coloring layer
        when (documentMode) {
            EditorDocumentMode.SCRIBUNTO_LUA -> {
                val tokens = LuaLexer.tokenize(fullText, includeComments = true).tokens
                for (tok in tokens) {
                    val start = tok.startOffset.coerceIn(0, fullText.length)
                    val end = tok.endOffset.coerceIn(start, fullText.length)
                    if (start >= end) continue
                    val color = when (tok.type) {
                        LuaTokenType.KW_AND, LuaTokenType.KW_BREAK, LuaTokenType.KW_DO,
                        LuaTokenType.KW_ELSE, LuaTokenType.KW_ELSEIF, LuaTokenType.KW_END,
                        LuaTokenType.KW_FALSE, LuaTokenType.KW_FOR, LuaTokenType.KW_FUNCTION,
                        LuaTokenType.KW_IF, LuaTokenType.KW_IN, LuaTokenType.KW_LOCAL,
                        LuaTokenType.KW_NIL, LuaTokenType.KW_NOT, LuaTokenType.KW_OR,
                        LuaTokenType.KW_REPEAT, LuaTokenType.KW_RETURN, LuaTokenType.KW_THEN,
                        LuaTokenType.KW_TRUE, LuaTokenType.KW_UNTIL, LuaTokenType.KW_WHILE -> palette.synKeyword
                        LuaTokenType.STRING -> palette.synString
                        LuaTokenType.NUMBER -> palette.synNumber
                        LuaTokenType.COMMENT -> palette.synComment
                        LuaTokenType.IDENT -> if (tok.text == "mw" || tok.text == "string" || tok.text == "table" ||
                            tok.text == "math" || tok.text == "pairs" || tok.text == "ipairs" ||
                            tok.text == "require" || tok.text == "tostring" || tok.text == "tonumber" || tok.text == "type"
                        ) {
                            palette.synSymbol
                        } else {
                            Color.Unspecified
                        }
                        else -> Color.Unspecified
                    }
                    if (color != Color.Unspecified) {
                        addStyle(SpanStyle(color = color), start, end)
                    }
                }
            }
            EditorDocumentMode.JSON -> {
                val tokens = JsonLexer.tokenize(fullText)
                for (tok in tokens) {
                    val start = tok.startOffset.coerceIn(0, fullText.length)
                    val end = tok.endOffset.coerceIn(start, fullText.length)
                    if (start >= end) continue
                    val color = when (tok.type) {
                        JsonTokenType.KEY -> palette.synSymbol
                        JsonTokenType.STRING -> palette.synString
                        JsonTokenType.NUMBER -> palette.synNumber
                        JsonTokenType.BOOLEAN, JsonTokenType.NULL -> palette.synKeyword
                        else -> Color.Unspecified
                    }
                    if (color != Color.Unspecified) {
                        addStyle(SpanStyle(color = color), start, end)
                    }
                }
            }
            EditorDocumentMode.WIKITEXT -> {
                for (m in WIKITEXT_SYNTAX_REGEX.findAll(fullText)) {
                    val color = when {
                        m.groups[1] != null -> palette.synComment
                        m.groups[2] != null -> palette.synNumber
                        m.groups[3] != null || m.groups[4] != null -> palette.synSymbol
                        m.groups[5] != null -> palette.synString
                        m.groups[6] != null -> palette.synKeyword
                        m.groups[7] != null -> palette.synKeyword
                        else -> Color.Unspecified
                    }
                    if (color != Color.Unspecified) {
                        addStyle(SpanStyle(color = color), m.range.first, m.range.last + 1)
                    }
                }
            }
        }

        // 2. Inline word/character diff highlight layer
        if (inlineBg != Color.Transparent && spans.isNotEmpty()) {
            var cursor = 0
            for (span in spans) {
                val len = span.text.length
                if (len <= 0) continue
                val start = cursor.coerceIn(0, fullText.length)
                val end = (cursor + len).coerceIn(start, fullText.length)
                if (span.isChanged && start < end) {
                    addStyle(
                        SpanStyle(
                            background = inlineBg,
                            fontWeight = FontWeight.SemiBold
                        ),
                        start,
                        end
                    )
                }
                cursor += len
            }
        }
    }
}

@Composable
private fun ConflictWarningBanner(
    conflict: EditConflictPrecheckResult,
    onCopyAndReload: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val timeLabel = remember(conflict.latestTimestampIso) {
        WikiRevisionFormatters.formatCstTime(conflict.latestTimestampIso)
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = cs.errorContainer,
        border = BorderStroke(0.75.dp, cs.error.copy(alpha = 0.4f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = cs.onErrorContainer,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "远端已更新（#${conflict.latestRevId}），提交将冲突",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = cs.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
            }
            val detail = buildString {
                if (conflict.latestEditor.isNotBlank()) append("编者：${conflict.latestEditor}")
                if (timeLabel.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(timeLabel)
                }
                if (conflict.latestComment.isNotBlank()) {
                    if (isNotEmpty()) append("\n")
                    append("摘要：${conflict.latestComment}")
                }
            }
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                    color = cs.onErrorContainer.copy(alpha = 0.92f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Button(
                    onClick = onCopyAndReload,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = cs.error,
                        contentColor = cs.onError
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("复制并重载", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}

@Composable
private fun DiffCountBadge(
    text: String,
    bg: Color,
    fg: Color
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontFamily = ThbCodeFontFamily
            ),
            color = fg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun EmptyDiffStateView(message: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 24.dp)
            .padding(bottom = 84.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(MaterialShapes.Cookie9Sided.toShape())
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
