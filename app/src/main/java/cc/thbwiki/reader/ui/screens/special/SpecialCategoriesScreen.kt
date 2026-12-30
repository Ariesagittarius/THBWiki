package cc.thbwiki.reader.ui.screens.special

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.SpecialCategoryItem
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import kotlinx.coroutines.launch

/**
 * Pure-native MD3E screen for `特殊:分类` (`Special:Categories`).
 *
 * Features start-name定位 (`acfrom`), hide-empty (`acmin=1`) & hide-hidden toggles,
 * tonal stat capsules (`词条 / 子分类 / 文件`), and direct navigation to `分类:<name>`.
 */
@Composable
fun SpecialCategoriesScreen(
    repository: WikiRepository,
    initialFrom: String = "",
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val listState = rememberLazyListState()

    var fromInput by rememberSaveable(initialFrom) { mutableStateOf(initialFrom.trim()) }
    var committedFrom by rememberSaveable(initialFrom) { mutableStateOf(initialFrom.trim()) }
    var hideEmpty by rememberSaveable { mutableStateOf(true) }
    var hideHidden by rememberSaveable { mutableStateOf(false) }

    var items by remember { mutableStateOf<List<SpecialCategoryItem>>(emptyList()) }
    var nextContinue by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(committedFrom, hideEmpty, hideHidden, refreshNonce) {
        isLoading = true
        errorMsg = null
        loadMoreError = null
        runCatching {
            repository.specialDirectory.fetchCategories(
                from = committedFrom,
                hideEmpty = hideEmpty,
                hideHidden = hideHidden,
                continueToken = null
            )
        }.onSuccess { page ->
            items = page.items
            nextContinue = page.nextContinue
            if (listState.firstVisibleItemIndex > 0) {
                listState.scrollToItem(0, 0)
            }
        }.onFailure { err ->
            errorMsg = NetworkErrorFormatter.format(err, "站点分类目录").toCompactMessage()
        }
        isLoading = false
    }

    fun loadMore() {
        val token = nextContinue ?: return
        if (isLoading || isLoadingMore) return
        val snapFrom = committedFrom
        val snapEmpty = hideEmpty
        val snapHidden = hideHidden
        scope.launch {
            isLoadingMore = true
            loadMoreError = null
            runCatching {
                repository.specialDirectory.fetchCategories(
                    from = snapFrom,
                    hideEmpty = snapEmpty,
                    hideHidden = snapHidden,
                    continueToken = token
                )
            }.onSuccess { page ->
                if (snapFrom == committedFrom && snapEmpty == hideEmpty && snapHidden == hideHidden) {
                    val seen = items.mapTo(HashSet()) { it.name }
                    val fresh = page.items.filter { it.name !in seen }
                    items = items + fresh
                    nextContinue = if (page.nextContinue == token || fresh.isEmpty()) null else page.nextContinue
                }
            }.onFailure { err ->
                loadMoreError = NetworkErrorFormatter.format(err, "更多分类").toCompactMessage()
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
    LaunchedEffect(shouldLoadMore, nextContinue) {
        if (shouldLoadMore && nextContinue != null && loadMoreError == null) {
            loadMore()
        }
    }

    val showBackToTop by remember {
        computedStateOf { listState.firstVisibleItemIndex >= 8 }
    }

    val subtitleText = buildString {
        if (committedFrom.isNotBlank()) append("起自「$committedFrom」 · ")
        if (items.isNotEmpty()) {
            append("已载入 ${items.size}${if (nextContinue != null) "+" else ""} 个分类")
        } else {
            append("浏览全站 MediaWiki 分类目录")
        }
    }

    SpecialPageScaffold(
        title = "全站分类",
        subtitle = subtitleText,
        onBack = onBack,
        modifier = modifier,
        actions = {
            IconButton(
                onClick = { refreshNonce++ },
                enabled = !isLoading
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "刷新分类目录"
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = hPad, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpecialSearchInputBar(
                    value = fromInput,
                    onValueChange = { fromInput = it },
                    placeholder = "从指定分类名定位（如 官方角色）",
                    leadingIcon = Icons.Rounded.Category,
                    submitLabel = "定位",
                    onSubmit = {
                        val clean = fromInput.trim()
                        if (clean != committedFrom) committedFrom = clean else refreshNonce++
                    }
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = hideEmpty,
                        onClick = { hideEmpty = !hideEmpty },
                        shape = CircleShape,
                        label = { Text("隐藏空分类") },
                        leadingIcon = if (hideEmpty) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(FilterChipDefaults.IconSize)
                                )
                            }
                        } else null
                    )
                    FilterChip(
                        selected = hideHidden,
                        onClick = { hideHidden = !hideHidden },
                        shape = CircleShape,
                        label = { Text("过滤隐藏分类") },
                        leadingIcon = if (hideHidden) {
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
                targetState = Triple(isLoading && items.isEmpty(), errorMsg != null && items.isEmpty(), items.isEmpty()),
                transitionSpec = {
                    if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                    else fadeIn() togetherWith fadeOut()
                },
                label = "specialCategoriesState",
                modifier = Modifier.weight(1f)
            ) { (showLoading, showError, showEmpty) ->
                when {
                    showLoading -> {
                        ExpressiveLoadingView(
                            message = "正在加载全站分类统计…",
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    showError -> {
                        SpecialErrorStateCard(
                            message = errorMsg ?: "无法加载分类列表",
                            onRetry = { refreshNonce++ },
                            modifier = Modifier.padding(horizontal = hPad)
                        )
                    }

                    showEmpty -> {
                        SpecialEmptyStateCard(
                            icon = Icons.Rounded.Category,
                            title = "未找到匹配的分类",
                            description = "在当前起始位置与过滤条件下没有可显示的分类。",
                            actionLabel = if (committedFrom.isNotBlank() || hideEmpty || hideHidden) "重置筛选" else null,
                            onAction = {
                                fromInput = ""
                                committedFrom = ""
                                hideEmpty = false
                                hideHidden = false
                            },
                            modifier = Modifier.padding(horizontal = hPad)
                        )
                    }

                    else -> {
                        val categoriesCacheWindow = remember {
                            LazyLayoutCacheWindow(aheadFraction = 0.55f, behindFraction = 0.3f)
                        }
                        LazyColumn(
                            state = listState,
                            cacheWindow = categoriesCacheWindow,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = hPad,
                                end = hPad,
                                top = 6.dp,
                                bottom = 28.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                        ) {
                            itemsIndexed(
                                items = items,
                                key = { _, item -> "cat_${item.name}" }
                            ) { idx, item ->
                                CategoryDirectoryRowCard(
                                    item = item,
                                    index = idx,
                                    count = items.size,
                                    onClick = { onOpenArticle(item.fullTitle) }
                                )
                            }

                            item(key = "cat_footer") {
                                SpecialPaginationFooter(
                                    isLoadingMore = isLoadingMore,
                                    hasMore = nextContinue != null,
                                    loadMoreError = loadMoreError,
                                    loadedCount = items.size,
                                    unitLabel = "个分类",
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryDirectoryRowCard(
    item: SpecialCategoryItem,
    index: Int,
    count: Int,
    onClick: () -> Unit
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
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.isHidden) {
                        SpecialTonalBadge(
                            text = "隐藏",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    SpecialTonalBadge(
                        text = "词条 ${item.pageCount}",
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (item.subcatCount > 0) {
                        SpecialTonalBadge(
                            text = "子分类 ${item.subcatCount}",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    if (item.fileCount > 0) {
                        SpecialTonalBadge(
                            text = "文件 ${item.fileCount}",
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (item.totalSize == 0) {
                        SpecialTonalBadge(
                            text = "空分类",
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
