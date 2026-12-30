package cc.thbwiki.reader.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.template.InspectedTemplateBundle
import cc.thbwiki.reader.data.template.InspectedTemplateParam
import cc.thbwiki.reader.data.template.ParamTreeEntry
import cc.thbwiki.reader.data.template.TemplateDependencyGraphBuilder
import cc.thbwiki.reader.data.template.TemplateIndexedParamGroup
import cc.thbwiki.reader.data.template.TemplateInspectionReport
import cc.thbwiki.reader.data.template.TemplateParamNecessity
import cc.thbwiki.reader.data.template.TemplateParamTypeHint
import cc.thbwiki.reader.data.template.TemplateParserFunctionCategory
import cc.thbwiki.reader.data.template.WikitextTemplateAnalyzer
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.IndexedGroupMemberChipList
import cc.thbwiki.reader.ui.components.ParamDependencyClusterCard
import cc.thbwiki.reader.ui.components.TemplateLayeredDagCard
import cc.thbwiki.reader.ui.components.TemplateLuaDebugSheet
import cc.thbwiki.reader.ui.components.TemplateParamSemanticBadges
import cc.thbwiki.reader.ui.components.WikiBlockView
import cc.thbwiki.reader.ui.components.WikiConnectedModeGroup
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.components.buildTemplateParamMetaLine
import cc.thbwiki.reader.ui.components.groupDeprecationState
import cc.thbwiki.reader.ui.components.isParamDeprecated
import cc.thbwiki.reader.ui.components.wikiCollapseTransition
import cc.thbwiki.reader.ui.components.wikiDirectionalContentTransform
import cc.thbwiki.reader.ui.components.wikiExpandTransition
import cc.thbwiki.reader.ui.navigation.ExternalBrowserLauncher
import cc.thbwiki.reader.ui.screens.special.SpecialEmptyStateCard
import cc.thbwiki.reader.ui.screens.special.SpecialErrorStateCard
import cc.thbwiki.reader.ui.screens.special.SpecialSearchInputBar
import cc.thbwiki.reader.ui.screens.special.SpecialTonalBadge
import cc.thbwiki.reader.ui.components.editor.EditorParserFunctionDocSheet
import cc.thbwiki.reader.ui.components.editor.WikitextReadOnlySoraView
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
import kotlinx.coroutines.launch

private data class LuaInspectTarget(
    val moduleName: String,
    val functionName: String?,
    val passedParams: List<String>,
    val initialTab: Int
)

private sealed interface InspectorLoadState {
    data object Loading : InspectorLoadState
    data class Loaded(val bundle: InspectedTemplateBundle) : InspectorLoadState
    data class Error(val message: String) : InspectorLoadState
}

private sealed interface ParamDisplayEntry {
    val stableKey: String

    data class Single(val param: InspectedTemplateParam) : ParamDisplayEntry {
        override val stableKey: String get() = "p_${param.name}"
    }

    data class Group(
        val group: TemplateIndexedParamGroup,
        val members: List<InspectedTemplateParam>
    ) : ParamDisplayEntry {
        override val stableKey: String get() = "g_${group.groupKey}"
    }
}

/**
 * Pure-native MD3E Template Detail & Static Analysis Inspector.
 *
 * Three capsule tabs:
 * - `参数`: fused TemplateData + Wikitext + `/doc` + Lua parameters with semantic capsules and one-tap copy/insert.
 * - `文档`: native `WikiBlockView` rendering of `/doc` or `<noinclude>` docs + call skeleton card (zero WebView).
 * - `结构`: subtemplates (drill-down), Lua `#invoke` modules, page variables, array loops, SMW properties, and collapsible source preview.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TemplateInspectorScreen(
    templateName: String,
    repository: WikiRepository,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenTemplateInspector: (String) -> Unit,
    onInsertSnippet: ((String) -> Unit)? = null,
    liveWikitextOverride: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val adaptive = rememberThbAdaptiveMetrics()
    val fontScale by repository.preferences.fontScale.collectAsState(initial = 1.0f)
    val parserFunctionDocStatus by repository.parserFunctionDocs.status.collectAsState()
    var inspectedParserFunction by remember { mutableStateOf<Triple<String, Boolean, Int?>?>(null) }
    var inspectedLuaTarget by remember { mutableStateOf<LuaInspectTarget?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        repository.parserFunctionDocs.ensureLoaded()
    }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val searchFocusRequester = remember { FocusRequester() }

    val resolvedTarget = remember(templateName) {
        WikitextTemplateAnalyzer.resolveInspectionTarget(templateName)
    }
    val targetKey = remember(templateName, resolvedTarget) {
        resolvedTarget.fetchTitle.ifBlank { templateName.trim() }
    }

    var activeTab by rememberSaveable(targetKey) { mutableIntStateOf(0) }
    var searchExpanded by rememberSaveable(targetKey) { mutableStateOf(false) }
    var paramQuery by rememberSaveable(targetKey) { mutableStateOf("") }
    var refreshNonce by remember(targetKey) { mutableIntStateOf(0) }
    var loadState by remember(targetKey, liveWikitextOverride) {
        mutableStateOf<InspectorLoadState>(InspectorLoadState.Loading)
    }

    LaunchedEffect(searchExpanded) {
        if (searchExpanded) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(templateName, liveWikitextOverride, refreshNonce) {
        loadState = InspectorLoadState.Loading
        runCatching {
            repository.templateBrowser.inspectTemplate(
                templateName = templateName,
                forceRefresh = refreshNonce > 0,
                overrideRawWikitext = liveWikitextOverride
            )
        }.onSuccess { bundle ->
            loadState = InspectorLoadState.Loaded(bundle)
        }.onFailure { err ->
            loadState = InspectorLoadState.Error(
                NetworkErrorFormatter.format(err, "模板详情").toCompactMessage()
            )
        }
    }

    val loadedBundle = (loadState as? InspectorLoadState.Loaded)?.bundle
    val report = loadedBundle?.report
    val displayTitle = resolvedTarget.displayName.ifBlank {
        report?.templateName?.ifBlank { templateName.trim() } ?: templateName.trim()
    }
    val displayFullTitle = report?.fullTitle?.ifBlank { resolvedTarget.fetchTitle } ?: resolvedTarget.fetchTitle
    val subtitleLine = when {
        liveWikitextOverride != null -> "$displayFullTitle · 当前编辑源码"
        resolvedTarget.isNonTemplatePage -> "$displayFullTitle · 普通页面静态分析"
        else -> displayFullTitle
    }

    fun copyOrNotify(label: String, text: String, feedback: String) {
        copyTemplateInspectorText(context, label, text)
        scope.launch { snackbarHostState.showSnackbar(feedback) }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding()
            )
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                subtitle = {
                    Text(
                        text = subtitleLine,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (searchExpanded) {
                                searchExpanded = false
                                paramQuery = ""
                            } else {
                                searchExpanded = true
                                activeTab = 0
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = if (searchExpanded) "关闭参数搜索" else "搜索参数"
                        )
                    }
                    IconButton(
                        onClick = { onOpenArticle(displayFullTitle) }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Article,
                            contentDescription = "查看词条"
                        )
                    }
                    IconButton(
                        enabled = report != null && report.callSkeleton.isNotBlank(),
                        onClick = {
                            report?.callSkeleton?.takeIf { it.isNotBlank() }?.let { skeleton ->
                                copyOrNotify("模板调用骨架", skeleton, "已复制调用骨架")
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "复制骨架"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            val hPad = adaptive.browseHorizontalPadding
            Column(
                modifier = Modifier
                    .widthIn(max = adaptive.browseMaxWidth)
                    .fillMaxSize()
            ) {
                AnimatedVisibility(
                    visible = searchExpanded,
                    enter = wikiExpandTransition(),
                    exit = wikiCollapseTransition()
                ) {
                    SpecialSearchInputBar(
                        value = paramQuery,
                        onValueChange = {
                            paramQuery = it
                            if (activeTab != 0) activeTab = 0
                        },
                        placeholder = "筛选参数名、枚举或说明",
                        leadingIcon = Icons.Rounded.Tune,
                        onSubmit = {},
                        modifier = Modifier
                            .padding(horizontal = hPad, vertical = 6.dp)
                            .focusRequester(searchFocusRequester)
                    )
                }

                WikiConnectedModeGroup(
                    options = listOf("参数", "文档", "结构"),
                    selectedIndex = activeTab,
                    onSelect = { activeTab = it },
                    fillWidth = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = hPad, vertical = 8.dp)
                )

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )

                when (val current = loadState) {
                    InspectorLoadState.Loading -> {
                        ExpressiveLoadingView(
                            message = "静态分析模板中…",
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    is InspectorLoadState.Error -> {
                        SpecialErrorStateCard(
                            message = current.message,
                            onRetry = { refreshNonce++ },
                            modifier = Modifier.padding(horizontal = hPad)
                        )
                    }

                    is InspectorLoadState.Loaded -> {
                        val bundle = current.bundle
                        val forwardTransform = wikiDirectionalContentTransform(forward = true, slideDistance = 16.dp)
                        val backwardTransform = wikiDirectionalContentTransform(forward = false, slideDistance = 16.dp)
                        AnimatedContent(
                            targetState = activeTab,
                            transitionSpec = {
                                if (reduceMotion) {
                                    fadeIn(snap()) togetherWith fadeOut(snap())
                                } else if (targetState >= initialState) {
                                    forwardTransform
                                } else {
                                    backwardTransform
                                }
                            },
                            label = "templateInspectorTabs",
                            modifier = Modifier.weight(1f)
                        ) { tab ->
                            when (tab) {
                                0 -> InspectorParamsTab(
                                    report = bundle.report,
                                    query = paramQuery,
                                    horizontalPadding = hPad,
                                    onParamAction = { param ->
                                        val snippet = "|${param.name} = "
                                        if (onInsertSnippet != null) {
                                            onInsertSnippet(snippet)
                                            scope.launch { snackbarHostState.showSnackbar("已插入 $snippet") }
                                        } else {
                                            copyOrNotify("模板参数", snippet, "已复制 $snippet")
                                        }
                                    },
                                    onClearQuery = { paramQuery = "" },
                                    onOpenArticle = { onOpenArticle(bundle.report.fullTitle) },
                                    onOpenRedirectTarget = { target -> onOpenTemplateInspector(target) }
                                )

                                1 -> InspectorDocTab(
                                    bundle = bundle,
                                    fontScale = fontScale,
                                    horizontalPadding = hPad,
                                    hasInsertCallback = onInsertSnippet != null,
                                    onCopySkeleton = {
                                        copyOrNotify("模板调用骨架", bundle.report.callSkeleton, "已复制调用骨架")
                                    },
                                    onInsertSkeleton = {
                                        onInsertSnippet?.invoke(bundle.report.callSkeleton)
                                        scope.launch { snackbarHostState.showSnackbar("已插入调用骨架") }
                                    },
                                    onOpenArticle = onOpenArticle,
                                    onOpenExternalLink = { url ->
                                        ExternalBrowserLauncher.openInExternalBrowser(context, url)
                                    },
                                    onFootnoteNotice = { msg ->
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                    },
                                    onSwitchToParams = { activeTab = 0 }
                                )

                                else -> InspectorStructureTab(
                                    report = bundle.report,
                                    fontScale = fontScale,
                                    horizontalPadding = hPad,
                                    onOpenTemplateInspector = onOpenTemplateInspector,
                                    onOpenArticle = onOpenArticle,
                                    onOpenParserFunctionHelp = { fnName, hasHash, argIdx ->
                                        inspectedParserFunction = Triple(fnName, hasHash, argIdx)
                                    },
                                    onInspectLuaModule = { modName, fnName, passedParams, initialTab ->
                                        inspectedLuaTarget = LuaInspectTarget(
                                            moduleName = modName,
                                            functionName = fnName,
                                            passedParams = passedParams,
                                            initialTab = initialTab
                                        )
                                    },
                                    onCopySource = { label, code ->
                                        copyOrNotify(label, code, "已复制$label")
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    inspectedLuaTarget?.let { target ->
        val currentReport = (loadState as? InspectorLoadState.Loaded)?.bundle?.report
        val luaSource = currentReport?.luaSources?.get("模块:${target.moduleName}")
            ?: currentReport?.luaSources?.get("Module:${target.moduleName}")
            ?: currentReport?.luaSources?.get(target.moduleName)
            ?: ""
        val luaReport = currentReport?.luaModuleReports?.get(target.moduleName)
        TemplateLuaDebugSheet(
            moduleName = target.moduleName,
            initialFunctionName = target.functionName,
            passedParams = target.passedParams,
            luaSource = luaSource,
            existingReport = luaReport,
            repository = repository,
            fontScale = fontScale,
            initialTab = target.initialTab,
            onDismiss = { inspectedLuaTarget = null },
            onOpenArticle = onOpenArticle,
            onOpenTemplateInspector = onOpenTemplateInspector,
            onOpenParserFunctionHelp = { fnName, hasHash, argIdx ->
                inspectedParserFunction = Triple(fnName, hasHash, argIdx)
            },
            onCopyText = { label, text ->
                copyOrNotify(label, text, "已复制$label")
            }
        )
    }

    inspectedParserFunction?.let { (fnName, hasHash, activeArgIdx) ->
        val resolvedEntry = repository.parserFunctionDocs.lookup(fnName)
        EditorParserFunctionDocSheet(
            functionName = fnName,
            hasHashPrefix = hasHash,
            activeParamIndex = activeArgIdx,
            docEntry = resolvedEntry,
            docStatus = parserFunctionDocStatus,
            onDismiss = { inspectedParserFunction = null },
            onDownloadOrUpdate = {
                scope.launch {
                    repository.parserFunctionDocs.downloadLatest()
                }
            },
            onInsertExample = { code ->
                copyOrNotify("函数示例", code, "已复制函数示例")
            },
            onOpenHelpPage = { helpTarget ->
                inspectedParserFunction = null
                onOpenArticle(helpTarget)
            },
            onCopiedNotice = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            }
        )
    }
}

@Composable
private fun InspectorParamsTab(
    report: TemplateInspectionReport,
    query: String,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    onParamAction: (InspectedTemplateParam) -> Unit,
    onClearQuery: () -> Unit,
    onOpenArticle: () -> Unit,
    onOpenRedirectTarget: (String) -> Unit
) {
    val expandedGroups = remember(report.fullTitle) { mutableStateMapOf<String, Boolean>() }
    var useDependencyTree by rememberSaveable(report.fullTitle) { mutableStateOf(true) }
    val cleanQuery = query.trim().lowercase()

    val flatEntries = remember(report.params, report.indexedGroups, cleanQuery) {
        if (cleanQuery.isNotEmpty()) {
            report.params
                .filter { p ->
                    p.name.lowercase().contains(cleanQuery) ||
                        p.label.lowercase().contains(cleanQuery) ||
                        p.description.lowercase().contains(cleanQuery) ||
                        p.aliases.any { it.lowercase().contains(cleanQuery) } ||
                        p.enumValues.any { it.lowercase().contains(cleanQuery) } ||
                        p.smwProperties.any { it.lowercase().contains(cleanQuery) } ||
                        (p.indexedGroupKey?.lowercase()?.contains(cleanQuery) == true)
                }
                .map { ParamDisplayEntry.Single(it) }
        } else {
            val groupMap = report.indexedGroups.associateBy { it.groupKey }
            val membersByGroup = report.params
                .filter { it.indexedGroupKey != null }
                .groupBy { it.indexedGroupKey!! }
            val emittedGroups = HashSet<String>()
            val out = mutableListOf<ParamDisplayEntry>()
            for (p in report.params) {
                val gKey = p.indexedGroupKey
                val grp = gKey?.let { groupMap[it] }
                if (grp != null) {
                    if (emittedGroups.add(gKey)) {
                        val members = membersByGroup[gKey].orEmpty()
                        out += ParamDisplayEntry.Group(group = grp, members = members)
                    }
                } else {
                    out += ParamDisplayEntry.Single(p)
                }
            }
            out
        }
    }

    val treeEntries = remember(report.params, report.indexedGroups, report.dependencies) {
        if (report.dependencies.isEmpty()) {
            emptyList()
        } else {
            TemplateDependencyGraphBuilder.buildParamTree(report)
        }
    }
    val hasDependencyClusters = remember(treeEntries) {
        treeEntries.any { it is ParamTreeEntry.DependencyCluster }
    }
    val showTreeView = cleanQuery.isEmpty() && hasDependencyClusters && useDependencyTree

    if (flatEntries.isEmpty()) {
        SpecialEmptyStateCard(
            icon = if (cleanQuery.isNotEmpty()) Icons.Rounded.SearchOff else Icons.Rounded.Tune,
            title = if (cleanQuery.isNotEmpty()) "无匹配参数" else "未检测到显式参数",
            description = if (cleanQuery.isNotEmpty()) {
                "尝试更换关键词。"
            } else if (report.isRedirect && !report.redirectTarget.isNullOrBlank()) {
                "该模板重定向至「${report.redirectTarget}」。"
            } else {
                "该模板可能无参数，或仅由子模板渲染。"
            },
            actionLabel = when {
                cleanQuery.isNotEmpty() -> "清空搜索"
                report.isRedirect && !report.redirectTarget.isNullOrBlank() -> "查看目标模板"
                else -> "查看词条"
            },
            onAction = {
                when {
                    cleanQuery.isNotEmpty() -> onClearQuery()
                    report.isRedirect && !report.redirectTarget.isNullOrBlank() ->
                        onOpenRedirectTarget(report.redirectTarget)
                    else -> onOpenArticle()
                }
            },
            modifier = Modifier.padding(horizontal = horizontalPadding)
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = horizontalPadding,
            end = horizontalPadding,
            top = 8.dp,
            bottom = 28.dp
        ),
        verticalArrangement = Arrangement.spacedBy(if (showTreeView) 8.dp else ListItemDefaults.SegmentedGap)
    ) {
        if (report.isRedirect && !report.redirectTarget.isNullOrBlank()) {
            item(key = "redirect_notice") {
                RedirectNoticeBanner(
                    target = report.redirectTarget,
                    onOpenTarget = { onOpenRedirectTarget(report.redirectTarget) },
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
        }

        if (cleanQuery.isEmpty() && hasDependencyClusters) {
            item(key = "param_view_mode_bar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "发现 ${report.dependencies.size} 条参数依赖",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    WikiConnectedModeGroup(
                        options = listOf("依赖树", "平铺"),
                        selectedIndex = if (useDependencyTree) 0 else 1,
                        onSelect = { useDependencyTree = (it == 0) },
                        fillWidth = false
                    )
                }
            }
        }

        if (showTreeView) {
            itemsIndexed(
                items = treeEntries,
                key = { _, entry -> entry.stableKey }
            ) { _, entry ->
                when (entry) {
                    is ParamTreeEntry.DependencyCluster -> {
                        ParamDependencyClusterCard(
                            cluster = entry,
                            onParamClick = onParamAction
                        )
                    }

                    is ParamTreeEntry.StandaloneParam -> {
                        ParamItemRow(
                            param = entry.param,
                            index = 0,
                            count = 1,
                            onClick = { onParamAction(entry.param) }
                        )
                    }

                    is ParamTreeEntry.StandaloneGroup -> {
                        val isExpanded = expandedGroups[entry.group.groupKey] == true
                        IndexedParamGroupRow(
                            group = entry.group,
                            members = entry.members,
                            expanded = isExpanded,
                            index = 0,
                            count = 1,
                            onToggleExpand = { expandedGroups[entry.group.groupKey] = !isExpanded },
                            onParamClick = onParamAction
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = flatEntries,
                key = { _, entry -> entry.stableKey }
            ) { idx, entry ->
                when (entry) {
                    is ParamDisplayEntry.Single -> {
                        ParamItemRow(
                            param = entry.param,
                            index = idx,
                            count = flatEntries.size,
                            onClick = { onParamAction(entry.param) }
                        )
                    }

                    is ParamDisplayEntry.Group -> {
                        val isExpanded = expandedGroups[entry.group.groupKey] == true
                        IndexedParamGroupRow(
                            group = entry.group,
                            members = entry.members,
                            expanded = isExpanded,
                            index = idx,
                            count = flatEntries.size,
                            onToggleExpand = { expandedGroups[entry.group.groupKey] = !isExpanded },
                            onParamClick = onParamAction
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParamItemRow(
    param: InspectedTemplateParam,
    index: Int,
    count: Int,
    onClick: () -> Unit
) {
    val metaLine = remember(param) { buildTemplateParamMetaLine(param) }
    val deprecated = isParamDeprecated(param)

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = if (deprecated) {
            MaterialTheme.colorScheme.surfaceContainerLowest
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 15.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = param.name,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFamily = ThbCodeFontFamily,
                        textDecoration = if (deprecated) TextDecoration.LineThrough else TextDecoration.None
                    ),
                    color = if (deprecated) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                TemplateParamSemanticBadges(param = param)
            }

            if (metaLine.isNotBlank()) {
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IndexedParamGroupRow(
    group: TemplateIndexedParamGroup,
    members: List<InspectedTemplateParam>,
    expanded: Boolean,
    index: Int,
    count: Int,
    onToggleExpand: () -> Unit,
    onParamClick: (InspectedTemplateParam) -> Unit
) {
    val representative = members.firstOrNull()
    val (allDeprecated, partialDeprecated) = remember(members) { groupDeprecationState(members) }
    val metaSummary = remember(representative, group) {
        val parts = mutableListOf<String>()
        if (!group.dynamicPattern.isNullOrBlank()) {
            parts += "模式: ${group.dynamicPattern}"
        }
        representative?.let { rep ->
            val sub = buildTemplateParamMetaLine(rep)
            if (sub.isNotBlank()) parts += sub
        }
        parts.joinToString(" · ")
    }

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = if (allDeprecated) {
            MaterialTheme.colorScheme.surfaceContainerLowest
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 15.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = group.groupKey,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontFamily = ThbCodeFontFamily,
                                textDecoration = if (allDeprecated) TextDecoration.LineThrough else TextDecoration.None
                            ),
                            color = if (allDeprecated) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (allDeprecated) {
                            SpecialTonalBadge(
                                text = "废弃",
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        } else if (partialDeprecated) {
                            SpecialTonalBadge(
                                text = "含废弃",
                                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        SpecialTonalBadge(
                            text = "${members.size} 项",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f),
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        if (group.isDynamicExpanded) {
                            SpecialTonalBadge(
                                text = "动态展开",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.88f),
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        if (representative?.hasSmw == true) {
                            SpecialTonalBadge(
                                text = "SMW",
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                    if (metaSummary.isNotBlank()) {
                        Text(
                            text = metaSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "收起序号组" else "展开序号组",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = wikiExpandTransition(),
                exit = wikiCollapseTransition()
            ) {
                IndexedGroupMemberChipList(
                    members = members,
                    onParamClick = onParamClick
                )
            }
        }
    }
}

@Composable
private fun InspectorDocTab(
    bundle: InspectedTemplateBundle,
    fontScale: Float,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    hasInsertCallback: Boolean,
    onCopySkeleton: () -> Unit,
    onInsertSkeleton: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenExternalLink: (String) -> Unit,
    onFootnoteNotice: (String) -> Unit,
    onSwitchToParams: () -> Unit
) {
    var revealedHeimuIds by remember(bundle.report.fullTitle) { mutableStateOf<Set<String>>(emptySet()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = horizontalPadding,
            end = horizontalPadding,
            top = 10.dp,
            bottom = 32.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (bundle.report.callSkeleton.isNotBlank()) {
            item(key = "doc_skeleton_card") {
                CallSkeletonCard(
                    skeleton = bundle.report.callSkeleton,
                    hasInsertCallback = hasInsertCallback,
                    onCopy = onCopySkeleton,
                    onInsert = onInsertSkeleton
                )
            }
        }

        if (bundle.docBlocks.isNotEmpty()) {
            itemsIndexed(
                items = bundle.docBlocks,
                key = { idx, _ -> "doc_blk_$idx" },
                contentType = { _, blk -> blk::class }
            ) { _, block: WikiBlock ->
                WikiBlockView(
                    block = block,
                    fontScale = fontScale,
                    revealedHeimuIds = revealedHeimuIds,
                    onToggleHeimu = { id ->
                        revealedHeimuIds = if (id in revealedHeimuIds) {
                            revealedHeimuIds - id
                        } else {
                            revealedHeimuIds + id
                        }
                    },
                    onWikiLinkClick = onOpenArticle,
                    onRedLinkClick = onOpenArticle,
                    onExternalLinkClick = onOpenExternalLink,
                    onFootnoteClick = { fnId ->
                        val fn = bundle.docFootnotes[fnId]
                        if (fn != null) {
                            onFootnoteNotice(fn.text.trim().ifBlank { "注释 ${fn.label.ifBlank { fnId }}" })
                        }
                    },
                    onImageClick = { img ->
                        onFootnoteNotice(img.caption.ifBlank { img.fullUrl })
                    }
                )
            }
        } else {
            item(key = "doc_empty_state") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "暂无文档",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilledTonalButton(
                                onClick = onSwitchToParams,
                                shape = CircleShape
                            ) {
                                Text("查看参数")
                            }
                            OutlinedButton(
                                onClick = { onOpenArticle(bundle.report.fullTitle) },
                                shape = CircleShape
                            ) {
                                Text("查看词条")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CallSkeletonCard(
    skeleton: String,
    hasInsertCallback: Boolean,
    onCopy: () -> Unit,
    onInsert: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Code,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = "调用骨架",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (hasInsertCallback) {
                    Surface(
                        onClick = onInsert,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "插入",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
                Surface(
                    onClick = onCopy,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "复制",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = skeleton,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = ThbCodeFontFamily,
                        lineHeight = 18.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InspectorStructureTab(
    report: TemplateInspectionReport,
    fontScale: Float,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    onOpenTemplateInspector: (String) -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenParserFunctionHelp: (functionName: String, hasHash: Boolean, argIndex: Int) -> Unit,
    onInspectLuaModule: (moduleName: String, functionName: String?, passedParams: List<String>, initialTab: Int) -> Unit,
    onCopySource: (label: String, code: String) -> Unit
) {
    var showRawWikitext by remember(report.fullTitle) { mutableStateOf(false) }
    val expandedLuaModules = remember(report.fullTitle) { mutableStateMapOf<String, Boolean>() }

    val dag = remember(report.fullTitle, report.dependencies, report.dataFlowLinks, report.smwProperties) {
        TemplateDependencyGraphBuilder.buildLayeredDag(report)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = horizontalPadding,
            end = horizontalPadding,
            top = 10.dp,
            bottom = 32.dp
        ),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        // 0. Layered Dependency Topology DAG
        if (!dag.isEmpty) {
            item(key = "dag_topology_card") {
                TemplateLayeredDagCard(
                    report = report,
                    onOpenTemplateInspector = onOpenTemplateInspector,
                    onInspectLuaModule = { modName, fnName ->
                        val inv = report.luaInvocations.firstOrNull {
                            it.moduleName == modName && (fnName == null || it.functionName == fnName)
                        }
                        onInspectLuaModule(modName, fnName ?: inv?.functionName, inv?.passedParams.orEmpty(), 0)
                    },
                    onOpenArticle = onOpenArticle,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
        }

        // 1. Subtemplates (click to drill down)
        if (report.subtemplates.isNotEmpty()) {
            item(key = "hdr_subtemplates") {
                StructureSectionHeader(
                    icon = Icons.Rounded.Extension,
                    title = "子模板调用",
                    count = report.subtemplates.size
                )
            }
            itemsIndexed(
                items = report.subtemplates,
                key = { _, sub -> "sub_${sub.name}" }
            ) { idx, sub ->
                WikiSegmentedItemContainer(
                    index = idx,
                    count = report.subtemplates.size,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onOpenTemplateInspector(sub.name) }
                            .padding(horizontal = 15.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = sub.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (sub.callCount > 1) {
                            SpecialTonalBadge(
                                text = "×${sub.callCount}",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "下钻查看",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            item(key = "sp_sub") { Spacer(Modifier.height(8.dp)) }
        }

        // 2. Lua #invoke modules (AST analysis + interactive debug)
        if (report.luaInvocations.isNotEmpty()) {
            item(key = "hdr_lua") {
                StructureSectionHeader(
                    icon = Icons.Rounded.Terminal,
                    title = "Lua 模块",
                    count = report.luaInvocations.size
                )
            }
            itemsIndexed(
                items = report.luaInvocations,
                key = { idx, inv -> "lua_${inv.moduleName}_${inv.functionName}_$idx" }
            ) { idx, inv ->
                val luaReport = report.luaModuleReports[inv.moduleName]
                val hasLuaSource = report.luaSources.containsKey(inv.fullModuleTitle) ||
                    report.luaSources.containsKey("模块:${inv.moduleName}") ||
                    report.luaSources.containsKey("Module:${inv.moduleName}") ||
                    report.luaSources.containsKey(inv.moduleName)
                val colorScheme = MaterialTheme.colorScheme
                val acgAccentBg = lerp(colorScheme.primaryContainer, colorScheme.tertiaryContainer, 0.52f)
                val acgAccentFg = colorScheme.onTertiaryContainer

                WikiSegmentedItemContainer(
                    index = idx,
                    count = report.luaInvocations.size,
                    containerColor = colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (hasLuaSource || luaReport != null) {
                                    onInspectLuaModule(inv.moduleName, inv.functionName.ifBlank { null }, inv.passedParams, 0)
                                } else {
                                    onOpenArticle(inv.fullModuleTitle)
                                }
                            }
                            .padding(horizontal = 15.dp, vertical = 11.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = inv.moduleName,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = ThbCodeFontFamily
                                ),
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (inv.functionName.isNotBlank()) {
                                SpecialTonalBadge(
                                    text = inv.functionName,
                                    containerColor = acgAccentBg,
                                    contentColor = acgAccentFg
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            if (hasLuaSource || luaReport != null) {
                                Surface(
                                    onClick = {
                                        onInspectLuaModule(inv.moduleName, inv.functionName.ifBlank { null }, inv.passedParams, 1)
                                    },
                                    shape = CircleShape,
                                    color = acgAccentBg
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = acgAccentFg,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "调试",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = acgAccentFg
                                        )
                                    }
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "查看模块源码页",
                                    tint = colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (luaReport != null) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                SpecialTonalBadge(
                                    text = "导出 ${luaReport.exportedFunctions.size}",
                                    containerColor = colorScheme.surfaceContainerHigh,
                                    contentColor = colorScheme.onSurfaceVariant
                                )
                                if (luaReport.deterministicParams.isNotEmpty()) {
                                    SpecialTonalBadge(
                                        text = "参数 ${luaReport.deterministicParams.size}",
                                        containerColor = colorScheme.primaryContainer.copy(alpha = 0.75f),
                                        contentColor = colorScheme.onPrimaryContainer
                                    )
                                }
                                if (luaReport.dependencies.isNotEmpty()) {
                                    SpecialTonalBadge(
                                        text = "依赖 ${luaReport.dependencies.size}",
                                        containerColor = colorScheme.secondaryContainer.copy(alpha = 0.75f),
                                        contentColor = colorScheme.onSecondaryContainer
                                    )
                                }
                                if (luaReport.errorCount > 0 || luaReport.warningCount > 0) {
                                    SpecialTonalBadge(
                                        text = "${luaReport.errorCount}错/${luaReport.warningCount}警",
                                        containerColor = if (luaReport.errorCount > 0) colorScheme.errorContainer else colorScheme.tertiaryContainer,
                                        contentColor = if (luaReport.errorCount > 0) colorScheme.onErrorContainer else colorScheme.onTertiaryContainer
                                    )
                                }
                                if (luaReport.hasDynamicLogic) {
                                    SpecialTonalBadge(
                                        text = "动态",
                                        containerColor = colorScheme.tertiaryContainer.copy(alpha = 0.78f),
                                        contentColor = colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }

                        if (inv.explicitArgs.isNotEmpty()) {
                            Text(
                                text = "透传: ${inv.explicitArgs.take(4).joinToString(" | ")}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            item(key = "sp_lua") { Spacer(Modifier.height(8.dp)) }
        }

        // 2.5 Parser Functions (classified, color swatch for color:, tap for doc sheet)
        if (report.parserFunctions.isNotEmpty()) {
            item(key = "hdr_parser_fns") {
                StructureSectionHeader(
                    icon = Icons.Rounded.Functions,
                    title = "解析器函式",
                    count = report.parserFunctions.size
                )
            }
            itemsIndexed(
                items = report.parserFunctions,
                key = { _, fn -> "pfn_${fn.hasHash}_${fn.name}" }
            ) { idx, fn ->
                val colorScheme = MaterialTheme.colorScheme
                val parsedHexColor = remember(fn.category, fn.sampleFirstArg) {
                    if (fn.category == TemplateParserFunctionCategory.STYLE) {
                        parseOptionalHexColor(fn.sampleFirstArg)
                    } else null
                }
                WikiSegmentedItemContainer(
                    index = idx,
                    count = report.parserFunctions.size,
                    containerColor = colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp)
                            .clickable { onOpenParserFunctionHelp(fn.name, fn.hasHash, 0) }
                            .padding(horizontal = 15.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (fn.hasHash) "#${fn.name}" else fn.name,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = ThbCodeFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        SpecialTonalBadge(
                            text = fn.category.label,
                            containerColor = when (fn.category) {
                                TemplateParserFunctionCategory.STYLE -> lerp(colorScheme.primaryContainer, colorScheme.tertiaryContainer, 0.45f)
                                TemplateParserFunctionCategory.LUA -> colorScheme.tertiaryContainer.copy(alpha = 0.85f)
                                TemplateParserFunctionCategory.VARIABLE -> colorScheme.secondaryContainer.copy(alpha = 0.85f)
                                else -> colorScheme.surfaceContainerHigh
                            },
                            contentColor = when (fn.category) {
                                TemplateParserFunctionCategory.STYLE -> colorScheme.onTertiaryContainer
                                TemplateParserFunctionCategory.LUA -> colorScheme.onTertiaryContainer
                                TemplateParserFunctionCategory.VARIABLE -> colorScheme.onSecondaryContainer
                                else -> colorScheme.onSurfaceVariant
                            }
                        )
                        if (parsedHexColor != null) {
                            Box(
                                modifier = Modifier
                                    .size(13.dp)
                                    .background(parsedHexColor, CircleShape)
                            )
                        }
                        if (!fn.sampleFirstArg.isNullOrBlank()) {
                            Text(
                                text = fn.sampleFirstArg,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        if (fn.callCount > 1) {
                            SpecialTonalBadge(
                                text = "×${fn.callCount}",
                                containerColor = colorScheme.surfaceContainerHigh,
                                contentColor = colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "查看函式文档",
                            tint = colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
            item(key = "sp_parser_fns") { Spacer(Modifier.height(8.dp)) }
        }

        // 3. Page-level variables (#vardefine / #var / VariablesLua)
        if (report.variables.isNotEmpty()) {
            item(key = "hdr_vars") {
                StructureSectionHeader(
                    icon = Icons.Rounded.Memory,
                    title = "页面级变量",
                    count = report.variables.size
                )
            }
            itemsIndexed(
                items = report.variables,
                key = { _, v -> "var_${v.name}" }
            ) { idx, v ->
                WikiSegmentedItemContainer(
                    index = idx,
                    count = report.variables.size,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 15.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = v.name,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = ThbCodeFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (v.writeCount > 0) {
                            SpecialTonalBadge(
                                text = "写 ${v.writeCount}",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f),
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        if (v.readCount > 0) {
                            SpecialTonalBadge(
                                text = "读 ${v.readCount}",
                                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }
            item(key = "sp_vars") { Spacer(Modifier.height(8.dp)) }
        }

        // 4. Array loops (#arraymap / #multimap / #arraydefine / #arrayprint)
        if (report.arrayLoops.isNotEmpty()) {
            item(key = "hdr_loops") {
                StructureSectionHeader(
                    icon = Icons.Rounded.Loop,
                    title = "数组与循环",
                    count = report.arrayLoops.size
                )
            }
            itemsIndexed(
                items = report.arrayLoops,
                key = { idx, loop -> "loop_${loop.kind.name}_${loop.targetOrKey}_$idx" }
            ) { idx, loop ->
                WikiSegmentedItemContainer(
                    index = idx,
                    count = report.arrayLoops.size,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 15.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SpecialTonalBadge(
                                text = loop.kind.label,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = loop.targetOrKey.ifBlank { "匿名循环" },
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = ThbCodeFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        val detail = buildList {
                            if (loop.delimiter.isNotBlank()) add("分隔: ${loop.delimiter}")
                            if (loop.placeholder.isNotBlank()) add("占位: ${loop.placeholder}")
                            if (loop.staticItems.isNotEmpty()) {
                                val preview = loop.staticItems.take(6).joinToString(",")
                                add("展开: $preview${if (loop.staticItems.size > 6) "…" else ""}")
                            }
                        }.joinToString(" · ")
                        if (detail.isNotBlank()) {
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            item(key = "sp_loops") { Spacer(Modifier.height(8.dp)) }
        }

        // 5. SMW Properties
        if (report.smwProperties.isNotEmpty()) {
            item(key = "hdr_smw") {
                StructureSectionHeader(
                    icon = Icons.Rounded.DataObject,
                    title = "SMW 属性",
                    count = report.smwProperties.size
                )
            }
            itemsIndexed(
                items = report.smwProperties,
                key = { _, smw -> "smw_${smw.propertyName}" }
            ) { idx, smw ->
                WikiSegmentedItemContainer(
                    index = idx,
                    count = report.smwProperties.size,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 15.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = smw.propertyName,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (smw.sourceParams.isNotEmpty()) {
                                Text(
                                    text = "来源: ${smw.sourceParams.take(5).joinToString("、")}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (smw.viaSet) {
                            SpecialTonalBadge(
                                text = "#set",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            item(key = "sp_smw") { Spacer(Modifier.height(8.dp)) }
        }

        // 6. Lua static lookup tables (if any)
        if (report.luaStaticTables.isNotEmpty()) {
            item(key = "hdr_lua_tables") {
                StructureSectionHeader(
                    icon = Icons.Rounded.Tune,
                    title = "Lua 枚举映射表",
                    count = report.luaStaticTables.size
                )
            }
            itemsIndexed(
                items = report.luaStaticTables,
                key = { idx, t -> "ltbl_${t.moduleName}_${t.tableName}_$idx" }
            ) { idx, tbl ->
                WikiSegmentedItemContainer(
                    index = idx,
                    count = report.luaStaticTables.size,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 15.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = tbl.tableName,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = ThbCodeFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (!tbl.boundParam.isNullOrBlank()) {
                                SpecialTonalBadge(
                                    text = "→ ${tbl.boundParam}",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Text(
                            text = tbl.keys.take(10).joinToString(" / ") + if (tbl.keys.size > 10) "…" else "",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            item(key = "sp_ltbl") { Spacer(Modifier.height(8.dp)) }
        }

        // 7. Collapsible raw Wikitext & Lua source previews
        item(key = "hdr_sources") {
            StructureSectionHeader(
                icon = Icons.Rounded.Code,
                title = "源码预览",
                count = 1 + report.luaSources.size
            )
        }
        item(key = "src_wikitext") {
            CollapsibleSourceCard(
                title = report.fullTitle,
                badge = "Wikitext",
                code = report.rawWikitext,
                fontScale = fontScale,
                expanded = showRawWikitext,
                onToggle = { showRawWikitext = !showRawWikitext },
                onCopy = { onCopySource("模板源码", report.rawWikitext) },
                onOpenArticle = onOpenArticle,
                onOpenTemplateInspector = onOpenTemplateInspector,
                onOpenParserFunctionHelp = onOpenParserFunctionHelp
            )
        }
        report.luaSources.entries.forEach { (modTitle, luaCode) ->
            item(key = "src_lua_$modTitle") {
                val isExp = expandedLuaModules[modTitle] == true
                CollapsibleSourceCard(
                    title = modTitle,
                    badge = "Lua",
                    code = luaCode,
                    fontScale = fontScale,
                    expanded = isExp,
                    onToggle = { expandedLuaModules[modTitle] = !isExp },
                    onCopy = { onCopySource(modTitle, luaCode) },
                    onOpenArticle = onOpenArticle,
                    onOpenTemplateInspector = onOpenTemplateInspector,
                    onOpenParserFunctionHelp = onOpenParserFunctionHelp
                )
            }
        }
    }
}

@Composable
private fun StructureSectionHeader(
    icon: ImageVector,
    title: String,
    count: Int
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(17.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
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

@Composable
private fun CollapsibleSourceCard(
    title: String,
    badge: String,
    code: String,
    fontScale: Float,
    expanded: Boolean,
    onToggle: () -> Unit,
    onCopy: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenTemplateInspector: (String) -> Unit,
    onOpenParserFunctionHelp: (functionName: String, hasHash: Boolean, argIndex: Int) -> Unit
) {
    val lineCount = remember(code) { if (code.isEmpty()) 0 else code.count { it == '\n' } + 1 }
    val isLua = badge.equals("Lua", ignoreCase = true)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpecialTonalBadge(
                    text = badge,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = ThbCodeFontFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${lineCount}行",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "复制源码",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = wikiExpandTransition(),
                exit = wikiCollapseTransition()
            ) {
                Surface(
                    shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    WikitextReadOnlySoraView(
                        title = title,
                        code = code,
                        isLua = isLua,
                        fontScale = fontScale,
                        height = if (lineCount <= 12) 220.dp else 360.dp,
                        allowFullscreen = true,
                        onOpenArticle = onOpenArticle,
                        onOpenTemplateInspector = onOpenTemplateInspector,
                        onOpenParserFunctionHelp = onOpenParserFunctionHelp,
                        onCopy = onCopy
                    )
                }
            }
        }
    }
}

@Composable
private fun RedirectNoticeBanner(
    target: String,
    onOpenTarget: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onOpenTarget,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "重定向至 $target",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun copyTemplateInspectorText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun parseOptionalHexColor(raw: String?): Color? {
    val s = raw?.trim().orEmpty()
    if (!s.startsWith("#")) return null
    val hex = s.removePrefix("#")
    val argb = when (hex.length) {
        3 -> {
            val r = hex[0].digitToIntOrNull(16) ?: return null
            val g = hex[1].digitToIntOrNull(16) ?: return null
            val b = hex[2].digitToIntOrNull(16) ?: return null
            (0xFF shl 24) or ((r * 17) shl 16) or ((g * 17) shl 8) or (b * 17)
        }
        6 -> {
            val rgb = hex.toIntOrNull(16) ?: return null
            (0xFF shl 24) or rgb
        }
        8 -> hex.toLongOrNull(16)?.toInt() ?: return null
        else -> return null
    }
    return Color(argb)
}
