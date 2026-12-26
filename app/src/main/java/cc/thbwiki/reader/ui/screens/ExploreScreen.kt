package cc.thbwiki.reader.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.UserProfileFormatters
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.model.WikiSiteUserStats
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.ExpressiveSpringCard
import cc.thbwiki.reader.ui.components.NamespacePill
import cc.thbwiki.reader.ui.components.TouhouSparkleIcon
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.components.safeNonNegativeDp
import cc.thbwiki.reader.ui.components.wikiDirectionalContentTransform
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val ExploreCategoryTabs = listOf(
    "官方角色",
    "官方游戏",
    "官方原曲",
    "官方书籍",
    "游戏对话",
    "歌词库",
    "同人社团",
    "同人专辑"
)

internal object ExploreSessionCache {
    val categoryPages = mutableMapOf<Int, List<WikiPageSummary>>()
    val nextTokens = mutableMapOf<Int, String?>()
    val exhaustedTabs = mutableMapOf<Int, Boolean>()
    val tabSearchQueries = mutableMapOf<Int, String>()
    val tabSearchResults = mutableMapOf<Int, List<WikiPageSummary>>()
    val tabLastSearchedQueries = mutableMapOf<Int, String>()
    val tabScrollPositions = mutableMapOf<Int, Pair<Int, Int>>()
    var lastConsumedTabRequestSeq: Int = 0
    var siteUserStats: WikiSiteUserStats? = null
}

@Composable
fun ExploreScreen(
    repository: WikiRepository,
    initialTab: Int = 0,
    tabRequestSeq: Int = 0,
    onOpenArticle: (String) -> Unit,
    onOpenMemberDirectory: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val tabs = ExploreCategoryTabs
    val clampedInitialTab = initialTab.coerceIn(0, tabs.lastIndex)

    // When entering Explore from an external quick-nav jump (e.g. Home grid), start cleanly at top
    val hasPendingExternalJump = tabRequestSeq > ExploreSessionCache.lastConsumedTabRequestSeq
    if (hasPendingExternalJump) {
        ExploreSessionCache.tabScrollPositions[clampedInitialTab] = 0 to 0
    }

    var selectedTab by rememberSaveable { mutableIntStateOf(clampedInitialTab) }
    var scrollToTopSeq by remember { mutableIntStateOf(0) }
    var scrollToTopSmooth by remember { mutableStateOf(false) }

    LaunchedEffect(initialTab, tabRequestSeq) {
        if (tabRequestSeq > ExploreSessionCache.lastConsumedTabRequestSeq) {
            val target = initialTab.coerceIn(0, tabs.lastIndex)
            ExploreSessionCache.lastConsumedTabRequestSeq = tabRequestSeq
            ExploreSessionCache.tabScrollPositions[target] = 0 to 0
            selectedTab = target
            scrollToTopSmooth = false
            scrollToTopSeq += 1
        }
    }

    // Per-tab paginated cache & continue cursors hydrated from session cache
    val cache = remember {
        mutableStateMapOf<Int, List<WikiPageSummary>>().apply {
            putAll(ExploreSessionCache.categoryPages)
        }
    }
    val nextTokens = remember {
        mutableStateMapOf<Int, String?>().apply {
            putAll(ExploreSessionCache.nextTokens)
        }
    }
    val exhaustedTabs = remember {
        mutableStateMapOf<Int, Boolean>().apply {
            putAll(ExploreSessionCache.exhaustedTabs)
        }
    }

    var isLoadingInitial by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var siteStats by remember { mutableStateOf(ExploreSessionCache.siteUserStats) }

    LaunchedEffect(Unit) {
        if (siteStats == null) {
            runCatching { repository.fetchSiteUserStats() }
                .onSuccess { fetched ->
                    siteStats = fetched
                    ExploreSessionCache.siteUserStats = fetched
                }
        }
    }

    // Targeted scoped search state hydrated per-tab from session cache
    var searchQuery by remember(selectedTab) {
        mutableStateOf(ExploreSessionCache.tabSearchQueries[selectedTab].orEmpty())
    }
    var searchResults by remember(selectedTab) {
        mutableStateOf(ExploreSessionCache.tabSearchResults[selectedTab].orEmpty())
    }
    var isSearching by remember { mutableStateOf(false) }

    val adaptive = rememberThbAdaptiveMetrics()

    fun loadInitialTab(idx: Int, force: Boolean = false) {
        if (!force && cache.containsKey(idx)) return
        scope.launch {
            isLoadingInitial = true
            errorMsg = null
            runCatching { repository.loadExploreCategoryPage(idx, continueToken = null, limit = 24) }
                .onSuccess { (list, next) ->
                    cache[idx] = list
                    nextTokens[idx] = next
                    exhaustedTabs[idx] = next == null
                    ExploreSessionCache.categoryPages[idx] = list
                    ExploreSessionCache.nextTokens[idx] = next
                    ExploreSessionCache.exhaustedTabs[idx] = next == null
                }
                .onFailure { e -> errorMsg = e.message ?: "无法加载图鉴列表" }
            isLoadingInitial = false
        }
    }

    fun loadMoreTab(idx: Int) {
        if (isLoadingMore || isLoadingInitial) return
        if (exhaustedTabs[idx] == true) return
        val token = nextTokens[idx] ?: return
        scope.launch {
            isLoadingMore = true
            runCatching { repository.loadExploreCategoryPage(idx, continueToken = token, limit = 24) }
                .onSuccess { (more, next) ->
                    val existing = cache[idx].orEmpty()
                    val existingTitles = existing.mapTo(HashSet()) { it.title }
                    val merged = existing + more.filter { it.title !in existingTitles }
                    cache[idx] = merged
                    nextTokens[idx] = next
                    ExploreSessionCache.categoryPages[idx] = merged
                    ExploreSessionCache.nextTokens[idx] = next
                    if (next == null || more.isEmpty()) {
                        exhaustedTabs[idx] = true
                        ExploreSessionCache.exhaustedTabs[idx] = true
                    }
                }
            isLoadingMore = false
        }
    }

    LaunchedEffect(selectedTab) {
        loadInitialTab(selectedTab)
    }

    // Debounced server-side targeted search scoped strictly to the active category
    LaunchedEffect(selectedTab, searchQuery) {
        ExploreSessionCache.tabSearchQueries[selectedTab] = searchQuery
        val q = searchQuery.trim()
        if (q.isBlank()) {
            searchResults = emptyList()
            ExploreSessionCache.tabSearchResults.remove(selectedTab)
            ExploreSessionCache.tabLastSearchedQueries.remove(selectedTab)
            isSearching = false
            return@LaunchedEffect
        }
        // Instant hit when returning from an article with the same query already resolved
        val cachedQuery = ExploreSessionCache.tabLastSearchedQueries[selectedTab]
        val cachedResults = ExploreSessionCache.tabSearchResults[selectedTab]
        if (cachedQuery == q && cachedResults != null) {
            searchResults = cachedResults
            isSearching = false
            return@LaunchedEffect
        }
        isSearching = true
        delay(320L)
        val results = runCatching { repository.searchExploreCategory(selectedTab, q, limit = 24) }
            .getOrDefault(emptyList())
        // Fallback to instant local match if server incategory index misses newly added entries
        val resolved = if (results.isNotEmpty()) {
            results
        } else {
            cache[selectedTab].orEmpty().filter {
                it.displayTitle.contains(q, ignoreCase = true) ||
                    it.title.contains(q, ignoreCase = true) ||
                    it.description.contains(q, ignoreCase = true)
            }
        }
        searchResults = resolved
        ExploreSessionCache.tabSearchResults[selectedTab] = resolved
        ExploreSessionCache.tabLastSearchedQueries[selectedTab] = q
        isSearching = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = adaptive.browseMaxWidth)
                .fillMaxSize()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TouhouSparkleIcon(size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "图鉴",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalIconButton(
                    onClick = onOpenMemberDirectory,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Groups,
                        contentDescription = "维基成员",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Targeted scoped search bar for the currently selected category
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 4.dp)
                    .height(44.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "定向搜索",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp)
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "在「${tabs[selectedTab]}」中定向搜索…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { next ->
                                searchQuery = next
                                ExploreSessionCache.tabScrollPositions[selectedTab] = 0 to 0
                                scrollToTopSmooth = false
                                scrollToTopSeq += 1
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                searchQuery = ""
                                ExploreSessionCache.tabScrollPositions[selectedTab] = 0 to 0
                                scrollToTopSmooth = false
                                scrollToTopSeq += 1
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "清除",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            PrimaryScrollableTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.background,
                edgePadding = 16.dp
            ) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = {
                            ExploreSessionCache.tabScrollPositions[idx] = 0 to 0
                            if (selectedTab != idx) {
                                selectedTab = idx
                                scrollToTopSmooth = false
                                scrollToTopSeq += 1
                            } else {
                                // Re-tapping the active tab smoothly scrolls back to top (respecting reduceMotion)
                                scrollToTopSmooth = !reduceMotion
                                scrollToTopSeq += 1
                            }
                        },
                        text = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selectedTab == idx) FontWeight.ExtraBold else FontWeight.Medium
                            )
                        }
                    )
                }
            }

            // Per-tab AnimatedContent with isolated scroll states guarantees switching tabs always lands
            // cleanly at the top (0, 0) with zero bottom flash and respects LocalThbReduceMotion.
            val forwardTransform = wikiDirectionalContentTransform(forward = true, slideDistance = 16.dp)
            val backwardTransform = wikiDirectionalContentTransform(forward = false, slideDistance = 16.dp)
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    if (targetState > initialState) forwardTransform else backwardTransform
                },
                label = "exploreTabContent",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { activeTab ->
                val activeQuery = if (activeTab == selectedTab) {
                    searchQuery
                } else {
                    ExploreSessionCache.tabSearchQueries[activeTab].orEmpty()
                }
                val isQueryActive = activeQuery.isNotBlank()
                val displayList = if (isQueryActive) {
                    if (activeTab == selectedTab) searchResults
                    else ExploreSessionCache.tabSearchResults[activeTab].orEmpty()
                } else {
                    cache[activeTab].orEmpty()
                }

                val initialScroll = remember(activeTab) {
                    ExploreSessionCache.tabScrollPositions[activeTab] ?: (0 to 0)
                }
                val listState = rememberLazyListState(
                    initialFirstVisibleItemIndex = initialScroll.first,
                    initialFirstVisibleItemScrollOffset = initialScroll.second
                )
                val gridState = rememberLazyGridState(
                    initialFirstVisibleItemIndex = initialScroll.first,
                    initialFirstVisibleItemScrollOffset = initialScroll.second
                )

                DisposableEffect(activeTab, listState, gridState, adaptive.isMediumOrWider) {
                    onDispose {
                        // Persist reading position only when ExploreScreen itself leaves composition
                        // while staying on this tab; switching tabs already resets target tab to (0, 0).
                        if (activeTab == selectedTab) {
                            ExploreSessionCache.tabScrollPositions[activeTab] = if (adaptive.isMediumOrWider) {
                                gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
                            } else {
                                listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                            }
                        }
                    }
                }

                LaunchedEffect(scrollToTopSeq, activeTab, displayList.isNotEmpty(), adaptive.isMediumOrWider, reduceMotion) {
                    if (activeTab == selectedTab && scrollToTopSeq > 0 && displayList.isNotEmpty()) {
                        if (adaptive.isMediumOrWider) {
                            if (scrollToTopSmooth && !reduceMotion) {
                                if (gridState.firstVisibleItemIndex > 14) {
                                    gridState.scrollToItem(14)
                                }
                                gridState.animateScrollToItem(0)
                            } else {
                                gridState.scrollToItem(0, 0)
                            }
                        } else {
                            if (scrollToTopSmooth && !reduceMotion) {
                                if (listState.firstVisibleItemIndex > 12) {
                                    listState.scrollToItem(12)
                                }
                                listState.animateScrollToItem(0)
                            } else {
                                listState.scrollToItem(0, 0)
                            }
                        }
                    }
                }

                val shouldLoadMore by remember(activeTab, isQueryActive, adaptive.isMediumOrWider) {
                    derivedStateOf {
                        if (activeTab != selectedTab || isQueryActive) return@derivedStateOf false
                        if (adaptive.isMediumOrWider) {
                            val layoutInfo = gridState.layoutInfo
                            val total = layoutInfo.totalItemsCount
                            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                            total > 0 && lastVisible >= total - 6
                        } else {
                            val layoutInfo = listState.layoutInfo
                            val total = layoutInfo.totalItemsCount
                            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                            total > 0 && lastVisible >= total - 5
                        }
                    }
                }

                LaunchedEffect(shouldLoadMore, activeTab) {
                    if (shouldLoadMore && activeTab == selectedTab) {
                        loadMoreTab(activeTab)
                    }
                }

                when {
                    isQueryActive && isSearching && activeTab == selectedTab -> {
                        ExpressiveLoadingView(message = "少女祈祷中…")
                    }
                    isQueryActive && displayList.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp, horizontal = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "在「${tabs[activeTab]}」中未找到匹配「${activeQuery.trim()}」的词条",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    !isQueryActive && (isLoadingInitial || !cache.containsKey(activeTab)) && displayList.isEmpty() -> {
                        ExpressiveLoadingView(message = "少女祈祷中…")
                    }
                    !isQueryActive && errorMsg != null && displayList.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(errorMsg ?: "加载失败", color = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.height(8.dp))
                            TextButton(onClick = { loadInitialTab(activeTab, force = true) }) {
                                Text("重试")
                            }
                        }
                    }
                    else -> {
                        val loadMoreFooter: @Composable () -> Unit = {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                when {
                                    isLoadingMore && activeTab == selectedTab -> {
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
                                    exhaustedTabs[activeTab] == true && displayList.isNotEmpty() -> {
                                        Text(
                                            text = "已加载全部 ${displayList.size} 条「${tabs[activeTab]}」",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        )
                                    }
                                    nextTokens[activeTab] != null -> {
                                        TextButton(onClick = { loadMoreTab(activeTab) }) {
                                            Text("加载更多")
                                        }
                                    }
                                }
                            }
                        }

                        if (adaptive.isMediumOrWider) {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 320.dp),
                                state = gridState,
                                contentPadding = PaddingValues(
                                    start = adaptive.browseHorizontalPadding,
                                    end = adaptive.browseHorizontalPadding,
                                    top = 14.dp,
                                    bottom = adaptive.bottomChromeClearance
                                ),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                gridItems(displayList, key = { it.title }) { page ->
                                    ExploreEntryCard(
                                        page = page,
                                        onClick = { onOpenArticle(page.title) }
                                    )
                                }
                                if (!isQueryActive && displayList.isNotEmpty()) {
                                    item(key = "load_more_footer", span = { GridItemSpan(maxLineSpan) }) {
                                        loadMoreFooter()
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(
                                    start = 18.dp,
                                    end = 18.dp,
                                    top = 14.dp,
                                    bottom = adaptive.bottomChromeClearance
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(displayList, key = { it.title }) { page ->
                                    ExploreEntryCard(
                                        page = page,
                                        onClick = { onOpenArticle(page.title) }
                                    )
                                }

                                if (!isQueryActive && displayList.isNotEmpty()) {
                                    item(key = "load_more_footer") {
                                        loadMoreFooter()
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
private fun ExploreMemberDirectoryBanner(
    stats: WikiSiteUserStats?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val cornerRadius by animateDpAsState(
        targetValue = if (pressed && !reduceMotion) 16.dp else 22.dp,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "exploreMemberBannerCorner"
    )
    val cardShape = RoundedCornerShape(safeNonNegativeDp(cornerRadius))

    val subtitle = remember(stats) {
        if (stats != null && (stats.activeUsers > 0 || stats.adminCount > 0)) {
            buildList {
                if (stats.activeUsers > 0) add("活跃 ${UserProfileFormatters.formatEditCount(stats.activeUsers)} 人")
                if (stats.adminCount > 0) add("管理员 ${UserProfileFormatters.formatEditCount(stats.adminCount)} 位")
                if (stats.totalUsers > 0) add("注册 ${UserProfileFormatters.formatEditCount(stats.totalUsers)}")
            }.joinToString(" · ")
        } else {
            "浏览 THBWiki 活跃编者、管理姬与贡献者档案"
        }
    }

    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.56f),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .expressivePressMotion(interactionSource, pressedScale = 0.982f)
            .clip(cardShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = MaterialShapes.Flower.toShape(),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Groups,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "维基成员",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                    ) {
                        Text(
                            text = "社区名录",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.5.dp)
                        )
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.84f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                modifier = Modifier.size(28.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "进入维基成员目录",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * Explore catalog item card rendering single-request `generator=categorymembers` payloads:
 * 320px thumbnail (`thumbnail.source`), `collision-rules` tags (`page.categories`), and
 * `collision-state` description (`page.description`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExploreEntryCard(
    page: WikiPageSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ExpressiveSpringCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!page.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = page.thumbnailUrl,
                    contentDescription = page.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                )
                Spacer(Modifier.width(14.dp))
            } else {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(MaterialShapes.Cookie6Sided.toShape())
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = page.displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (page.namespace != 0) {
                        NamespacePill(page.namespace)
                    }
                }
                if (page.categories.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        page.categories.take(3).forEach { tag ->
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Text(
                                    text = tag,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
                if (page.description.isNotBlank()) {
                    Text(
                        text = page.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
