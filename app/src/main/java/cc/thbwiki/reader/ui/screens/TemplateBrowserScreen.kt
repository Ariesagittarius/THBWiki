package cc.thbwiki.reader.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.template.TemplateBrowserFilter
import cc.thbwiki.reader.data.template.TemplateBrowserItem
import cc.thbwiki.reader.data.template.WikitextTemplateAnalyzer
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.components.wikiCollapseTransition
import cc.thbwiki.reader.ui.components.wikiExpandTransition
import cc.thbwiki.reader.ui.screens.special.SpecialEmptyStateCard
import cc.thbwiki.reader.ui.screens.special.SpecialErrorStateCard
import cc.thbwiki.reader.ui.screens.special.SpecialPaginationFooter
import cc.thbwiki.reader.ui.screens.special.SpecialQuickBackToTopFab
import cc.thbwiki.reader.ui.screens.special.SpecialSearchInputBar
import cc.thbwiki.reader.ui.screens.special.SpecialTonalBadge
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Pure-native MD3E THBWiki Template Browser (NS=10).
 *
 * - Single tap opens [TemplateInspectorScreen] (parameter, doc & structure inspector).
 * - Long press (with haptic feedback) opens the template's Wiki article page `模板:XXX`.
 * - Supports paginated browsing, real-time keyword/prefix search, and filter views
 *   (`全部`, `Lua`, `信息框`, `TemplateData`).
 */
@Composable
fun TemplateBrowserScreen(
    repository: WikiRepository,
    onBack: () -> Unit,
    onOpenTemplateInspector: (String) -> Unit,
    onOpenArticle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val adaptive = rememberThbAdaptiveMetrics()
    val haptics = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val searchFocusRequester = remember { FocusRequester() }

    var filterName by rememberSaveable { mutableStateOf(TemplateBrowserFilter.ALL.name) }
    val activeFilter = remember(filterName) {
        TemplateBrowserFilter.entries.firstOrNull { it.name == filterName } ?: TemplateBrowserFilter.ALL
    }

    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var searchInput by rememberSaveable { mutableStateOf("") }
    var committedQuery by rememberSaveable { mutableStateOf("") }
    var filterMenuExpanded by remember { mutableStateOf(false) }

    var items by remember { mutableStateOf<List<TemplateBrowserItem>>(emptyList()) }
    var nextContinue by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(searchExpanded) {
        if (searchExpanded) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    // Debounce live search input
    LaunchedEffect(searchInput) {
        val clean = searchInput.trim()
        if (clean == committedQuery) return@LaunchedEffect
        if (clean.isEmpty()) {
            committedQuery = ""
        } else {
            delay(280L)
            committedQuery = clean
        }
    }

    LaunchedEffect(activeFilter, committedQuery, refreshNonce) {
        isLoading = true
        errorMsg = null
        loadMoreError = null
        runCatching {
            repository.templateBrowser.browseTemplates(
                filter = activeFilter,
                query = committedQuery,
                continueToken = null
            )
        }.onSuccess { page ->
            items = page.items
            nextContinue = page.nextContinue
            if (listState.firstVisibleItemIndex > 0) {
                listState.scrollToItem(0, 0)
            }
        }.onFailure { err ->
            errorMsg = NetworkErrorFormatter.format(err, "模板列表").toCompactMessage()
        }
        isLoading = false
    }

    fun loadMore() {
        val token = nextContinue ?: return
        if (isLoading || isLoadingMore) return
        val snapFilter = activeFilter
        val snapQuery = committedQuery
        scope.launch {
            isLoadingMore = true
            loadMoreError = null
            runCatching {
                repository.templateBrowser.browseTemplates(
                    filter = snapFilter,
                    query = snapQuery,
                    continueToken = token
                )
            }.onSuccess { page ->
                if (snapFilter == activeFilter && snapQuery == committedQuery) {
                    val seen = items.mapTo(HashSet()) { it.name }
                    val fresh = page.items.filter { it.name !in seen }
                    items = items + fresh
                    nextContinue = if (page.nextContinue == token || fresh.isEmpty()) null else page.nextContinue
                }
            }.onFailure { err ->
                loadMoreError = NetworkErrorFormatter.format(err, "更多模板").toCompactMessage()
            }
            isLoadingMore = false
        }
    }

    val shouldAutoLoad by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && last >= total - 6
        }
    }
    LaunchedEffect(shouldAutoLoad, nextContinue, loadMoreError) {
        if (shouldAutoLoad && nextContinue != null && loadMoreError == null && !isLoading && !isLoadingMore) {
            loadMore()
        }
    }

    val showBackToTop by remember {
        computedStateOf { listState.firstVisibleItemIndex >= 8 }
    }

    val subtitleText = when {
        isLoading && items.isEmpty() -> "${activeFilter.shortLabel} · 加载中…"
        committedQuery.isNotBlank() -> "${activeFilter.shortLabel} · 匹配 ${items.size}${if (nextContinue != null) "+" else ""}"
        else -> "${activeFilter.shortLabel} · ${items.size}${if (nextContinue != null) "+" else ""}"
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
        floatingActionButton = {
            SpecialQuickBackToTopFab(
                visible = showBackToTop,
                onClick = { scope.launch { listState.animateScrollToItem(0) } }
            )
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "模板浏览器",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                subtitle = {
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.labelMedium,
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
                                searchInput = ""
                                committedQuery = ""
                            } else {
                                searchExpanded = true
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = if (searchExpanded) "关闭搜索" else "搜索模板"
                        )
                    }
                    Box {
                        IconButton(onClick = { filterMenuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Rounded.FilterList,
                                contentDescription = "筛选视图",
                                tint = if (activeFilter != TemplateBrowserFilter.ALL) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                        DropdownMenu(
                            expanded = filterMenuExpanded,
                            onDismissRequest = { filterMenuExpanded = false }
                        ) {
                            TemplateBrowserFilter.entries.forEach { option ->
                                val selected = option == activeFilter
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = option.label,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    trailingIcon = if (selected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    } else null,
                                    onClick = {
                                        filterMenuExpanded = false
                                        filterName = option.name
                                    }
                                )
                            }
                        }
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
                        value = searchInput,
                        onValueChange = { searchInput = it },
                        placeholder = "搜索模板，或输入「用户:…」「:页面名」作为模板分析",
                        leadingIcon = Icons.Rounded.Code,
                        onSubmit = { committedQuery = searchInput.trim() },
                        modifier = Modifier
                            .padding(horizontal = hPad, vertical = 6.dp)
                            .focusRequester(searchFocusRequester)
                    )
                    val directQuery = searchInput.trim()
                    val directTarget = remember(directQuery) {
                        if (directQuery.isNotEmpty()) {
                            cc.thbwiki.reader.data.template.WikitextTemplateAnalyzer.resolveInspectionTarget(directQuery)
                        } else {
                            null
                        }
                    }
                    if (directTarget != null && directTarget.isNonTemplatePage && directTarget.fetchTitle.isNotEmpty()) {
                        Surface(
                            onClick = { onOpenTemplateInspector(directQuery) },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = hPad, vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Code,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "作为模板静态分析",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = directTarget.fetchTitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = hPad, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TemplateBrowserFilter.entries.forEach { option ->
                        val selected = option == activeFilter
                        FilterChip(
                            selected = selected,
                            onClick = { filterName = option.name },
                            shape = CircleShape,
                            label = { Text(option.shortLabel) },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                                    )
                                }
                            } else null
                        )
                    }
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )

                val uiPhase = when {
                    isLoading && items.isEmpty() -> 0
                    errorMsg != null && items.isEmpty() -> 1
                    items.isEmpty() -> 2
                    else -> 3
                }

                AnimatedContent(
                    targetState = uiPhase,
                    transitionSpec = {
                        if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                        else fadeIn() togetherWith fadeOut()
                    },
                    label = "templateBrowserPhase",
                    modifier = Modifier.weight(1f)
                ) { phase ->
                    when (phase) {
                        0 -> {
                            ExpressiveLoadingView(
                                message = "加载模板目录…",
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        1 -> {
                            SpecialErrorStateCard(
                                message = errorMsg ?: "加载失败",
                                onRetry = { refreshNonce++ },
                                modifier = Modifier.padding(horizontal = hPad)
                            )
                        }

                        2 -> {
                            SpecialEmptyStateCard(
                                icon = Icons.Rounded.SearchOff,
                                title = "暂无匹配模板",
                                description = if (committedQuery.isNotBlank()) {
                                    "调整关键词或切换至「全部」。"
                                } else {
                                    "当前筛选下暂无条目。"
                                },
                                actionLabel = if (committedQuery.isNotBlank() || activeFilter != TemplateBrowserFilter.ALL) {
                                    "重置筛选"
                                } else {
                                    "刷新"
                                },
                                onAction = {
                                    if (committedQuery.isNotBlank() || activeFilter != TemplateBrowserFilter.ALL) {
                                        searchInput = ""
                                        committedQuery = ""
                                        filterName = TemplateBrowserFilter.ALL.name
                                    } else {
                                        refreshNonce++
                                    }
                                },
                                modifier = Modifier.padding(horizontal = hPad)
                            )
                        }

                        else -> {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = hPad,
                                    end = hPad,
                                    top = 8.dp,
                                    bottom = 28.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                            ) {
                                itemsIndexed(
                                    items = items,
                                    key = { _, item -> "tpl_${item.name}" }
                                ) { idx, item ->
                                    TemplateBrowserRow(
                                        item = item,
                                        index = idx,
                                        count = items.size,
                                        onClick = { onOpenTemplateInspector(item.name) },
                                        onLongClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onOpenArticle(item.fullTitle)
                                        }
                                    )
                                }

                                item(key = "tpl_browser_footer") {
                                    SpecialPaginationFooter(
                                        isLoadingMore = isLoadingMore,
                                        hasMore = nextContinue != null,
                                        loadMoreError = loadMoreError,
                                        loadedCount = items.size,
                                        unitLabel = "个模板",
                                        onLoadMore = ::loadMore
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

@Composable
private fun TemplateBrowserRow(
    item: TemplateBrowserItem,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .combinedClickable(
                    onClick = onClick,
                    onClickLabel = "查看模板参数详情",
                    onLongClick = onLongClick,
                    onLongClickLabel = "打开模板词条页"
                )
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.isLuaDriven) {
                        SpecialTonalBadge(
                            text = "Lua",
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f),
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    if (item.hasTemplateData) {
                        SpecialTonalBadge(
                            text = "TD",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.88f),
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                    if (item.isInfobox) {
                        SpecialTonalBadge(
                            text = "信息框",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    if (!item.isLuaDriven && !item.hasTemplateData && !item.isInfobox) {
                        SpecialTonalBadge(
                            text = "模板",
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = item.description.ifBlank { item.fullTitle },
                    style = if (item.description.isBlank()) {
                        MaterialTheme.typography.labelSmall.copy(
                            fontFamily = ThbCodeFontFamily,
                            fontSize = 11.sp
                        )
                    } else {
                        MaterialTheme.typography.bodySmall
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
