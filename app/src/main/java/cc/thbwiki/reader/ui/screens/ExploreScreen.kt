package cc.thbwiki.reader.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.TouhouSparkleIcon
import cc.thbwiki.reader.ui.components.WikiPageCard
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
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
}

@Composable
fun ExploreScreen(
    repository: WikiRepository,
    initialTab: Int = 0,
    tabRequestSeq: Int = 0,
    onOpenArticle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val tabs = ExploreCategoryTabs
    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, tabs.lastIndex)) }

    LaunchedEffect(initialTab, tabRequestSeq) {
        if (tabRequestSeq > 0) {
            selectedTab = initialTab.coerceIn(0, tabs.lastIndex)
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

    // Targeted scoped search state hydrated per-tab from session cache
    var searchQuery by remember(selectedTab) {
        mutableStateOf(ExploreSessionCache.tabSearchQueries[selectedTab].orEmpty())
    }
    var searchResults by remember(selectedTab) {
        mutableStateOf(ExploreSessionCache.tabSearchResults[selectedTab].orEmpty())
    }
    var isSearching by remember { mutableStateOf(false) }

    val adaptive = rememberThbAdaptiveMetrics()
    val initialScroll = ExploreSessionCache.tabScrollPositions[selectedTab] ?: (0 to 0)
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialScroll.first,
        initialFirstVisibleItemScrollOffset = initialScroll.second
    )
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = initialScroll.first,
        initialFirstVisibleItemScrollOffset = initialScroll.second
    )
    var previousTab by remember { mutableIntStateOf(selectedTab) }

    androidx.compose.runtime.DisposableEffect(selectedTab, listState, gridState, adaptive.isMediumOrWider) {
        onDispose {
            ExploreSessionCache.tabScrollPositions[selectedTab] = if (adaptive.isMediumOrWider) {
                gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
            } else {
                listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
            }
        }
    }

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
        if (previousTab != selectedTab) {
            ExploreSessionCache.tabScrollPositions[previousTab] = if (adaptive.isMediumOrWider) {
                gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
            } else {
                listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
            }
            previousTab = selectedTab
            val saved = ExploreSessionCache.tabScrollPositions[selectedTab] ?: (0 to 0)
            if (adaptive.isMediumOrWider) {
                gridState.scrollToItem(saved.first, saved.second)
            } else {
                listState.scrollToItem(saved.first, saved.second)
            }
        }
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

    // Infinite scroll trigger when approaching end of list or adaptive grid
    val shouldLoadMore by remember(selectedTab, searchQuery, adaptive.isMediumOrWider) {
        derivedStateOf {
            if (searchQuery.isNotBlank()) return@derivedStateOf false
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

    LaunchedEffect(shouldLoadMore, selectedTab) {
        if (shouldLoadMore) {
            loadMoreTab(selectedTab)
        }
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
                color = MaterialTheme.colorScheme.onBackground
            )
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
                        onValueChange = { searchQuery = it },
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
                        onClick = { searchQuery = "" },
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

        Spacer(Modifier.height(4.dp))

        PrimaryScrollableTabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.background,
            edgePadding = 16.dp
        ) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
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

        val isQueryActive = searchQuery.isNotBlank()
        val displayList = if (isQueryActive) searchResults else cache[selectedTab].orEmpty()

        when {
            isQueryActive && isSearching -> {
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
                        text = "在「${tabs[selectedTab]}」中未找到匹配「${searchQuery.trim()}」的词条",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            !isQueryActive && isLoadingInitial && displayList.isEmpty() -> {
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
                    TextButton(onClick = { loadInitialTab(selectedTab, force = true) }) {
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
                            exhaustedTabs[selectedTab] == true && displayList.isNotEmpty() -> {
                                Text(
                                    text = "已加载全部 ${displayList.size} 条「${tabs[selectedTab]}」",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                )
                            }
                            nextTokens[selectedTab] != null -> {
                                TextButton(onClick = { loadMoreTab(selectedTab) }) {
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
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        gridItems(displayList, key = { it.title }) { page ->
                            WikiPageCard(
                                page = page,
                                onClick = { onOpenArticle(page.title) }
                            )
                        }
                        if (!isQueryActive) {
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
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(displayList, key = { it.title }) { page ->
                            WikiPageCard(
                                page = page,
                                onClick = { onOpenArticle(page.title) }
                            )
                        }

                        if (!isQueryActive) {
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
