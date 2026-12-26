package cc.thbwiki.reader.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SmartToy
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.RecentChangeEntry
import cc.thbwiki.reader.data.model.RecentChangesFilter
import cc.thbwiki.reader.data.model.RevisionDiffTarget
import cc.thbwiki.reader.data.model.UserProfileFormatters
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.settings.FeedDefaultsSnapshot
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

private object RecentChangesSessionCache {
    var filter: RecentChangesFilter = RecentChangesFilter()
    var lastAppliedDefaults: FeedDefaultsSnapshot? = null
    var items: List<RecentChangeEntry> = emptyList()
    var nextContinue: String? = null
    var lastLoadedKey: String? = null
    var scrollIndex: Int = 0
    var scrollOffset: Int = 0
}

/**
 * Pure-native Material 3 Expressive (MD3E) THBWiki Recent Changes screen
 * (`action=query&list=recentchanges` with `rccontinue` streaming pagination).
 *
 * Visual & interaction highlights:
 * - Collapsing [LargeFlexibleTopAppBar] matching `MemberDirectoryScreen` & `UserProfileScreen`
 * - Lightweight 1-row filter bar separating scope (`全站` / `主空间` connected toggle) from
 *   flag filters (`过滤机器人` / `仅编辑或新建` / `仅新建`)
 * - Segmented MD3E feed rows with accessible byte-delta pills, clickable editor badges routing
 *   to `UserProfileScreen`, East-8 CST timestamps, flags, edit summaries, and localized tags
 * - Tapping any edit/new record opens the in-place [RevisionDiffBottomSheet], supporting direct
 *   native rendering of that exact revision (`oldid`) or jumping to the live article
 */
@Composable
fun RecentChangesScreen(
    repository: WikiRepository,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onPreviewRevision: (ArticleRevisionSnapshot) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val adaptive = rememberThbAdaptiveMetrics()
    val reduceMotion = LocalThbReduceMotion.current
    val isDark = LocalThbDarkTheme.current
    val snackbarHostState = remember { SnackbarHostState() }
    val feedDefaults by repository.userSettings.feedDefaults.collectAsState()

    var filter by remember {
        val initial = if (RecentChangesSessionCache.lastAppliedDefaults == null) {
            RecentChangesFilter(
                days = feedDefaults.recentChangesDays,
                limit = feedDefaults.recentChangesLimit,
                hideMinor = feedDefaults.recentChangesHideMinor
            ).also {
                RecentChangesSessionCache.filter = it
                RecentChangesSessionCache.lastAppliedDefaults = feedDefaults
            }
        } else {
            RecentChangesSessionCache.filter
        }
        mutableStateOf(initial)
    }
    LaunchedEffect(feedDefaults) {
        if (RecentChangesSessionCache.lastAppliedDefaults != feedDefaults) {
            val updated = filter.copy(
                days = feedDefaults.recentChangesDays,
                limit = feedDefaults.recentChangesLimit,
                hideMinor = feedDefaults.recentChangesHideMinor
            )
            filter = updated
            RecentChangesSessionCache.filter = updated
            RecentChangesSessionCache.lastAppliedDefaults = feedDefaults
        }
    }
    var items by remember { mutableStateOf(RecentChangesSessionCache.items) }
    var nextContinue by remember { mutableStateOf(RecentChangesSessionCache.nextContinue) }
    var isLoadingInitial by remember { mutableStateOf(RecentChangesSessionCache.items.isEmpty()) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    var activeDiffTarget by remember { mutableStateOf<RevisionDiffTarget?>(null) }

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = RecentChangesSessionCache.scrollIndex,
        initialFirstVisibleItemScrollOffset = RecentChangesSessionCache.scrollOffset
    )
    DisposableEffect(Unit) {
        onDispose {
            RecentChangesSessionCache.filter = filter
            RecentChangesSessionCache.items = items
            RecentChangesSessionCache.nextContinue = nextContinue
            RecentChangesSessionCache.scrollIndex = listState.firstVisibleItemIndex
            RecentChangesSessionCache.scrollOffset = listState.firstVisibleItemScrollOffset
        }
    }

    LaunchedEffect(filter, refreshNonce) {
        val reqKey = filter.cacheKey
        if (refreshNonce == 0 &&
            RecentChangesSessionCache.lastLoadedKey == reqKey &&
            items.isNotEmpty()
        ) {
            isLoadingInitial = false
            return@LaunchedEffect
        }
        isLoadingInitial = true
        errorMsg = null
        loadMoreError = null
        runCatching {
            repository.fetchRecentChangesPage(
                filter = filter,
                continueToken = null,
                limit = filter.effectiveLimit
            )
        }.onSuccess { page ->
            items = page.items
            nextContinue = page.nextContinue
            RecentChangesSessionCache.items = page.items
            RecentChangesSessionCache.nextContinue = page.nextContinue
            RecentChangesSessionCache.lastLoadedKey = reqKey
            if (listState.firstVisibleItemIndex > 0) {
                listState.scrollToItem(0, 0)
            }
        }.onFailure { e ->
            errorMsg = NetworkErrorFormatter.format(e, "全站近期更改").toCompactMessage()
        }
        isLoadingInitial = false
    }

    fun loadMore() {
        val token = nextContinue ?: return
        if (isLoadingMore || isLoadingInitial) return
        val activeFilter = filter
        scope.launch {
            isLoadingMore = true
            loadMoreError = null
            runCatching {
                repository.fetchRecentChangesPage(
                    filter = activeFilter,
                    continueToken = token,
                    limit = activeFilter.effectiveLimit
                )
            }.onSuccess { page ->
                if (activeFilter == filter) {
                    val seen = items.mapTo(HashSet()) { "${it.rcId}_${it.revId}_${it.timestampIso}" }
                    val fresh = page.items.filter { "${it.rcId}_${it.revId}_${it.timestampIso}" !in seen }
                    val merged = items + fresh
                    items = merged
                    nextContinue = if (page.nextContinue == token || fresh.isEmpty()) null else page.nextContinue
                    RecentChangesSessionCache.items = merged
                    RecentChangesSessionCache.nextContinue = nextContinue
                }
            }.onFailure { e ->
                loadMoreError = NetworkErrorFormatter.format(e, "更多近期更改").toCompactMessage()
            }
            isLoadingMore = false
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 5
        }
    }
    LaunchedEffect(shouldLoadMore, nextContinue) {
        if (shouldLoadMore && nextContinue != null && loadMoreError == null) {
            loadMore()
        }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val subtitleText = remember(filter, items.size) {
        buildList {
            add(if (filter.mainNamespaceOnly) "主空间词条" else "全站动态")
            add("近 ${filter.effectiveDays} 天")
            if (filter.hideBots) add("已过滤机器人")
            if (filter.hideMinor) add("已隐藏小编辑")
            when {
                filter.newPagesOnly -> add("仅新建")
                filter.editsAndNewOnly -> add("仅编辑/新建")
                else -> add("含日志")
            }
            if (items.isNotEmpty()) add("已载入 ${items.size} 条")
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
                        text = "最近更改",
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
                    IconButton(onClick = { refreshNonce += 1 }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "刷新最近更改"
                        )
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
            Column(
                modifier = Modifier
                    .widthIn(max = adaptive.browseMaxWidth)
                    .fillMaxSize()
            ) {
                // Lightweight 1-row filter bar: Connected Scope Switch + FilterChips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(
                            horizontal = adaptive.browseHorizontalPadding,
                            vertical = 6.dp
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                        WikiConnectedModeGroup(
                            options = listOf("全站", "主空间"),
                            selectedIndex = if (filter.mainNamespaceOnly) 1 else 0,
                            onSelect = { idx ->
                                val mainOnly = idx == 1
                                if (filter.mainNamespaceOnly != mainOnly) {
                                    filter = filter.copy(mainNamespaceOnly = mainOnly)
                                }
                            },
                            compact = true
                        )
                    }

                    FilterChip(
                        selected = filter.hideBots,
                        onClick = { filter = filter.copy(hideBots = !filter.hideBots) },
                        label = {
                            Text(
                                text = "过滤机器人",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (filter.hideBots) FontWeight.Bold else FontWeight.Medium
                                )
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (filter.hideBots) Icons.Rounded.Check else Icons.Rounded.SmartToy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.primary,
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = filter.hideBots,
                            borderColor = MaterialTheme.colorScheme.outlineVariant
                        )
                    )

                    FilterChip(
                        selected = filter.hideMinor,
                        onClick = { filter = filter.copy(hideMinor = !filter.hideMinor) },
                        label = {
                            Text(
                                text = "隐藏小编辑",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (filter.hideMinor) FontWeight.Bold else FontWeight.Medium
                                )
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (filter.hideMinor) Icons.Rounded.Check else Icons.Rounded.FilterList,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.primary,
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = filter.hideMinor,
                            borderColor = MaterialTheme.colorScheme.outlineVariant
                        )
                    )

                    val editsSelected = filter.editsAndNewOnly && !filter.newPagesOnly
                    FilterChip(
                        selected = editsSelected,
                        onClick = {
                            filter = if (editsSelected) {
                                filter.copy(editsAndNewOnly = false, newPagesOnly = false)
                            } else {
                                filter.copy(editsAndNewOnly = true, newPagesOnly = false)
                            }
                        },
                        label = {
                            Text(
                                text = "仅编辑/新建",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (editsSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (editsSelected) Icons.Rounded.Check else Icons.Rounded.EditNote,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.primary,
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = editsSelected,
                            borderColor = MaterialTheme.colorScheme.outlineVariant
                        )
                    )

                    FilterChip(
                        selected = filter.newPagesOnly,
                        onClick = {
                            val nextNew = !filter.newPagesOnly
                            filter = filter.copy(
                                newPagesOnly = nextNew,
                                editsAndNewOnly = if (nextNew) true else filter.editsAndNewOnly
                            )
                        },
                        label = {
                            Text(
                                text = "仅新建",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (filter.newPagesOnly) FontWeight.Bold else FontWeight.Medium
                                )
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (filter.newPagesOnly) Icons.Rounded.Check else Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.primary,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = filter.newPagesOnly,
                            borderColor = MaterialTheme.colorScheme.outlineVariant
                        )
                    )
                }

                // Content phase: Loading / Error / Empty / Feed
                val contentPhase = when {
                    isLoadingInitial && items.isEmpty() -> 0
                    errorMsg != null && items.isEmpty() -> 1
                    items.isEmpty() -> 2
                    else -> 3
                }
                val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
                AnimatedContent(
                    targetState = contentPhase,
                    transitionSpec = {
                        if (reduceMotion) {
                            fadeIn(snap()) togetherWith fadeOut(snap())
                        } else {
                            fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec)
                        }
                    },
                    label = "recentChangesBodyPhase",
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) { phase ->
                    when (phase) {
                        0 -> {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                ExpressiveLoadingView(message = "少女祈祷中…")
                            }
                        }

                        1 -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = adaptive.browseHorizontalPadding),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(28.dp),
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 28.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Surface(
                                            shape = MaterialShapes.SoftBurst.toShape(),
                                            color = MaterialTheme.colorScheme.errorContainer,
                                            modifier = Modifier.size(52.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ErrorOutline,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                                    modifier = Modifier.size(26.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = errorMsg ?: "加载失败",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            textAlign = TextAlign.Center
                                        )
                                        FilledTonalButton(onClick = { refreshNonce += 1 }) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("重新加载")
                                        }
                                    }
                                }
                            }
                        }

                        2 -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = adaptive.browseHorizontalPadding),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(28.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 32.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Surface(
                                            shape = MaterialShapes.Cookie6Sided.toShape(),
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            modifier = Modifier.size(56.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.History,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.size(26.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "当前筛选条件下暂无更改记录",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "可放宽命名空间或新建筛选条件，查看更完整的站内编辑动态。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                        TextButton(
                                            onClick = {
                                                filter = RecentChangesFilter(
                                                    days = feedDefaults.recentChangesDays,
                                                    limit = feedDefaults.recentChangesLimit,
                                                    hideMinor = feedDefaults.recentChangesHideMinor
                                                )
                                            }
                                        ) {
                                            Text("恢复默认筛选")
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = adaptive.browseHorizontalPadding,
                                    end = adaptive.browseHorizontalPadding,
                                    top = 6.dp,
                                    bottom = 32.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                            ) {
                                itemsIndexed(
                                    items = items,
                                    key = { idx, item -> "rc_${item.rcId}_${item.revId}_$idx" }
                                ) { index, entry ->
                                    RecentChangeSegmentedRow(
                                        entry = entry,
                                        index = index,
                                        count = items.size,
                                        isDark = isDark,
                                        onClick = {
                                            if (entry.hasRevisionDiff) {
                                                activeDiffTarget = entry.toDiffTarget()
                                            } else {
                                                val directUser = WikiUserIdentity.extractDirectUserPageName(entry.title)
                                                if (directUser != null) {
                                                    onOpenUserProfile(directUser, entry.userId)
                                                } else {
                                                    onOpenArticle(entry.title)
                                                }
                                            }
                                        },
                                        onUserClick = {
                                            if (entry.user.isNotBlank()) {
                                                onOpenUserProfile(entry.user, entry.userId)
                                            }
                                        }
                                    )
                                }

                                item(key = "recent_changes_footer") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .navigationBarsPadding()
                                            .padding(vertical = 16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        when {
                                            isLoadingMore -> {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    LoadingIndicator(
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(22.dp)
                                                    )
                                                    Text(
                                                        text = "少女祈祷中…",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            !loadMoreError.isNullOrBlank() -> {
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = loadMoreError!!,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.error
                                                    )
                                                    TextButton(onClick = { loadMore() }) {
                                                        Text("重试加载")
                                                    }
                                                }
                                            }
                                            nextContinue != null -> {
                                                TextButton(onClick = { loadMore() }) {
                                                    Text("加载更早更改")
                                                }
                                            }
                                            else -> {
                                                Text(
                                                    text = "已加载全部近期更改（共 ${items.size} 条）",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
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

    activeDiffTarget?.let { target ->
        RevisionDiffBottomSheet(
            target = target,
            extraApi = repository.extraApi,
            onDismiss = { activeDiffTarget = null },
            onOpenArticle = { articleTitle ->
                activeDiffTarget = null
                onOpenArticle(articleTitle)
            },
            onPreviewRevision = { snapshot ->
                activeDiffTarget = null
                onPreviewRevision(snapshot)
            },
            onOpenUserProfile = { username, userId ->
                activeDiffTarget = null
                onOpenUserProfile(username, userId)
            },
            onBrowserLaunchFailed = {
                scope.launch { snackbarHostState.showSnackbar("未找到可用的外部浏览器") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentChangeSegmentedRow(
    entry: RecentChangeEntry,
    index: Int,
    count: Int,
    isDark: Boolean,
    onClick: () -> Unit,
    onUserClick: () -> Unit
) {
    val rowInteraction = remember(entry.rcId, entry.revId, index) { MutableInteractionSource() }
    val effectiveComment = remember(entry.comment, entry.parsedCommentHtml) {
        entry.comment.ifBlank { WikiRevisionFormatters.extractPlainSummary(entry.parsedCommentHtml) }
    }
    val (sectionTag, summaryBody) = remember(effectiveComment) {
        UserProfileFormatters.parseEditComment(effectiveComment)
    }
    val summaryLine = remember(sectionTag, summaryBody) {
        buildString {
            if (!sectionTag.isNullOrBlank()) append("「$sectionTag」")
            if (summaryBody.isNotBlank()) {
                if (isNotEmpty()) append(" ")
                append(summaryBody)
            }
        }
    }
    val formattedTime = remember(entry.timestampIso) {
        WikiRevisionFormatters.formatCstTime(entry.timestampIso)
    }

    val diffText = remember(entry.diffBytes) {
        UserProfileFormatters.formatSizeDiff(entry.diffBytes)
    }
    val (diffBg, diffFg) = when {
        !entry.hasRevisionDiff ->
            MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
        entry.diffBytes == 0 ->
            MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
        entry.diffBytes > 0 ->
            if (isDark) Color(0xFF163D2B) to Color(0xFF90E6B6)
            else Color(0xFFDDF6E8) to Color(0xFF0C5633)
        else ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }
    val badgeLabel = when {
        entry.hasRevisionDiff -> diffText
        entry.type == "log" -> "日志"
        entry.type == "categorize" -> "分类"
        else -> entry.type
    }
    val diffA11y = when {
        !entry.hasRevisionDiff -> "记录类型 $badgeLabel"
        entry.diffBytes > 0 -> "增加 ${entry.diffBytes} 字节"
        entry.diffBytes < 0 -> "减少 ${-entry.diffBytes} 字节"
        else -> "字节数无变化"
    }

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .expressivePressMotion(rowInteraction, pressedScale = 0.985f)
            .clickable(
                interactionSource = rowInteraction,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClickLabel = if (entry.hasRevisionDiff) "查看 ${entry.title} 的修订差异" else "打开 ${entry.title}",
                onClick = onClick
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            // Row 1: Title + NamespacePill + Byte Delta Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (entry.namespace != 0) {
                        NamespacePill(namespaceId = entry.namespace)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = diffBg,
                    modifier = Modifier.semantics { contentDescription = diffA11y }
                ) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            fontFamily = if (entry.hasRevisionDiff) FontFamily.Monospace else FontFamily.Default
                        ),
                        color = diffFg,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // Row 2: Clickable Editor Pill + Flags (新 / 小 / 机) + East-8 CST Timestamp
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                if (entry.user.isNotBlank()) {
                    val userInteraction = remember(entry.rcId, entry.user) { MutableInteractionSource() }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .clip(CircleShape)
                            .expressivePressMotion(userInteraction, pressedScale = 0.96f)
                            .clickable(
                                interactionSource = userInteraction,
                                indication = ripple(bounded = true),
                                role = Role.Button,
                                onClickLabel = "查看用户 ${entry.user} 主页",
                                onClick = onUserClick
                            )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (entry.isBot) Icons.Rounded.SmartToy else Icons.Rounded.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = entry.user,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (entry.isNew) {
                    RecentChangeFlagBadge(
                        label = "新",
                        container = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                } else if (entry.isMinor) {
                    RecentChangeFlagBadge(
                        label = "小",
                        container = MaterialTheme.colorScheme.surfaceContainerHigh,
                        content = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (entry.isBot) {
                    RecentChangeFlagBadge(
                        label = "机",
                        container = MaterialTheme.colorScheme.tertiaryContainer,
                        content = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }

                if (formattedTime.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = formattedTime,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Row 3: Edit Summary + Localized Tags
            if (summaryLine.isNotBlank() || entry.tags.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (summaryLine.isNotBlank()) {
                        Text(
                            text = summaryLine,
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (entry.tags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            entry.tags.take(3).forEach { rawTag ->
                                val localized = WikiRevisionFormatters.localizeTag(rawTag)
                                if (localized.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
                                    ) {
                                        Text(
                                            text = localized,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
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

@Composable
private fun RecentChangeFlagBadge(
    label: String,
    container: Color,
    content: Color
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = container
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            ),
            color = content,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 5.5.dp, vertical = 1.5.dp)
        )
    }
}
