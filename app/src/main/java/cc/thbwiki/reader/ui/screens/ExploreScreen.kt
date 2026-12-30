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
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Apps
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cc.thbwiki.reader.ui.viewmodel.ExploreViewModel
import cc.thbwiki.reader.ui.viewmodel.thbScreenViewModel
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
import cc.thbwiki.reader.data.repository.ExploreFeedGateway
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

@Composable
fun ExploreScreen(
    gateway: ExploreFeedGateway,
    initialTab: Int = 0,
    tabRequestSeq: Int = 0,
    onOpenArticle: (String) -> Unit,
    onOpenMemberDirectory: () -> Unit = {},
    onOpenSpecialPages: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val tabs = ExploreCategoryTabs
    val viewModel: ExploreViewModel = thbScreenViewModel { handle ->
        ExploreViewModel(gateway, handle, tabCount = tabs.size)
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(initialTab, tabRequestSeq) {
        viewModel.bindExternalTabRequest(initialTab, tabRequestSeq)
    }

    val selectedTab = uiState.selectedTab
    val cache = uiState.categoryPages
    val nextTokens = uiState.nextTokens
    val exhaustedTabs = uiState.exhaustedTabs
    val isLoadingInitial = uiState.isLoadingInitial
    val isLoadingMore = uiState.isLoadingMore
    val errorMsg = uiState.errorMsg
    val searchQuery = uiState.activeQuery
    val isSearching = uiState.isSearching
    val scrollToTopSeq = uiState.scrollToTopSeq
    val scrollToTopSmooth = uiState.scrollToTopSmooth

    // Targeted scoped TextFieldState hydrated per-tab from ViewModel state
    val searchFieldState = remember(selectedTab) {
        TextFieldState(uiState.tabSearchQueries[selectedTab].orEmpty())
    }
    LaunchedEffect(searchFieldState, selectedTab) {
        var first = true
        snapshotFlow { searchFieldState.text.toString() }.collect { next ->
            if (first) {
                first = false
            } else {
                viewModel.updateSearchQuery(next)
            }
        }
    }

    val adaptive = rememberThbAdaptiveMetrics()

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
                    onClick = onOpenSpecialPages,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Apps,
                        contentDescription = "全部特殊页面",
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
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
                            state = searchFieldState,
                            lineLimits = TextFieldLineLimits.SingleLine,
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
                                searchFieldState.clearText()
                                viewModel.updateSearchQuery("")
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
                        onClick = { viewModel.onTabClick(idx, reduceMotion) },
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
                val activeQuery = uiState.tabSearchQueries[activeTab].orEmpty()
                val isQueryActive = activeQuery.isNotBlank()
                val displayList = if (isQueryActive) {
                    uiState.tabSearchResults[activeTab].orEmpty()
                } else {
                    cache[activeTab].orEmpty()
                }

                val initialScroll = remember(activeTab) {
                    uiState.tabScrollPositions[activeTab]
                }
                val listState = rememberLazyListState(
                    initialFirstVisibleItemIndex = initialScroll?.index ?: 0,
                    initialFirstVisibleItemScrollOffset = initialScroll?.offset ?: 0
                )
                val gridState = rememberLazyGridState(
                    initialFirstVisibleItemIndex = initialScroll?.index ?: 0,
                    initialFirstVisibleItemScrollOffset = initialScroll?.offset ?: 0
                )

                DisposableEffect(activeTab, listState, gridState, adaptive.isMediumOrWider) {
                    onDispose {
                        // Persist reading position only when ExploreScreen itself leaves composition
                        // while staying on this tab; switching tabs already resets target tab to (0, 0).
                        if (activeTab == viewModel.uiState.value.selectedTab) {
                            val (idx, off) = if (adaptive.isMediumOrWider) {
                                gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
                            } else {
                                listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                            }
                            viewModel.saveTabScrollPosition(activeTab, idx, off)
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
                        viewModel.loadMoreTab(activeTab)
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
                            TextButton(onClick = { viewModel.loadInitialTab(activeTab, force = true) }) {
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
                                        TextButton(onClick = { viewModel.loadMoreTab(activeTab) }) {
                                            Text("加载更多")
                                        }
                                    }
                                }
                            }
                        }

                        val exploreCacheWindow = remember {
                            LazyLayoutCacheWindow(aheadFraction = 0.6f, behindFraction = 0.35f)
                        }
                        if (adaptive.isMediumOrWider) {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 320.dp),
                                state = gridState,
                                cacheWindow = exploreCacheWindow,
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
                                cacheWindow = exploreCacheWindow,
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
