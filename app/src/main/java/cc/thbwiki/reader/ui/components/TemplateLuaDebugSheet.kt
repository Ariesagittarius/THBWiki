package cc.thbwiki.reader.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.lua.analysis.LuaCrossBoundaryDependency
import cc.thbwiki.reader.data.lua.analysis.LuaDependencyKind
import cc.thbwiki.reader.data.lua.analysis.LuaLintSeverity
import cc.thbwiki.reader.data.lua.analysis.LuaModuleAnalysisReport
import cc.thbwiki.reader.data.lua.analysis.LuaModuleAnalyzer
import cc.thbwiki.reader.data.lua.console.ScribuntoConsoleEntry
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.components.editor.WikitextReadOnlySoraView
import cc.thbwiki.reader.ui.screens.special.SpecialTonalBadge
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily
import kotlinx.coroutines.launch

/**
 * MD3E + subtle ACG-toned modal sheet for inspecting and interactively debugging a Lua module
 * referenced by a THBWiki template (`{{#invoke:...}}`).
 *
 * Reuses:
 * - [LuaModuleAnalyzer] / [LuaModuleAnalysisReport] for 3-layer AST static analysis
 * - [WikiRepository.scribuntoConsole] for online Scribunto evaluation
 * - [WikiRepository.previewWikitext] + [WikiBlockView] for native mainspace Wiki rendering
 * - [WikitextReadOnlySoraView] for syntax-highlighted Lua source inspection
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TemplateLuaDebugSheet(
    moduleName: String,
    initialFunctionName: String?,
    passedParams: List<String>,
    luaSource: String,
    existingReport: LuaModuleAnalysisReport?,
    repository: WikiRepository,
    fontScale: Float,
    initialTab: Int = 0,
    onDismiss: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenTemplateInspector: (String) -> Unit,
    onOpenParserFunctionHelp: (functionName: String, hasHash: Boolean, argIndex: Int) -> Unit,
    onCopyText: (label: String, text: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val colorScheme = MaterialTheme.colorScheme
    val fullModuleTitle = remember(moduleName) {
        if (moduleName.startsWith("模块:") || moduleName.startsWith("Module:", ignoreCase = true)) {
            moduleName
        } else {
            "模块:$moduleName"
        }
    }
    val luaReport = remember(fullModuleTitle, luaSource, existingReport) {
        existingReport ?: LuaModuleAnalyzer.analyze(fullModuleTitle, luaSource)
    }

    val acgAccentContainer = lerp(colorScheme.primaryContainer, colorScheme.tertiaryContainer, 0.52f)
    val acgAccentContent = colorScheme.onTertiaryContainer

    var activeTab by remember(moduleName, initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    val defaultExpr = remember(moduleName, initialFunctionName, passedParams, luaReport) {
        buildDefaultLuaExpression(
            exportTable = luaReport.exportedTableName ?: "p",
            functionName = initialFunctionName?.takeIf { it.isNotBlank() }
                ?: luaReport.exportedFunctions.firstOrNull()?.name,
            passedParams = passedParams
        )
    }
    var expression by remember(moduleName, defaultExpr) { mutableStateOf(defaultExpr) }
    var isRunning by remember(moduleName) { mutableStateOf(false) }
    var runError by remember(moduleName) { mutableStateOf<String?>(null) }
    val history = remember(moduleName) { mutableStateListOf<ScribuntoConsoleEntry>() }
    var nextEntryId by remember(moduleName) { mutableIntStateOf(1) }

    // Per-entry Wiki render state (mainspace "沙盒" parse)
    val renderModeByEntry = remember(moduleName) { mutableStateMapOf<Long, Boolean>() }
    val renderedBlocksByEntry = remember(moduleName) { mutableStateMapOf<Long, List<WikiBlock>>() }
    val renderLoadingByEntry = remember(moduleName) { mutableStateMapOf<Long, Boolean>() }
    val renderErrorByEntry = remember(moduleName) { mutableStateMapOf<Long, String>() }

    fun executeExpression(expr: String, forceClear: Boolean = false) {
        val clean = expr.trim()
        if (clean.isEmpty() || isRunning) return
        isRunning = true
        runError = null
        scope.launch {
            runCatching {
                repository.scribuntoConsole.evaluate(
                    title = fullModuleTitle,
                    content = luaSource,
                    question = clean,
                    forceClear = forceClear
                )
            }.onSuccess { resp ->
                val id = nextEntryId++.toLong()
                history.add(0, ScribuntoConsoleEntry(id = id, question = clean, response = resp))
                isRunning = false
            }.onFailure { err ->
                runError = NetworkErrorFormatter.format(err, "Lua 调试").toCompactMessage()
                isRunning = false
            }
        }
    }

    fun requestWikiRender(entryId: Long, wikitext: String) {
        if (renderedBlocksByEntry.containsKey(entryId) || renderLoadingByEntry[entryId] == true) return
        renderLoadingByEntry[entryId] = true
        renderErrorByEntry.remove(entryId)
        scope.launch {
            runCatching {
                repository.previewWikitext(
                    title = "沙盒",
                    wikitext = wikitext,
                    section = null,
                    singleSectionOnly = false,
                    forceRefresh = false
                )
            }.onSuccess { preview ->
                renderedBlocksByEntry[entryId] = preview.blocks
                renderLoadingByEntry[entryId] = false
            }.onFailure { err ->
                renderErrorByEntry[entryId] = NetworkErrorFormatter.format(err, "Wiki 渲染").toCompactMessage()
                renderLoadingByEntry[entryId] = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Sheet Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = acgAccentContainer
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = null,
                        tint = acgAccentContent,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = moduleName.removePrefix("模块:").removePrefix("Module:"),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = ThbCodeFontFamily
                            ),
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        SpecialTonalBadge(
                            text = "Lua",
                            containerColor = acgAccentContainer,
                            contentColor = acgAccentContent
                        )
                    }
                    Text(
                        text = fullModuleTitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = {
                        onDismiss()
                        onOpenArticle(fullModuleTitle)
                    }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "打开模块页",
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            WikiConnectedModeGroup(
                options = listOf("分析", "调试", "源码"),
                selectedIndex = activeTab,
                onSelect = { activeTab = it },
                fillWidth = true,
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider(
                thickness = 0.5.dp,
                color = colorScheme.outlineVariant.copy(alpha = 0.45f)
            )

            AnimatedContent(
                targetState = activeTab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "templateLuaDebugSheetTabs",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 300.dp, max = 560.dp)
            ) { tab ->
                when (tab) {
                    0 -> LuaAnalysisTabContent(
                        report = luaReport,
                        passedParams = passedParams,
                        onDebugFunction = { fnName ->
                            expression = buildDefaultLuaExpression(
                                exportTable = luaReport.exportedTableName ?: "p",
                                functionName = fnName,
                                passedParams = passedParams
                            )
                            activeTab = 1
                        },
                        onOpenDependency = { dep ->
                            when (dep.kind) {
                                LuaDependencyKind.REQUIRE_MODULE,
                                LuaDependencyKind.LOAD_DATA_MODULE -> {
                                    onDismiss()
                                    val title = if (dep.target.startsWith("模块:") || dep.target.startsWith("Module:", true)) {
                                        dep.target
                                    } else {
                                        "模块:${dep.target}"
                                    }
                                    onOpenArticle(title)
                                }
                                LuaDependencyKind.EXPAND_TEMPLATE -> {
                                    onDismiss()
                                    onOpenTemplateInspector(dep.target)
                                }
                                LuaDependencyKind.PARSER_FUNCTION -> {
                                    val raw = dep.target.trim()
                                    onOpenParserFunctionHelp(raw.removePrefix("#"), raw.startsWith("#"), 0)
                                }
                                else -> Unit
                            }
                        }
                    )

                    1 -> LuaInteractiveDebugTabContent(
                        report = luaReport,
                        passedParams = passedParams,
                        expression = expression,
                        onExpressionChange = { expression = it },
                        isRunning = isRunning,
                        runError = runError,
                        history = history,
                        renderModeByEntry = renderModeByEntry,
                        renderedBlocksByEntry = renderedBlocksByEntry,
                        renderLoadingByEntry = renderLoadingByEntry,
                        renderErrorByEntry = renderErrorByEntry,
                        fontScale = fontScale,
                        onRun = { executeExpression(expression, forceClear = false) },
                        onResetSession = {
                            history.clear()
                            runError = null
                            if (expression.isNotBlank()) {
                                executeExpression(expression, forceClear = true)
                            }
                        },
                        onToggleRender = { entryId, text ->
                            val next = !(renderModeByEntry[entryId] ?: false)
                            renderModeByEntry[entryId] = next
                            if (next) requestWikiRender(entryId, text)
                        },
                        onCopyOutput = { text -> onCopyText("Lua 输出", text) },
                        onOpenArticle = { title ->
                            onDismiss()
                            onOpenArticle(title)
                        }
                    )

                    else -> LuaSourceTabContent(
                        fullModuleTitle = fullModuleTitle,
                        luaSource = luaSource,
                        fontScale = fontScale,
                        onOpenArticle = { title ->
                            onDismiss()
                            onOpenArticle(title)
                        },
                        onOpenTemplateInspector = { tpl ->
                            onDismiss()
                            onOpenTemplateInspector(tpl)
                        },
                        onOpenParserFunctionHelp = onOpenParserFunctionHelp,
                        onCopy = { onCopyText(fullModuleTitle, luaSource) }
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LuaAnalysisTabContent(
    report: LuaModuleAnalysisReport,
    passedParams: List<String>,
    onDebugFunction: (String) -> Unit,
    onOpenDependency: (LuaCrossBoundaryDependency) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val acgAccentContainer = lerp(colorScheme.primaryContainer, colorScheme.tertiaryContainer, 0.52f)
    val acgAccentContent = colorScheme.onTertiaryContainer

    LazyColumn(
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        // Overview metric pills
        item(key = "lua_metrics") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                SpecialTonalBadge(
                    text = "导出 ${report.exportedFunctions.size}",
                    containerColor = acgAccentContainer,
                    contentColor = acgAccentContent
                )
                SpecialTonalBadge(
                    text = "参数 ${report.deterministicParams.size}",
                    containerColor = colorScheme.primaryContainer.copy(alpha = 0.85f),
                    contentColor = colorScheme.onPrimaryContainer
                )
                if (report.dependencies.isNotEmpty()) {
                    SpecialTonalBadge(
                        text = "依赖 ${report.dependencies.size}",
                        containerColor = colorScheme.secondaryContainer.copy(alpha = 0.85f),
                        contentColor = colorScheme.onSecondaryContainer
                    )
                }
                if (report.errorCount > 0 || report.warningCount > 0) {
                    SpecialTonalBadge(
                        text = "诊断 ${report.errorCount}错/${report.warningCount}警",
                        containerColor = if (report.errorCount > 0) colorScheme.errorContainer else colorScheme.tertiaryContainer,
                        contentColor = if (report.errorCount > 0) colorScheme.onErrorContainer else colorScheme.onTertiaryContainer
                    )
                } else {
                    SpecialTonalBadge(
                        text = "静态正常",
                        containerColor = colorScheme.surfaceContainerHigh,
                        contentColor = colorScheme.onSurfaceVariant
                    )
                }
                if (report.hasDynamicLogic) {
                    SpecialTonalBadge(
                        text = "含动态边界",
                        containerColor = colorScheme.tertiaryContainer.copy(alpha = 0.85f),
                        contentColor = colorScheme.onTertiaryContainer
                    )
                }
            }
        }

        // Exported functions
        if (report.exportedFunctions.isNotEmpty()) {
            item(key = "hdr_exports") {
                SheetMiniHeader(title = "导出函数", count = report.exportedFunctions.size)
            }
            itemsIndexed(
                items = report.exportedFunctions,
                key = { idx, fn -> "fn_${fn.name}_$idx" }
            ) { idx, fn ->
                WikiSegmentedItemContainer(
                    index = idx,
                    count = report.exportedFunctions.size,
                    containerColor = colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            val sig = buildString {
                                append(fn.name)
                                append('(')
                                append(fn.params.joinToString(", "))
                                if (fn.hasVararg) {
                                    if (fn.params.isNotEmpty()) append(", ")
                                    append("...")
                                }
                                append(')')
                            }
                            Text(
                                text = sig,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = ThbCodeFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildList {
                                    add("L${fn.line}")
                                    if (fn.acceptsFrame) add("frame 入口")
                                }.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            onClick = { onDebugFunction(fn.name) },
                            shape = CircleShape,
                            color = acgAccentContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = acgAccentContent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "调试",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = acgAccentContent
                                )
                            }
                        }
                    }
                }
            }
            item(key = "sp_exports") { Spacer(Modifier.height(8.dp)) }
        }

        // Template-passed params
        if (passedParams.isNotEmpty()) {
            item(key = "hdr_passed") {
                SheetMiniHeader(title = "模板入参", count = passedParams.size)
            }
            item(key = "passed_chips") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    passedParams.forEach { p ->
                        SpecialTonalBadge(
                            text = p,
                            containerColor = colorScheme.primaryContainer.copy(alpha = 0.78f),
                            contentColor = colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }

        // Diagnostics
        if (report.diagnostics.isNotEmpty()) {
            item(key = "hdr_diag") {
                SheetMiniHeader(title = "静态诊断", count = report.diagnostics.size)
            }
            itemsIndexed(
                items = report.diagnostics,
                key = { idx, d -> "diag_${d.ruleId}_${d.line}_$idx" }
            ) { idx, diag ->
                val isErr = diag.severity == LuaLintSeverity.ERROR
                val tint = if (isErr) colorScheme.error else colorScheme.tertiary
                WikiSegmentedItemContainer(
                    index = idx,
                    count = report.diagnostics.size,
                    containerColor = colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isErr) Icons.Rounded.ErrorOutline else Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(16.dp)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = diag.message,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = "L${diag.line} · ${diag.ruleId}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            item(key = "sp_diag") { Spacer(Modifier.height(8.dp)) }
        }

        // Cross-boundary dependencies
        if (report.dependencies.isNotEmpty()) {
            item(key = "hdr_deps") {
                SheetMiniHeader(title = "跨边界依赖", count = report.dependencies.size)
            }
            itemsIndexed(
                items = report.dependencies,
                key = { idx, d -> "dep_${d.kind.name}_${d.target}_$idx" }
            ) { idx, dep ->
                val clickable = dep.kind in setOf(
                    LuaDependencyKind.REQUIRE_MODULE,
                    LuaDependencyKind.LOAD_DATA_MODULE,
                    LuaDependencyKind.EXPAND_TEMPLATE,
                    LuaDependencyKind.PARSER_FUNCTION
                )
                WikiSegmentedItemContainer(
                    index = idx,
                    count = report.dependencies.size,
                    containerColor = colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (clickable) Modifier.clickable { onOpenDependency(dep) } else Modifier)
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SpecialTonalBadge(
                            text = depKindLabel(dep.kind),
                            containerColor = colorScheme.secondaryContainer.copy(alpha = 0.85f),
                            contentColor = colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = dep.target,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = ThbCodeFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "L${dep.line}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            item(key = "sp_deps") { Spacer(Modifier.height(8.dp)) }
        }

        // Dynamic boundaries
        if (report.dynamicBoundaries.isNotEmpty()) {
            item(key = "hdr_dyn") {
                SheetMiniHeader(title = "动态边界", count = report.dynamicBoundaries.size)
            }
            itemsIndexed(
                items = report.dynamicBoundaries,
                key = { idx, b -> "dyn_${b.line}_$idx" }
            ) { idx, boundary ->
                WikiSegmentedItemContainer(
                    index = idx,
                    count = report.dynamicBoundaries.size,
                    containerColor = colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = boundary.reason,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "L${boundary.line} · ${boundary.expression}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LuaInteractiveDebugTabContent(
    report: LuaModuleAnalysisReport,
    passedParams: List<String>,
    expression: String,
    onExpressionChange: (String) -> Unit,
    isRunning: Boolean,
    runError: String?,
    history: List<ScribuntoConsoleEntry>,
    renderModeByEntry: Map<Long, Boolean>,
    renderedBlocksByEntry: Map<Long, List<WikiBlock>>,
    renderLoadingByEntry: Map<Long, Boolean>,
    renderErrorByEntry: Map<Long, String>,
    fontScale: Float,
    onRun: () -> Unit,
    onResetSession: () -> Unit,
    onToggleRender: (Long, String) -> Unit,
    onCopyOutput: (String) -> Unit,
    onOpenArticle: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val acgAccentContainer = lerp(colorScheme.primaryContainer, colorScheme.tertiaryContainer, 0.52f)
    val acgAccentContent = colorScheme.onTertiaryContainer

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Quick function preset chips
        if (report.exportedFunctions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val exportTable = report.exportedTableName ?: "p"
                report.exportedFunctions.take(8).forEach { fn ->
                    Surface(
                        onClick = {
                            onExpressionChange(
                                buildDefaultLuaExpression(exportTable, fn.name, passedParams)
                            )
                        },
                        shape = CircleShape,
                        color = colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = "${fn.name}()",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = ThbCodeFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        // Expression input + Run / Reset
        OutlinedTextField(
            value = expression,
            onValueChange = onExpressionChange,
            placeholder = {
                Text(
                    text = "=p.main(mw.getCurrentFrame())",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = ThbCodeFontFamily)
                )
            },
            textStyle = MaterialTheme.typography.bodySmall.copy(
                fontFamily = ThbCodeFontFamily,
                lineHeight = 18.sp
            ),
            minLines = 2,
            maxLines = 4,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = onRun,
                enabled = !isRunning && expression.isNotBlank(),
                shape = CircleShape,
                modifier = Modifier.weight(1f)
            ) {
                if (isRunning) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Spacer(Modifier.size(6.dp))
                Text(if (isRunning) "运行中…" else "运行")
            }
            IconButton(
                onClick = onResetSession,
                enabled = !isRunning
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "重置会话",
                    tint = colorScheme.onSurfaceVariant
                )
            }
        }

        if (!runError.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = runError,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // Console output history
        if (history.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(0.6.dp, colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "输入 Lua 表达式并运行，支持实时 Scribunto 求值与 Wiki 渲染。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                itemsIndexed(
                    items = history,
                    key = { _, e -> e.id }
                ) { _, entry ->
                    val resp = entry.response
                    val rawResult = resp.returnValue
                    val canWikiRender = !resp.isError && looksLikeWikitext(rawResult)
                    val isRendered = renderModeByEntry[entry.id] == true
                    val isRenderLoading = renderLoadingByEntry[entry.id] == true
                    val renderedBlocks = renderedBlocksByEntry[entry.id]
                    val renderErr = renderErrorByEntry[entry.id]

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (resp.isError) colorScheme.errorContainer.copy(alpha = 0.5f) else colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            0.6.dp,
                            if (resp.isError) colorScheme.error.copy(alpha = 0.4f) else colorScheme.outlineVariant.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "> ${entry.question}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = ThbCodeFontFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${resp.durationMs}ms",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                                    color = colorScheme.onSurfaceVariant
                                )
                            }

                            if (resp.printOutput.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = resp.printOutput.trimEnd(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                                        color = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }

                            if (resp.isError) {
                                Text(
                                    text = buildString {
                                        resp.errorLine?.let { append("L$it: ") }
                                        append(resp.errorMessage.orEmpty().ifBlank { "执行出错" })
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = ThbCodeFontFamily),
                                    color = colorScheme.onErrorContainer
                                )
                            } else {
                                if (isRendered) {
                                    when {
                                        isRenderLoading -> {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.padding(vertical = 4.dp)
                                            ) {
                                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                                                Text(
                                                    text = "渲染中…",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        !renderErr.isNullOrBlank() -> {
                                            Text(
                                                text = renderErr,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colorScheme.error
                                            )
                                        }
                                        renderedBlocks != null -> {
                                            var revealedHeimu by remember(entry.id) { mutableStateOf(emptySet<String>()) }
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                renderedBlocks.forEach { block ->
                                                    WikiBlockView(
                                                        block = block,
                                                        fontScale = fontScale,
                                                        revealedHeimuIds = revealedHeimu,
                                                        onToggleHeimu = { hid ->
                                                            revealedHeimu = if (hid in revealedHeimu) revealedHeimu - hid else revealedHeimu + hid
                                                        },
                                                        onWikiLinkClick = onOpenArticle,
                                                        onRedLinkClick = onOpenArticle,
                                                        onExternalLinkClick = {},
                                                        onFootnoteClick = {},
                                                        onImageClick = {}
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Text(
                                        text = rawResult.ifBlank { "(空返回)" },
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = ThbCodeFontFamily,
                                            lineHeight = 18.sp
                                        ),
                                        color = colorScheme.onSurface
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (canWikiRender) {
                                        Surface(
                                            onClick = { onToggleRender(entry.id, rawResult) },
                                            shape = CircleShape,
                                            color = if (isRendered) acgAccentContainer else colorScheme.surfaceContainerHigh
                                        ) {
                                            Text(
                                                text = if (isRendered) "纯文本" else "Wiki 渲染",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = if (isRendered) acgAccentContent else colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                        Spacer(Modifier.size(6.dp))
                                    }
                                    if (rawResult.isNotBlank()) {
                                        Surface(
                                            onClick = { onCopyOutput(rawResult) },
                                            shape = CircleShape,
                                            color = colorScheme.surfaceContainerHigh,
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ContentCopy,
                                                    contentDescription = "复制",
                                                    tint = colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    }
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
private fun LuaSourceTabContent(
    fullModuleTitle: String,
    luaSource: String,
    fontScale: Float,
    onOpenArticle: (String) -> Unit,
    onOpenTemplateInspector: (String) -> Unit,
    onOpenParserFunctionHelp: (functionName: String, hasHash: Boolean, argIndex: Int) -> Unit,
    onCopy: () -> Unit
) {
    if (luaSource.isBlank()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "未获取到模块源码",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        WikitextReadOnlySoraView(
            title = fullModuleTitle,
            code = luaSource,
            isLua = true,
            fontScale = fontScale,
            height = 460.dp,
            allowFullscreen = true,
            onOpenArticle = onOpenArticle,
            onOpenTemplateInspector = onOpenTemplateInspector,
            onOpenParserFunctionHelp = onOpenParserFunctionHelp,
            onCopy = onCopy,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SheetMiniHeader(
    title: String,
    count: Int
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Code,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        SpecialTonalBadge(
            text = count.toString(),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun depKindLabel(kind: LuaDependencyKind): String = when (kind) {
    LuaDependencyKind.REQUIRE_MODULE -> "require"
    LuaDependencyKind.LOAD_DATA_MODULE -> "loadData"
    LuaDependencyKind.EXPAND_TEMPLATE -> "模板"
    LuaDependencyKind.PARSER_FUNCTION -> "函式"
    LuaDependencyKind.SMW_QUERY -> "SMW"
    LuaDependencyKind.PAGE_VARIABLE_READ -> "读变量"
    LuaDependencyKind.PAGE_VARIABLE_WRITE -> "写变量"
}

private fun buildDefaultLuaExpression(
    exportTable: String,
    functionName: String?,
    passedParams: List<String>
): String {
    val tbl = exportTable.ifBlank { "p" }
    val fn = functionName?.trim().orEmpty()
    if (fn.isEmpty()) return "=$tbl"
    val argsSnippet = if (passedParams.isEmpty()) {
        ""
    } else {
        passedParams.take(4).joinToString(", ") { raw ->
            val escaped = raw.replace("\\", "\\\\").replace("'", "\\'")
            "['$escaped'] = ''"
        }
    }
    return if (argsSnippet.isEmpty()) {
        "=$tbl.$fn(mw.getCurrentFrame())"
    } else {
        "=$tbl.$fn(mw.getCurrentFrame():newChild{ args = { $argsSnippet } })"
    }
}

private fun looksLikeWikitext(text: String): Boolean {
    if (text.isBlank()) return false
    return text.contains("[[") ||
        text.contains("{{") ||
        text.contains("{|") ||
        text.contains("<") ||
        text.contains("'''")
}
