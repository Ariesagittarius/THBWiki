package cc.thbwiki.reader.ui.screens.special

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.QueryPageDescriptor
import cc.thbwiki.reader.data.special.QueryPageRegistry
import cc.thbwiki.reader.data.special.QueryPageRowItem
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.NamespacePill
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import kotlinx.coroutines.launch
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

private data class QueryPageCachedBoard(
    val items: List<QueryPageRowItem>,
    val nextOffset: Int?,
    val isCached: Boolean,
    val cachedTimestampIso: String
)

private object SpecialQueryPageSessionCache {
    val boards = mutableMapOf<String, QueryPageCachedBoard>()
}

/**
 * Unified pure-native MD3E ranking & maintenance board screen powered by [QueryPageRegistry]
 * and [cc.thbwiki.reader.data.special.SpecialQueryPageRepository].
 *
 * Serves `特殊:最多链接页面`, `特殊:最长页面`, `特殊:最多修订页面`, `特殊:需要的页面`,
 * `特殊:消歧义页面`, `特殊:重定向页列表`, `特殊:最短页面`, `特殊:孤立页面` and all extensible
 * `list=querypage` descriptors with horizontal board switcher chips, Top-3 expressive rank badges,
 * semantic metric pills, red-link safety feedback, and `qpoffset` pagination.
 */
@Composable
fun SpecialQueryPageScreen(
    repository: WikiRepository,
    initialBoardId: String,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }

    val resolvedInitialId = remember(initialBoardId) {
        (QueryPageRegistry.findById(initialBoardId) ?: QueryPageRegistry.LONG_PAGES).id
    }
    var activeBoardId by rememberSaveable(resolvedInitialId) { mutableStateOf(resolvedInitialId) }
    val activeDescriptor = remember(activeBoardId) {
        QueryPageRegistry.findById(activeBoardId) ?: QueryPageRegistry.LONG_PAGES
    }

    val chipBoards = remember(activeDescriptor) {
        val base = QueryPageRegistry.PRIMARY_BOARDS
        if (base.any { it.id == activeDescriptor.id }) base else listOf(activeDescriptor) + base
    }

    var items by remember { mutableStateOf<List<QueryPageRowItem>>(emptyList()) }
    var nextOffset by remember { mutableStateOf<Int?>(null) }
    var isCachedNotice by remember { mutableStateOf(false) }
    var cachedTsIso by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(true) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(activeDescriptor.id, refreshNonce) {
        val cached = SpecialQueryPageSessionCache.boards[activeDescriptor.id]
        if (refreshNonce == 0 && cached != null && cached.items.isNotEmpty()) {
            items = cached.items
            nextOffset = cached.nextOffset
            isCachedNotice = cached.isCached
            cachedTsIso = cached.cachedTimestampIso
            errorMsg = null
            loadMoreError = null
            isLoading = false
            return@LaunchedEffect
        }

        isLoading = true
        items = emptyList()
        nextOffset = null
        errorMsg = null
        loadMoreError = null
        runCatching {
            repository.specialQueryPages.fetchBoard(
                descriptor = activeDescriptor,
                offset = 0,
                limit = 40
            )
        }.onSuccess { page ->
            items = page.items
            nextOffset = page.nextOffset
            isCachedNotice = page.isCached
            cachedTsIso = page.cachedTimestampIso
            SpecialQueryPageSessionCache.boards[activeDescriptor.id] = QueryPageCachedBoard(
                items = page.items,
                nextOffset = page.nextOffset,
                isCached = page.isCached,
                cachedTimestampIso = page.cachedTimestampIso
            )
            if (listState.firstVisibleItemIndex > 0) {
                listState.scrollToItem(0, 0)
            }
        }.onFailure { err ->
            errorMsg = NetworkErrorFormatter.format(err, activeDescriptor.title).toCompactMessage()
        }
        isLoading = false
    }

    fun loadMore() {
        val offset = nextOffset ?: return
        if (isLoading || isLoadingMore) return
        val snapBoard = activeDescriptor
        scope.launch {
            isLoadingMore = true
            loadMoreError = null
            runCatching {
                repository.specialQueryPages.fetchBoard(
                    descriptor = snapBoard,
                    offset = offset,
                    limit = 40
                )
            }.onSuccess { page ->
                if (snapBoard.id == activeDescriptor.id) {
                    val seen = items.mapTo(HashSet()) { "${it.rank}_${it.title}" }
                    val fresh = page.items.filter { "${it.rank}_${it.title}" !in seen }
                    val merged = items + fresh
                    val next = if (page.nextOffset == offset || fresh.isEmpty()) null else page.nextOffset
                    items = merged
                    nextOffset = next
                    SpecialQueryPageSessionCache.boards[snapBoard.id] = QueryPageCachedBoard(
                        items = merged,
                        nextOffset = next,
                        isCached = page.isCached,
                        cachedTimestampIso = page.cachedTimestampIso
                    )
                }
            }.onFailure { err ->
                loadMoreError = NetworkErrorFormatter.format(err, "更多排行条目").toCompactMessage()
            }
            isLoadingMore = false
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && last >= total - 5
        }
    }
    LaunchedEffect(shouldLoadMore, nextOffset) {
        if (shouldLoadMore && nextOffset != null && loadMoreError == null) {
            loadMore()
        }
    }

    val showBackToTop by remember {
        computedStateOf { listState.firstVisibleItemIndex >= 8 }
    }

    val subtitleText = buildString {
        append(activeDescriptor.shortTitle)
        if (items.isNotEmpty()) append(" · 已载入 ${items.size}${if (nextOffset != null) "+" else ""} 项")
        if (isCachedNotice && cachedTsIso.isNotBlank()) {
            val formatted = WikiRevisionFormatters.formatCstTime(cachedTsIso)
            if (formatted.isNotBlank()) append(" · 缓存于 $formatted")
        }
    }

    SpecialPageScaffold(
        title = activeDescriptor.title,
        subtitle = subtitleText,
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
        actions = {
            IconButton(
                onClick = { refreshNonce++ },
                enabled = !isLoading
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "刷新榜单"
                )
            }
        },
        floatingActionButton = {
            SpecialQuickBackToTopFab(
                visible = showBackToTop,
                onClick = { scope.launch { listState.animateScrollToItem(0) } }
            )
        }
    ) { _, adaptive ->
        val hPad = adaptive.browseHorizontalPadding

        Column(modifier = Modifier.fillMaxSize()) {
            // Horizontal MD3E board switcher capsules
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = hPad, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                chipBoards.forEach { board ->
                    val selected = board.id == activeDescriptor.id
                    FilterChip(
                        selected = selected,
                        onClick = {
                            if (activeBoardId != board.id) {
                                activeBoardId = board.id
                                refreshNonce = 0
                            }
                        },
                        shape = CircleShape,
                        label = { Text(board.shortTitle) },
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

            AnimatedContent(
                targetState = Triple(
                    "${activeDescriptor.id}_loading_${isLoading && items.isEmpty()}",
                    errorMsg != null && items.isEmpty(),
                    items.isEmpty()
                ),
                transitionSpec = {
                    if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                    else fadeIn() togetherWith fadeOut()
                },
                label = "specialQueryPageState",
                modifier = Modifier.weight(1f)
            ) { (_, showError, showEmpty) ->
                when {
                    isLoading && items.isEmpty() -> {
                        ExpressiveLoadingView(
                            message = if (activeDescriptor.isHeavyLiveQuery) {
                                "全站链入统计数据量较大，正在实时计算排行…"
                            } else {
                                "正在拉取「${activeDescriptor.title}」榜单…"
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    showError -> {
                        SpecialErrorStateCard(
                            message = errorMsg ?: "无法加载榜单数据",
                            onRetry = { refreshNonce++ },
                            modifier = Modifier.padding(horizontal = hPad)
                        )
                    }

                    showEmpty -> {
                        SpecialEmptyStateCard(
                            icon = Icons.Rounded.Leaderboard,
                            title = "当前榜单暂无条目",
                            description = "「${activeDescriptor.title}」目前未返回可展示的记录。",
                            actionLabel = "重新拉取",
                            onAction = { refreshNonce++ },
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
                                top = 6.dp,
                                bottom = 28.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                        ) {
                            item(key = "qp_banner_${activeDescriptor.id}") {
                                QueryPageHeaderBanner(
                                    descriptor = activeDescriptor,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )
                            }

                            itemsIndexed(
                                items = items,
                                key = { _, row -> "qp_${activeDescriptor.id}_${row.rank}_${row.title}" }
                            ) { idx, row ->
                                QueryPageRankRowCard(
                                    row = row,
                                    index = idx,
                                    count = items.size,
                                    onClickRow = {
                                        if (row.isRedLink) {
                                            scope.launch {
                                                val hint = if (row.formattedMetric.isNotBlank()) {
                                                    "词条「${row.title}」尚未创建（${row.formattedMetric}）"
                                                } else {
                                                    "词条「${row.title}」尚未创建（待撰页面）"
                                                }
                                                snackbarHostState.showSnackbar(hint)
                                            }
                                        } else {
                                            onOpenArticle(row.title)
                                        }
                                    },
                                    onClickRedirectTarget = { target ->
                                        onOpenArticle(target)
                                    }
                                )
                            }

                            item(key = "qp_footer") {
                                SpecialPaginationFooter(
                                    isLoadingMore = isLoadingMore,
                                    hasMore = nextOffset != null,
                                    loadMoreError = loadMoreError,
                                    loadedCount = items.size,
                                    unitLabel = "条记录",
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

@Composable
private fun QueryPageHeaderBanner(
    descriptor: QueryPageDescriptor,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.52f),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = MaterialShapes.Cookie6Sided.toShape(),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Leaderboard,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = descriptor.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    text = descriptor.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.84f)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QueryPageRankRowCard(
    row: QueryPageRowItem,
    index: Int,
    count: Int,
    onClickRow: () -> Unit,
    onClickRedirectTarget: (String) -> Unit
) {
    val isTop3 = row.rank in 1..3
    val rowContainer = when (row.rank) {
        1 -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.36f)
        2 -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.34f)
        3 -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.34f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = rowContainer
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .clickable(onClick = onClickRow)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Rank medal / numeral badge
            QueryPageRankBadge(rank = row.rank)

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = row.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (isTop3) FontWeight.ExtraBold else FontWeight.Bold
                        ),
                        color = if (row.isRedLink) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (row.namespace != 0) {
                        NamespacePill(row.namespace)
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (row.isRedLink) {
                        SpecialTonalBadge(
                            text = "待创建",
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }

                    if (!row.redirectTargetTitle.isNullOrBlank()) {
                        val finalTarget = row.doubleRedirectFinalTitle ?: row.redirectTargetTitle
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .clickable { onClickRedirectTarget(finalTarget) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = row.formattedMetric.removePrefix("→ ").trim(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else if (row.formattedMetric.isNotBlank()) {
                        SpecialTonalBadge(
                            text = row.formattedMetric,
                            containerColor = when (row.rank) {
                                1 -> MaterialTheme.colorScheme.primaryContainer
                                2 -> MaterialTheme.colorScheme.secondaryContainer
                                3 -> MaterialTheme.colorScheme.tertiaryContainer
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            contentColor = when (row.rank) {
                                1 -> MaterialTheme.colorScheme.onPrimaryContainer
                                2 -> MaterialTheme.colorScheme.onSecondaryContainer
                                3 -> MaterialTheme.colorScheme.onTertiaryContainer
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }

            if (!row.isRedLink) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun QueryPageRankBadge(rank: Int) {
    val (shape, bg, fg) = when (rank) {
        1 -> Triple(
            MaterialShapes.SoftBurst.toShape(),
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.onPrimary
        )
        2 -> Triple(
            MaterialShapes.Cookie6Sided.toShape(),
            MaterialTheme.colorScheme.secondary,
            MaterialTheme.colorScheme.onSecondary
        )
        3 -> Triple(
            MaterialShapes.Flower.toShape(),
            MaterialTheme.colorScheme.tertiary,
            MaterialTheme.colorScheme.onTertiary
        )
        else -> Triple(
            RoundedCornerShape(10.dp),
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    Surface(
        shape = shape,
        color = bg,
        modifier = Modifier.size(if (rank in 1..3) 36.dp else 32.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = if (rank <= 999) "$rank" else "${rank / 1000}k",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (rank in 1..3) FontWeight.Black else FontWeight.Bold,
                    fontFamily = ThbCodeFontFamily,
                    fontSize = if (rank in 1..3) 13.sp else 11.5.sp
                ),
                color = fg,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
