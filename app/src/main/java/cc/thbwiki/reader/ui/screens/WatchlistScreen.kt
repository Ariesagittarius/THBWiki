package cc.thbwiki.reader.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cc.thbwiki.reader.ui.viewmodel.WatchlistUiEffect
import cc.thbwiki.reader.ui.viewmodel.WatchlistViewModel
import cc.thbwiki.reader.ui.viewmodel.wikiViewModel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.RevisionDiffTarget
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.watchlist.WatchlistChangeItem
import cc.thbwiki.reader.data.watchlist.WatchlistChangesFilter
import cc.thbwiki.reader.data.watchlist.WatchlistRawItem
import cc.thbwiki.reader.ui.components.AuthLoginSheet
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.NamespacePill
import cc.thbwiki.reader.ui.components.RevisionDiffBottomSheet
import cc.thbwiki.reader.ui.components.WikiConnectedModeGroup
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
import kotlinx.coroutines.launch
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Pure-native Material 3 Expressive Watchlist management screen:
 * - Tab 0 ("最近变动"): `action=query&list=watchlist` driven by `UserSettingsCoordinator.feedDefaults`,
 *   aligned with `RecentChangesScreen` card density and `RevisionDiffBottomSheet` diff inspection.
 * - Tab 1 ("已监视词条"): `action=query&list=watchlistraw` (`wrcontinue` pagination), local keyword
 *   search, and single/batch unwatch via `action=watch` with confirmation dialog & Snackbar Undo.
 */
@Composable
fun WatchlistScreen(
    repository: WikiRepository,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onPreviewRevision: (ArticleRevisionSnapshot) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val adaptive = rememberThbAdaptiveMetrics()
    val reduceMotion = LocalThbReduceMotion.current
    val isDark = LocalThbDarkTheme.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val authState by repository.auth.sessionState.collectAsState()
    val feedDefaults by repository.userSettings.feedDefaults.collectAsState()
    val loggedInUser = (authState as? AuthSessionState.LoggedIn)?.user

    val viewModel: WatchlistViewModel = wikiViewModel { handle ->
        WatchlistViewModel(repository, handle)
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(loggedInUser?.userId, feedDefaults) {
        viewModel.syncAuthAndDefaults(loggedInUser?.userId, feedDefaults)
    }

    val activeTab = uiState.activeTab
    val changesFilter = uiState.changesFilter
    val changes = uiState.changes
    val changesContinue = uiState.changesContinue
    val isLoadingChanges = uiState.isLoadingChanges
    val isLoadingMoreChanges = uiState.isLoadingMoreChanges
    val changesError = uiState.changesError
    val rawItems = uiState.rawItems
    val rawContinue = uiState.rawContinue
    val isLoadingRaw = uiState.isLoadingRaw
    val isLoadingMoreRaw = uiState.isLoadingMoreRaw
    val rawError = uiState.rawError
    val searchKeyword = uiState.searchKeyword
    val batchSelectMode = uiState.batchSelectMode
    val selectedTitles = uiState.selectedTitles
    val isAddingWatch = uiState.isAddingWatch
    val isUnwatching = uiState.isUnwatching

    var showLoginSheet by remember { mutableStateOf(false) }
    var activeDiffTarget by remember { mutableStateOf<RevisionDiffTarget?>(null) }
    var pendingUnwatchTitles by remember { mutableStateOf<List<String>>(emptyList()) }
    var showAddWatchDialog by remember { mutableStateOf(false) }
    var addWatchInput by remember { mutableStateOf("") }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is WatchlistUiEffect.ShowSnackbar -> {
                    snackbarHostState.showSnackbar(effect.message)
                }
                is WatchlistUiEffect.ShowUndoUnwatchSnackbar -> {
                    val res = snackbarHostState.showSnackbar(
                        message = effect.message,
                        actionLabel = "撤销",
                        withDismissAction = true,
                        duration = SnackbarDuration.Short
                    )
                    if (res == SnackbarResult.ActionPerformed) {
                        viewModel.undoUnwatch(effect.targets, effect.removedSnapshot)
                    }
                }
                WatchlistUiEffect.CloseAddWatchDialog -> {
                    showAddWatchDialog = false
                    addWatchInput = ""
                }
            }
        }
    }

    val changesListState = rememberLazyListState()
    val rawListState = rememberLazyListState()

    val shouldLoadMoreChanges by remember {
        derivedStateOf {
            val info = changesListState.layoutInfo
            val total = info.totalItemsCount
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && last >= total - 5
        }
    }
    LaunchedEffect(shouldLoadMoreChanges, changesContinue) {
        if (activeTab == 0 && shouldLoadMoreChanges && changesContinue != null) {
            viewModel.loadMoreChanges()
        }
    }

    val shouldLoadMoreRaw by remember {
        derivedStateOf {
            val info = rawListState.layoutInfo
            val total = info.totalItemsCount
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && last >= total - 6
        }
    }
    LaunchedEffect(shouldLoadMoreRaw, rawContinue) {
        if (activeTab == 1 && shouldLoadMoreRaw && rawContinue != null) {
            viewModel.loadMoreRaw()
        }
    }

    val filteredRawItems = remember(rawItems, searchKeyword) {
        val kw = searchKeyword.trim()
        if (kw.isEmpty()) rawItems else rawItems.filter { it.title.contains(kw, ignoreCase = true) }
    }

    val subtitleText = when {
        loggedInUser == null -> "登录后查看监视动态与词条"
        activeTab == 0 -> buildList {
            add("近 ${changesFilter.effectiveDays} 天")
            if (changesFilter.hideMinor) add("已隐藏小编辑")
            if (changes.isNotEmpty()) add("${changes.size} 条记录")
        }.joinToString(" · ")
        else -> buildList {
            add("已载入 ${rawItems.size} 个词条")
            if (rawContinue != null) add("下拉可加载更多")
        }.joinToString(" · ")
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
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        text = "监视列表",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                subtitle = {
                    Text(
                        text = subtitleText,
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
                    if (loggedInUser != null) {
                        IconButton(
                            onClick = {
                                addWatchInput = ""
                                showAddWatchDialog = true
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "添加监视词条"
                            )
                        }
                        if (activeTab == 1 && rawItems.isNotEmpty()) {
                            IconButton(
                                onClick = { viewModel.toggleBatchSelectMode() }
                            ) {
                                Icon(
                                    imageVector = if (batchSelectMode) Icons.Rounded.Close else Icons.Rounded.Checklist,
                                    contentDescription = if (batchSelectMode) "退出批量管理" else "批量取消监视"
                                )
                            }
                        }
                        IconButton(
                            onClick = { viewModel.refreshActiveTab() },
                            enabled = !isLoadingChanges && !isLoadingRaw
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "刷新监视列表"
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            if (loggedInUser == null) {
                WatchlistLoggedOutCard(
                    onRequestLogin = { showLoginSheet = true },
                    modifier = Modifier
                        .widthIn(max = adaptive.browseMaxWidth)
                        .padding(horizontal = adaptive.browseHorizontalPadding, vertical = 24.dp)
                )
            } else {
                Column(
                    modifier = Modifier
                        .widthIn(max = adaptive.browseMaxWidth)
                        .fillMaxSize()
                ) {
                    // Connected ButtonGroup tab switcher: 最近变动 / 已监视词条
                    WikiConnectedModeGroup(
                        options = listOf("最近变动", "已监视词条"),
                        selectedIndex = activeTab,
                        onSelect = { idx -> viewModel.selectTab(idx) },
                        fillWidth = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = adaptive.browseHorizontalPadding,
                                vertical = 8.dp
                            )
                    )

                    val tabFadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = {
                            if (reduceMotion) {
                                fadeIn(snap()) togetherWith fadeOut(snap())
                            } else {
                                fadeIn(tabFadeSpec) togetherWith fadeOut(tabFadeSpec)
                            }
                        },
                        label = "watchlistTabContent",
                        modifier = Modifier.weight(1f)
                    ) { tab ->
                        if (tab == 0) {
                            WatchlistChangesTabContent(
                                filter = changesFilter,
                                onFilterChange = { viewModel.updateChangesFilter(it) },
                                items = changes,
                                hasMore = changesContinue != null,
                                isLoading = isLoadingChanges,
                                isLoadingMore = isLoadingMoreChanges,
                                errorMsg = changesError,
                                isDark = isDark,
                                listState = changesListState,
                                horizontalPadding = adaptive.browseHorizontalPadding,
                                onRetry = { viewModel.loadChangesInitial() },
                                onLoadMore = { viewModel.loadMoreChanges() },
                                onOpenArticle = onOpenArticle,
                                onOpenUserProfile = onOpenUserProfile,
                                onInspectDiff = { activeDiffTarget = it }
                            )
                        } else {
                            WatchlistRawTabContent(
                                items = filteredRawItems,
                                totalLoadedCount = rawItems.size,
                                searchKeyword = searchKeyword,
                                onSearchKeywordChange = { viewModel.updateSearchKeyword(it) },
                                batchSelectMode = batchSelectMode,
                                selectedTitles = selectedTitles,
                                onToggleSelectTitle = { title -> viewModel.toggleSelectTitle(title) },
                                onToggleSelectAll = {
                                    val visibleTitles = filteredRawItems.mapTo(LinkedHashSet()) { it.title }
                                    viewModel.toggleSelectAll(visibleTitles)
                                },
                                onRequestUnwatch = { targets ->
                                    pendingUnwatchTitles = targets
                                },
                                hasMore = rawContinue != null,
                                isLoading = isLoadingRaw,
                                isLoadingMore = isLoadingMoreRaw,
                                isUnwatching = isUnwatching,
                                errorMsg = rawError,
                                listState = rawListState,
                                horizontalPadding = adaptive.browseHorizontalPadding,
                                onRetry = { viewModel.loadRawInitial() },
                                onLoadMore = { viewModel.loadMoreRaw() },
                                onOpenArticle = onOpenArticle
                            )
                        }
                    }
                }
            }
        }
    }

    // In-place native revision diff inspection sheet (aligned with RecentChangesScreen)
    activeDiffTarget?.let { target ->
        RevisionDiffBottomSheet(
            target = target,
            extraApi = repository.extraApi,
            onDismiss = { activeDiffTarget = null },
            onOpenArticle = { pageTitle ->
                activeDiffTarget = null
                onOpenArticle(pageTitle)
            },
            onPreviewRevision = { snapshot ->
                activeDiffTarget = null
                onPreviewRevision(snapshot)
            },
            onOpenUserProfile = { username, uid ->
                activeDiffTarget = null
                onOpenUserProfile(username, uid)
            }
        )
    }

    // Add title(s) to watchlist dialog
    if (showAddWatchDialog) {
        AlertDialog(
            onDismissRequest = { if (!isAddingWatch) showAddWatchDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    text = "添加监视词条",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "输入要监视的词条名称，支持换行或中文/英文逗号分隔多个词条。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = addWatchInput,
                        onValueChange = { addWatchInput = it },
                        placeholder = { Text("例如：博丽灵梦、Punishment And Girls") },
                        minLines = 2,
                        maxLines = 4,
                        enabled = !isAddingWatch,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                FilledTonalButton(
                    enabled = !isAddingWatch && addWatchInput.isNotBlank(),
                    onClick = {
                        viewModel.addWatchTargets(addWatchInput)
                    }
                ) {
                    Text(if (isAddingWatch) "添加中…" else "加入监视")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isAddingWatch,
                    onClick = { showAddWatchDialog = false }
                ) {
                    Text("取消")
                }
            }
        )
    }

    // Explicit unwatch confirmation dialog (single or batch)
    if (pendingUnwatchTitles.isNotEmpty()) {
        val count = pendingUnwatchTitles.size
        val previewNames = pendingUnwatchTitles.take(3).joinToString("、")
        val bodyText = if (count == 1) {
            "确定要将「${pendingUnwatchTitles.first()}」从监视列表中移除吗？"
        } else {
            val suffix = if (count > 3) " 等 $count 个词条" else ""
            "确定要取消监视「$previewNames」$suffix 吗？"
        }
        AlertDialog(
            onDismissRequest = { if (!isUnwatching) pendingUnwatchTitles = emptyList() },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.BookmarkRemove,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(
                    text = if (count == 1) "取消监视词条" else "批量取消监视（$count）",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = bodyText,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        val targets = pendingUnwatchTitles
                        pendingUnwatchTitles = emptyList()
                        viewModel.executeUnwatch(targets)
                    },
                    enabled = !isUnwatching,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Text("确认移除", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingUnwatchTitles = emptyList() },
                    enabled = !isUnwatching
                ) {
                    Text("取消")
                }
            }
        )
    }

    if (showLoginSheet) {
        AuthLoginSheet(
            authRepository = repository.auth,
            contextHint = "登录后查看账号监视列表变动并管理已监视词条",
            onDismiss = { showLoginSheet = false },
            onLoginSuccess = { user ->
                Toast.makeText(context, "已登录为 ${user.username}", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun WatchlistLoggedOutCard(
    onRequestLogin: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(MaterialShapes.Cookie9Sided.toShape())
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Visibility,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = "登录后查看监视列表",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "查看已监视词条的近期修订差异，并支持批量管理监视项。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            FilledTonalButton(
                onClick = onRequestLogin,
                shape = CircleShape,
                modifier = Modifier.heightIn(min = 44.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("登录账号", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun WatchlistChangesTabContent(
    filter: WatchlistChangesFilter,
    onFilterChange: (WatchlistChangesFilter) -> Unit,
    items: List<WatchlistChangeItem>,
    hasMore: Boolean,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    errorMsg: String?,
    isDark: Boolean,
    listState: androidx.compose.foundation.lazy.LazyListState,
    horizontalPadding: Dp,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onInspectDiff: (RevisionDiffTarget) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Lightweight single-row filter chip bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = horizontalPadding, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = filter.hideMinor,
                onClick = { onFilterChange(filter.copy(hideMinor = !filter.hideMinor)) },
                shape = CircleShape,
                leadingIcon = {
                    Icon(
                        imageVector = if (filter.hideMinor) Icons.Rounded.Check else Icons.Rounded.FilterList,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("隐藏小编辑") },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
            FilterChip(
                selected = filter.hideBots,
                onClick = { onFilterChange(filter.copy(hideBots = !filter.hideBots)) },
                shape = CircleShape,
                leadingIcon = {
                    Icon(
                        imageVector = if (filter.hideBots) Icons.Rounded.Check else Icons.Rounded.SmartToy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("过滤机器人") },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
            FilterChip(
                selected = filter.mainNamespaceOnly,
                onClick = { onFilterChange(filter.copy(mainNamespaceOnly = !filter.mainNamespaceOnly)) },
                shape = CircleShape,
                leadingIcon = if (filter.mainNamespaceOnly) {
                    {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else null,
                label = { Text("仅主空间") },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }

        when {
            isLoading && items.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ExpressiveLoadingView(message = "正在拉取监视列表动态…")
                }
            }
            errorMsg != null && items.isEmpty() -> {
                WatchlistErrorState(
                    message = errorMsg,
                    onRetry = onRetry,
                    modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 32.dp)
                )
            }
            items.isEmpty() -> {
                WatchlistEmptyState(
                    title = "近 ${filter.effectiveDays} 天内暂无监视变动",
                    subtitle = "你可以在「设置 → 最近更改与监视列表」中调大默认查询天数。",
                    modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 48.dp)
                )
            }
            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        end = horizontalPadding,
                        top = 8.dp,
                        bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                ) {
                    itemsIndexed(
                        items = items,
                        key = { idx, item -> "${item.stableKey}_$idx" }
                    ) { index, item ->
                        WatchlistChangeSegmentedRow(
                            item = item,
                            index = index,
                            count = items.size,
                            isDark = isDark,
                            onRowClick = {
                                val diffTarget = item.toDiffTarget()
                                if (diffTarget != null) {
                                    onInspectDiff(diffTarget)
                                } else {
                                    onOpenArticle(item.title)
                                }
                            },
                            onOpenUserProfile = onOpenUserProfile
                        )
                    }

                    if (hasMore || isLoadingMore) {
                        item(key = "wl_changes_footer") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isLoadingMore) {
                                    LoadingIndicator(
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                } else {
                                    TextButton(onClick = onLoadMore) {
                                        Text("加载更多变动")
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WatchlistChangeSegmentedRow(
    item: WatchlistChangeItem,
    index: Int,
    count: Int,
    isDark: Boolean,
    onRowClick: () -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember(item.stableKey) { MutableInteractionSource() }
    val delta = item.sizeDiff
    val deltaText = remember(delta, item.isLogEntry) {
        when {
            item.isLogEntry -> "日志"
            delta > 0 -> "+$delta"
            else -> "$delta"
        }
    }
    val (deltaBg, deltaFg) = when {
        item.isLogEntry -> cs.surfaceContainerHighest to cs.onSurfaceVariant
        delta > 0 -> if (isDark) {
            Color(0xFF193C2B) to Color(0xFF9BE7B8)
        } else {
            Color(0xFFDCF6E6) to Color(0xFF125A34)
        }
        delta < 0 -> cs.errorContainer to cs.onErrorContainer
        else -> cs.surfaceContainerHighest to cs.onSurfaceVariant
    }
    val timeLabel = remember(item.timestampIso) {
        WikiRevisionFormatters.formatCstTime(item.timestampIso)
    }
    val editorName = remember(item.user) {
        WikiUserIdentity.normalizeUsername(item.user).ifBlank { "未知用户" }
    }

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = cs.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .expressivePressMotion(interaction, pressedScale = 0.99f)
                .clickable(
                    interactionSource = interaction,
                    indication = ripple(bounded = true),
                    role = Role.Button,
                    onClickLabel = if (item.canInspectDiff) "查看 ${item.title} 修订差异" else "打开 ${item.title}",
                    onClick = onRowClick
                )
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NamespacePill(namespaceId = item.namespace)
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = cs.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = CircleShape,
                    color = deltaBg
                ) {
                    Text(
                        text = deltaText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = ThbCodeFontFamily
                        ),
                        color = deltaFg,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (item.comment.isNotBlank()) {
                Text(
                    text = item.comment,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                    Surface(
                        shape = CircleShape,
                        color = cs.secondaryContainer.copy(alpha = 0.6f),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = "查看编辑者 $editorName 的主页"
                            ) {
                                onOpenUserProfile(editorName, item.userId)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = cs.onSecondaryContainer,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = editorName,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = cs.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (timeLabel.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = timeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }

                if (item.isNew) {
                    WatchlistTinyFlagPill(
                        label = "新建",
                        containerColor = cs.primaryContainer,
                        contentColor = cs.onPrimaryContainer
                    )
                }
                if (item.isMinor) {
                    WatchlistTinyFlagPill(
                        label = "小",
                        containerColor = cs.surfaceContainerHighest,
                        contentColor = cs.onSurfaceVariant
                    )
                }
                if (item.isBot) {
                    WatchlistTinyFlagPill(
                        label = "机器人",
                        containerColor = cs.tertiaryContainer,
                        contentColor = cs.onTertiaryContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun WatchlistTinyFlagPill(
    label: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = CircleShape,
        color = containerColor
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp
            ),
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun WatchlistRawTabContent(
    items: List<WatchlistRawItem>,
    totalLoadedCount: Int,
    searchKeyword: String,
    onSearchKeywordChange: (String) -> Unit,
    batchSelectMode: Boolean,
    selectedTitles: Set<String>,
    onToggleSelectTitle: (String) -> Unit,
    onToggleSelectAll: () -> Unit,
    onRequestUnwatch: (List<String>) -> Unit,
    hasMore: Boolean,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    isUnwatching: Boolean,
    errorMsg: String?,
    listState: androidx.compose.foundation.lazy.LazyListState,
    horizontalPadding: Dp,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenArticle: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Local keyword filter search bar
        OutlinedTextField(
            value = searchKeyword,
            onValueChange = onSearchKeywordChange,
            singleLine = true,
            placeholder = { Text("搜索已监视词条名称…") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailingIcon = if (searchKeyword.isNotEmpty()) {
                {
                    IconButton(onClick = { onSearchKeywordChange("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "清除搜索词",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else null,
            shape = CircleShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = 6.dp)
        )

        // Batch selection action bar
        if (batchSelectMode) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(onClick = onToggleSelectAll) {
                            val allVisibleSelected = items.isNotEmpty() && items.all { it.title in selectedTitles }
                            Text(if (allVisibleSelected) "取消全选" else "全选当前")
                        }
                        Text(
                            text = "已选 ${selectedTitles.size} 项",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    FilledTonalButton(
                        onClick = { onRequestUnwatch(selectedTitles.toList()) },
                        enabled = selectedTitles.isNotEmpty() && !isUnwatching,
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("取消监视", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        when {
            isLoading && totalLoadedCount == 0 -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ExpressiveLoadingView(message = "正在加载已监视词条…")
                }
            }
            errorMsg != null && totalLoadedCount == 0 -> {
                WatchlistErrorState(
                    message = errorMsg,
                    onRetry = onRetry,
                    modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 32.dp)
                )
            }
            items.isEmpty() -> {
                WatchlistEmptyState(
                    title = if (searchKeyword.isNotBlank()) "未找到匹配的监视词条" else "监视列表为空",
                    subtitle = if (searchKeyword.isNotBlank()) {
                        "尝试缩短关键词，或下拉加载更多词条。"
                    } else {
                        "在站点编辑或监视词条后，将会同步显示在此处。"
                    },
                    modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 48.dp)
                )
            }
            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        end = horizontalPadding,
                        top = 6.dp,
                        bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                ) {
                    itemsIndexed(
                        items = items,
                        key = { _, item -> item.title }
                    ) { index, item ->
                        val isSelected = item.title in selectedTitles
                        val changedLabel = remember(item.changedIso) {
                            item.changedIso?.let { iso -> WikiRevisionFormatters.formatCstTime(iso) }.orEmpty()
                        }
                        WikiSegmentedItemContainer(
                            index = index,
                            count = items.size,
                            containerColor = if (batchSelectMode && isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (batchSelectMode) {
                                            onToggleSelectTitle(item.title)
                                        } else {
                                            onOpenArticle(item.title)
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (batchSelectMode) {
                                    Checkbox(
                                        checked = isSelected,
                                        onCheckedChange = { onToggleSelectTitle(item.title) }
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        NamespacePill(namespaceId = item.namespace)
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (changedLabel.isNotBlank()) {
                                        Text(
                                            text = "最近更新：$changedLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (!batchSelectMode) {
                                    IconButton(
                                        onClick = { onRequestUnwatch(listOf(item.title)) },
                                        enabled = !isUnwatching
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.BookmarkRemove,
                                            contentDescription = "取消监视 ${item.title}",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (hasMore || isLoadingMore) {
                        item(key = "wl_raw_footer") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isLoadingMore) {
                                    LoadingIndicator(
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                } else {
                                    TextButton(onClick = onLoadMore) {
                                        Text("加载更多词条")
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
private fun WatchlistErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(28.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        FilledTonalButton(onClick = onRetry, shape = CircleShape) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("重试")
        }
    }
}

@Composable
private fun WatchlistEmptyState(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
