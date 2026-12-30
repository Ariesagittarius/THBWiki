package cc.thbwiki.reader.ui.components.editor.lua

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.lua.analysis.LuaDependencyKind
import cc.thbwiki.reader.data.lua.analysis.LuaExportedFunction
import cc.thbwiki.reader.data.lua.analysis.LuaLintSeverity
import cc.thbwiki.reader.data.lua.analysis.LuaModuleAnalysisReport
import cc.thbwiki.reader.data.lua.console.LuaTestMatchMode
import cc.thbwiki.reader.data.lua.console.LuaUnitTestCase
import cc.thbwiki.reader.data.lua.console.LuaUnitTestResult
import cc.thbwiki.reader.data.lua.console.ScribuntoConsoleEntry
import cc.thbwiki.reader.data.lua.console.ScribuntoConsoleRepository
import cc.thbwiki.reader.ui.components.WikiBlockView
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily
import cc.thbwiki.reader.ui.viewmodel.LuaConsoleWikiRenderState
import java.util.UUID

/**
 * Dedicated Scribunto Lua workspace shown in the middle editor tab (`调试台`).
 * Houses three focused sub-views:
 * 0. 控制台 — Interactive `action=scribunto-console` REPL + AST-driven quick invoke builder.
 * 1. 单测   — Single-request batch unit test runner against the unsaved editor draft.
 * 2. 结构   — AST static behavior report (exports, deterministic params, dependencies, dynamic boundaries).
 *
 * All UI copy follows concise Google-Translate Chinese style.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LuaDebugConsolePane(
    moduleTitle: String,
    astReport: LuaModuleAnalysisReport?,
    consoleEntries: List<ScribuntoConsoleEntry>,
    wikiRenders: Map<Long, LuaConsoleWikiRenderState>,
    isRunningConsole: Boolean,
    sessionSize: Int,
    sessionMaxSize: Int,
    unitTests: List<LuaUnitTestCase>,
    unitTestResults: List<LuaUnitTestResult>,
    isRunningUnitTests: Boolean,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onRunConsole: (question: String, autoRenderWiki: Boolean) -> Unit,
    onRenderEntryAsWiki: (entryId: Long, forceRefresh: Boolean) -> Unit,
    onToggleHeimu: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onLinkNotice: (String) -> Unit,
    onClearSession: () -> Unit,
    onSaveUnitTest: (LuaUnitTestCase) -> Unit,
    onDeleteUnitTest: (String) -> Unit,
    onRunAllUnitTests: () -> Unit,
    onJumpToLine: (Int) -> Unit,
    onOpenDependencyModule: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showAddTestDialog by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        // Top segmented switcher
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val tabs = listOf("控制台", "单测 (${unitTests.size})", "结构")
                    tabs.forEachIndexed { index, label ->
                        SegmentedButton(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = tabs.size),
                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }

                // Compact status strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val exportsCount = astReport?.exportedFunctions?.size ?: 0
                    val paramsCount = astReport?.deterministicParams?.size ?: 0
                    val dynamicCount = astReport?.dynamicBoundaries?.size ?: 0
                    val errCount = astReport?.errorCount ?: 0

                    LuaMetricPill("导出 $exportsCount")
                    LuaMetricPill("参数 $paramsCount")
                    if (dynamicCount > 0) {
                        LuaMetricPill("动态边界 $dynamicCount", isWarning = true)
                    }
                    if (errCount > 0) {
                        LuaMetricPill("语法错误 $errCount", isError = true)
                    }
                    if (sessionMaxSize > 0) {
                        LuaMetricPill("会话 $sessionSize/$sessionMaxSize")
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        when (selectedTab) {
            0 -> LuaReplSubPane(
                astReport = astReport,
                entries = consoleEntries,
                wikiRenders = wikiRenders,
                isRunning = isRunningConsole,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onRun = onRunConsole,
                onRenderEntryAsWiki = onRenderEntryAsWiki,
                onToggleHeimu = onToggleHeimu,
                onFootnoteClick = onFootnoteClick,
                onLinkNotice = onLinkNotice,
                onClearSession = onClearSession,
                onJumpToLine = onJumpToLine,
                modifier = Modifier.weight(1f)
            )

            1 -> LuaUnitTestSubPane(
                astReport = astReport,
                tests = unitTests,
                results = unitTestResults,
                isRunning = isRunningUnitTests,
                onRunAll = onRunAllUnitTests,
                onAddClick = { showAddTestDialog = true },
                onDelete = onDeleteUnitTest,
                onJumpToLine = onJumpToLine,
                modifier = Modifier.weight(1f)
            )

            else -> LuaStructureSubPane(
                report = astReport,
                onJumpToLine = onJumpToLine,
                onOpenDependencyModule = onOpenDependencyModule,
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (showAddTestDialog) {
        AddLuaUnitTestDialog(
            defaultFunction = astReport?.exportedFunctions?.firstOrNull()?.name ?: "main",
            suggestedParams = astReport?.deterministicParams?.map { it.name }.orEmpty(),
            onDismiss = { showAddTestDialog = false },
            onConfirm = { tc ->
                onSaveUnitTest(tc)
                showAddTestDialog = false
            }
        )
    }
}

@Composable
private fun LuaMetricPill(
    text: String,
    isWarning: Boolean = false,
    isError: Boolean = false
) {
    val bg = when {
        isError -> MaterialTheme.colorScheme.errorContainer
        isWarning -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val fg = when {
        isError -> MaterialTheme.colorScheme.onErrorContainer
        isWarning -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun LuaReplSubPane(
    astReport: LuaModuleAnalysisReport?,
    entries: List<ScribuntoConsoleEntry>,
    wikiRenders: Map<Long, LuaConsoleWikiRenderState>,
    isRunning: Boolean,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onRun: (String, Boolean) -> Unit,
    onRenderEntryAsWiki: (Long, Boolean) -> Unit,
    onToggleHeimu: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onLinkNotice: (String) -> Unit,
    onClearSession: () -> Unit,
    onJumpToLine: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var inputCommand by remember { mutableStateOf("=p") }
    var autoRenderWiki by remember { mutableStateOf(false) }
    var selectedExport by remember { mutableStateOf<LuaExportedFunction?>(null) }
    var mockPageTitle by remember { mutableStateOf("") }
    val quickArgs = remember { mutableStateMapOf<String, String>() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Quick AST export invoke strip
        val exports = astReport?.exportedFunctions.orEmpty()
        if (exports.isNotEmpty()) {
            item(key = "quick_exports") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "快速调用导出函数",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            exports.forEach { fn ->
                                FilterChip(
                                    selected = selectedExport?.name == fn.name,
                                    onClick = {
                                        if (selectedExport?.name == fn.name) {
                                            selectedExport = null
                                        } else {
                                            selectedExport = fn
                                            astReport?.deterministicParams?.take(4)?.forEach { p ->
                                                quickArgs.putIfAbsent(p.name, p.defaultValue.orEmpty())
                                            }
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = fn.name,
                                            fontFamily = ThbCodeFontFamily,
                                            fontSize = 12.sp
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Functions, null, modifier = Modifier.size(16.dp))
                                    }
                                )
                            }
                        }

                        selectedExport?.let { fn ->
                            OutlinedTextField(
                                value = mockPageTitle,
                                onValueChange = { mockPageTitle = it },
                                label = { Text("模拟页面标题（可选）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            val paramKeys = (astReport?.deterministicParams?.map { it.name }.orEmpty() + quickArgs.keys)
                                .distinct()
                                .take(6)
                            paramKeys.forEach { key ->
                                OutlinedTextField(
                                    value = quickArgs[key].orEmpty(),
                                    onValueChange = { quickArgs[key] = it },
                                    label = { Text("参数 $key", fontFamily = ThbCodeFontFamily) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                FilledTonalButton(
                                    enabled = !isRunning,
                                    onClick = {
                                        val nonEmpty = quickArgs.filterValues { it.isNotEmpty() }
                                        val cmd = ScribuntoConsoleRepository.buildInvokeQuestion(
                                            functionName = fn.name,
                                            args = nonEmpty,
                                            pageTitle = mockPageTitle
                                        )
                                        inputCommand = cmd
                                        onRun(cmd, autoRenderWiki)
                                    }
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("运行 ${fn.name}")
                                }
                            }
                        }
                    }
                }
            }
        }

        // REPL input card
        item(key = "repl_input") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = inputCommand,
                        onValueChange = { inputCommand = it },
                        label = { Text("Lua 表达式或语句（自动同步未保存代码）") },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = ThbCodeFontFamily),
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                enabled = !isRunning,
                                onClick = onClearSession,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("清空")
                            }
                            FilterChip(
                                selected = autoRenderWiki,
                                onClick = { autoRenderWiki = !autoRenderWiki },
                                label = { Text("自动渲染") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Preview, null, modifier = Modifier.size(16.dp))
                                }
                            )
                        }
                        Button(
                            enabled = !isRunning && inputCommand.isNotBlank(),
                            onClick = { onRun(inputCommand, autoRenderWiki) }
                        ) {
                            if (isRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(if (isRunning) "运行中..." else "运行")
                        }
                    }
                }
            }
        }

        if (entries.isEmpty()) {
            item(key = "repl_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "输入表达式运行 Scribunto 调试",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(entries, key = { it.id }) { entry ->
                ConsoleEntryCard(
                    entry = entry,
                    renderState = wikiRenders[entry.id],
                    fontScale = fontScale,
                    revealedHeimuIds = revealedHeimuIds,
                    onRenderAsWiki = { force -> onRenderEntryAsWiki(entry.id, force) },
                    onToggleHeimu = onToggleHeimu,
                    onFootnoteClick = onFootnoteClick,
                    onLinkNotice = onLinkNotice,
                    onJumpToLine = onJumpToLine
                )
            }
        }
    }
}

@Composable
private fun ConsoleEntryCard(
    entry: ScribuntoConsoleEntry,
    renderState: LuaConsoleWikiRenderState?,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onRenderAsWiki: (forceRefresh: Boolean) -> Unit,
    onToggleHeimu: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onLinkNotice: (String) -> Unit,
    onJumpToLine: (Int) -> Unit
) {
    val resp = entry.response
    val canRenderWiki = !resp.isError && (resp.returnValue.isNotBlank() || resp.printOutput.isNotBlank())
    val showingRendered = renderState?.showRendered == true &&
        (renderState.isLoading || renderState.result != null || renderState.errorMessage != null)
    val borderColor = if (resp.isError) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "> ${entry.question}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = ThbCodeFontFamily),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${resp.durationMs} ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (resp.printOutput.isNotBlank()) {
                Text(
                    text = "日志输出",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = resp.printOutput.trimEnd(),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = ThbCodeFontFamily),
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            if (resp.isError) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = resp.errorMessage ?: "Lua 运行错误",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = ThbCodeFontFamily),
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        resp.errorLine?.let { line ->
                            TextButton(
                                onClick = { onJumpToLine(line) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("跳转到第 $line 行")
                            }
                        }
                    }
                }
            } else {
                if (showingRendered) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when {
                                renderState.isLoading -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Text(
                                            text = "Wiki 渲染中...",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                !renderState.errorMessage.isNullOrBlank() -> {
                                    Text(
                                        text = renderState.errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    TextButton(
                                        onClick = { onRenderAsWiki(true) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text("重试渲染")
                                    }
                                }

                                renderState.result != null -> {
                                    val blocks = renderState.result.blocks
                                    if (blocks.isEmpty()) {
                                        Text(
                                            text = "无渲染块",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        blocks.forEach { block ->
                                            WikiBlockView(
                                                block = block,
                                                fontScale = fontScale,
                                                revealedHeimuIds = revealedHeimuIds,
                                                onToggleHeimu = onToggleHeimu,
                                                onWikiLinkClick = onLinkNotice,
                                                onRedLinkClick = { target -> onLinkNotice("待创建：$target") },
                                                onExternalLinkClick = onLinkNotice,
                                                onFootnoteClick = onFootnoteClick,
                                                onImageClick = { img -> onLinkNotice("图片：${img.caption.ifBlank { img.fullUrl }}") }
                                            )
                                        }
                                    }
                                    renderState.result.diagnostics.appParseSummaryBadge?.let { badge ->
                                        Text(
                                            text = badge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = resp.returnValue.ifEmpty { "(nil)" },
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = ThbCodeFontFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (canRenderWiki) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showingRendered && !renderState.isLoading) {
                            IconButton(
                                onClick = { onRenderAsWiki(true) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "刷新渲染",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        AssistChip(
                            onClick = { onRenderAsWiki(false) },
                            label = {
                                Text(if (showingRendered) "查看源码" else "Wiki 渲染")
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (showingRendered) Icons.Rounded.Code else Icons.Rounded.Preview,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LuaUnitTestSubPane(
    astReport: LuaModuleAnalysisReport?,
    tests: List<LuaUnitTestCase>,
    results: List<LuaUnitTestResult>,
    isRunning: Boolean,
    onRunAll: () -> Unit,
    onAddClick: () -> Unit,
    onDelete: (String) -> Unit,
    onJumpToLine: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val resultById = remember(results) { results.associateBy { it.testId } }
    val passedCount = results.count { it.passed }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "test_toolbar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onAddClick) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("添加用例")
                    }
                    Button(
                        enabled = !isRunning && tests.isNotEmpty(),
                        onClick = onRunAll
                    ) {
                        if (isRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Rounded.Science, null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(if (isRunning) "运行中..." else "全部运行")
                    }
                }
                if (results.isNotEmpty()) {
                    Text(
                        text = "$passedCount/${results.size} 通过",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (passedCount == results.size) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        }
                    )
                }
            }
        }

        if (tests.isEmpty()) {
            item(key = "tests_empty") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "暂无单元测试",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "添加测试用例后，将通过单次 scribunto-console 请求针对当前未保存代码批量校验。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(tests, key = { it.id }) { tc ->
                val res = resultById[tc.id]
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        1.dp,
                        when {
                            res == null -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            res.passed -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            else -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (res != null) {
                                Icon(
                                    imageVector = if (res.passed) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (res.passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tc.name,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "p.${tc.functionName}(${tc.args.entries.joinToString(", ") { "${it.key}=${it.value}" }})",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = ThbCodeFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onDelete(tc.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除")
                            }
                        }

                        if (res != null) {
                            if (!res.errorMessage.isNullOrBlank()) {
                                Text(
                                    text = "错误：${res.errorMessage}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = ThbCodeFontFamily),
                                    color = MaterialTheme.colorScheme.error
                                )
                                res.errorLine?.let { line ->
                                    TextButton(
                                        onClick = { onJumpToLine(line) },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                    ) {
                                        Text("跳转到第 $line 行")
                                    }
                                }
                            }
                            if (res.actual.isNotEmpty() || !res.passed) {
                                Text(
                                    text = "实际输出：${res.actual.take(200).ifEmpty { "(空)" }}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = ThbCodeFontFamily),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (tc.matchMode != LuaTestMatchMode.NOT_ERROR && tc.expected.isNotEmpty()) {
                                Text(
                                    text = "期望（${tc.matchMode.name}）：${tc.expected}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = ThbCodeFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LuaStructureSubPane(
    report: LuaModuleAnalysisReport?,
    onJumpToLine: (Int) -> Unit,
    onOpenDependencyModule: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (report == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("暂无静态分析结果", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Exported functions
        item(key = "sec_exports") {
            StructureSectionCard(title = "导出函数（${report.exportedFunctions.size}）") {
                if (report.exportedFunctions.isEmpty()) {
                    Text("未检测到导出函数", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        report.exportedFunctions.forEach { fn ->
                            AssistChip(
                                onClick = { onJumpToLine(fn.line) },
                                label = {
                                    Text(
                                        text = "${fn.name}(${fn.params.joinToString(", ")}) · L${fn.line}",
                                        fontFamily = ThbCodeFontFamily,
                                        fontSize = 12.sp
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        // 2. Deterministic parameters
        item(key = "sec_params") {
            StructureSectionCard(title = "静态识别参数（${report.deterministicParams.size}）") {
                if (report.deterministicParams.isEmpty()) {
                    Text("未检测到静态参数访问", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        report.deterministicParams.forEach { p ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = p.name + if (p.aliases.isNotEmpty()) " (${p.aliases.joinToString("/")})" else "",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = ThbCodeFontFamily),
                                        fontWeight = FontWeight.Medium
                                    )
                                    val meta = buildList {
                                        if (p.isConditionalGuard) add("条件分支")
                                        p.defaultValue?.let { add("默认: $it") }
                                        if (p.enumValues.isNotEmpty()) add("枚举: ${p.enumValues.take(5).joinToString("/")}")
                                    }.joinToString(" · ")
                                    if (meta.isNotEmpty()) {
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                TextButton(onClick = { onJumpToLine(p.firstLine) }) {
                                    Text("L${p.firstLine}")
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Explicit dynamic boundaries (Layer 3 honest degradation)
        if (report.dynamicBoundaries.isNotEmpty()) {
            item(key = "sec_dynamic") {
                StructureSectionCard(title = "含 Lua 动态逻辑（${report.dynamicBoundaries.size}）") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        report.dynamicBoundaries.forEach { dyn ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = dyn.expression,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = ThbCodeFontFamily)
                                    )
                                    Text(
                                        text = dyn.reason,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = { onJumpToLine(dyn.line) }) {
                                    Text("L${dyn.line}")
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Cross-boundary dependencies
        if (report.dependencies.isNotEmpty()) {
            item(key = "sec_deps") {
                StructureSectionCard(title = "跨边界依赖（${report.dependencies.size}）") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        report.dependencies.forEach { dep ->
                            val kindLabel = when (dep.kind) {
                                LuaDependencyKind.REQUIRE_MODULE -> "require"
                                LuaDependencyKind.LOAD_DATA_MODULE -> "loadData"
                                LuaDependencyKind.EXPAND_TEMPLATE -> "模板"
                                LuaDependencyKind.PARSER_FUNCTION -> "解析函数"
                                LuaDependencyKind.SMW_QUERY -> "SMW"
                                LuaDependencyKind.PAGE_VARIABLE_READ -> "读变量"
                                LuaDependencyKind.PAGE_VARIABLE_WRITE -> "写变量"
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LuaMetricPill(kindLabel)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = dep.target,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = ThbCodeFontFamily),
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (dep.kind == LuaDependencyKind.REQUIRE_MODULE || dep.kind == LuaDependencyKind.LOAD_DATA_MODULE) {
                                    TextButton(onClick = { onOpenDependencyModule(dep.target) }) {
                                        Text("打开")
                                    }
                                } else {
                                    TextButton(onClick = { onJumpToLine(dep.line) }) {
                                        Text("L${dep.line}")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Local Scribunto Lint Diagnostics
        if (report.diagnostics.isNotEmpty()) {
            item(key = "sec_lint") {
                StructureSectionCard(title = "静态检查（${report.diagnostics.size}）") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        report.diagnostics.forEach { diag ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val tint = when (diag.severity) {
                                    LuaLintSeverity.ERROR -> MaterialTheme.colorScheme.error
                                    LuaLintSeverity.WARNING -> MaterialTheme.colorScheme.tertiary
                                    LuaLintSeverity.INFO -> MaterialTheme.colorScheme.primary
                                }
                                Icon(
                                    imageVector = if (diag.severity == LuaLintSeverity.ERROR) Icons.Rounded.ErrorOutline else Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = tint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(text = diag.message, style = MaterialTheme.typography.bodySmall)
                                    if (diag.detail.isNotBlank()) {
                                        Text(
                                            text = diag.detail,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                TextButton(onClick = { onJumpToLine(diag.line) }) {
                                    Text("L${diag.line}")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StructureSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            content()
        }
    }
}

@Composable
private fun AddLuaUnitTestDialog(
    defaultFunction: String,
    suggestedParams: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (LuaUnitTestCase) -> Unit
) {
    var name by remember { mutableStateOf("测试 $defaultFunction") }
    var functionName by remember { mutableStateOf(defaultFunction) }
    var pageTitle by remember { mutableStateOf("") }
    var argsText by remember {
        mutableStateOf(suggestedParams.take(3).joinToString("\n") { "$it=" })
    }
    var matchMode by remember { mutableStateOf(LuaTestMatchMode.CONTAINS) }
    var expected by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加单元测试") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("用例名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = functionName,
                    onValueChange = { functionName = it },
                    label = { Text("导出函数名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pageTitle,
                    onValueChange = { pageTitle = it },
                    label = { Text("模拟页面标题（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = argsText,
                    onValueChange = { argsText = it },
                    label = { Text("参数（每行 键=值）") },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = ThbCodeFontFamily),
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val modes = listOf(
                        LuaTestMatchMode.NOT_ERROR to "不报错",
                        LuaTestMatchMode.CONTAINS to "包含",
                        LuaTestMatchMode.EXACT to "精确匹配",
                        LuaTestMatchMode.REGEX to "正则"
                    )
                    modes.forEach { (m, lbl) ->
                        FilterChip(
                            selected = matchMode == m,
                            onClick = { matchMode = m },
                            label = { Text(lbl) }
                        )
                    }
                }
                if (matchMode != LuaTestMatchMode.NOT_ERROR) {
                    OutlinedTextField(
                        value = expected,
                        onValueChange = { expected = it },
                        label = { Text("期望输出") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && functionName.isNotBlank(),
                onClick = {
                    val parsedArgs = linkedMapOf<String, String>()
                    argsText.lines().forEach { line ->
                        val idx = line.indexOf('=')
                        if (idx > 0) {
                            val k = line.substring(0, idx).trim()
                            val v = line.substring(idx + 1)
                            if (k.isNotEmpty()) parsedArgs[k] = v
                        }
                    }
                    onConfirm(
                        LuaUnitTestCase(
                            id = UUID.randomUUID().toString(),
                            name = name.trim(),
                            functionName = functionName.trim(),
                            pageTitle = pageTitle.trim(),
                            args = parsedArgs,
                            matchMode = matchMode,
                            expected = expected
                        )
                    )
                }
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
