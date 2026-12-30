package cc.thbwiki.reader.ui.screens.special

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.AllPagesRedirectFilter
import cc.thbwiki.reader.data.special.SpecialPageIndexItem
import cc.thbwiki.reader.data.special.ThbSpecialNamespaces
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import kotlinx.coroutines.launch

/**
 * Pure-native MD3E screen for `特殊:所有页面` (`Special:AllPages`).
 *
 * Features verified THBWiki namespace picker, start-title jump input (`apfrom`),
 * redirect visibility filter chips, infinite alphabetical browsing, and back-to-top FAB.
 */
@Composable
fun SpecialAllPagesScreen(
    repository: WikiRepository,
    initialFrom: String = "",
    initialNamespaceId: Int = 0,
    initialHideRedirects: Boolean = false,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val listState = rememberLazyListState()

    var fromInput by rememberSaveable(initialFrom) { mutableStateOf(initialFrom.trim()) }
    var committedFrom by rememberSaveable(initialFrom) { mutableStateOf(initialFrom.trim()) }
    var selectedNsId by rememberSaveable(initialNamespaceId) { mutableIntStateOf(initialNamespaceId.coerceAtLeast(0)) }
    var redirectFilterOrdinal by rememberSaveable {
        mutableIntStateOf(
            if (initialHideRedirects) AllPagesRedirectFilter.NON_REDIRECTS.ordinal
            else AllPagesRedirectFilter.ALL.ordinal
        )
    }
    val redirectFilter = AllPagesRedirectFilter.entries.getOrElse(redirectFilterOrdinal) { AllPagesRedirectFilter.ALL }

    var items by remember { mutableStateOf<List<SpecialPageIndexItem>>(emptyList()) }
    var nextContinue by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(committedFrom, selectedNsId, redirectFilter, refreshNonce) {
        isLoading = true
        errorMsg = null
        loadMoreError = null
        runCatching {
            repository.specialDirectory.fetchAllPages(
                fromTitle = committedFrom,
                namespaceId = selectedNsId,
                redirectFilter = redirectFilter,
                continueToken = null
            )
        }.onSuccess { page ->
            items = page.items
            nextContinue = page.nextContinue
            if (listState.firstVisibleItemIndex > 0) {
                listState.scrollToItem(0, 0)
            }
        }.onFailure { err ->
            errorMsg = NetworkErrorFormatter.format(err, "所有页面").toCompactMessage()
        }
        isLoading = false
    }

    fun loadMore() {
        val token = nextContinue ?: return
        if (isLoading || isLoadingMore) return
        val snapFrom = committedFrom
        val snapNs = selectedNsId
        val snapRedir = redirectFilter
        scope.launch {
            isLoadingMore = true
            loadMoreError = null
            runCatching {
                repository.specialDirectory.fetchAllPages(
                    fromTitle = snapFrom,
                    namespaceId = snapNs,
                    redirectFilter = snapRedir,
                    continueToken = token
                )
            }.onSuccess { page ->
                if (snapFrom == committedFrom && snapNs == selectedNsId && snapRedir == redirectFilter) {
                    val seen = items.mapTo(HashSet()) { it.title }
                    val fresh = page.items.filter { it.title !in seen }
                    items = items + fresh
                    nextContinue = if (page.nextContinue == token || fresh.isEmpty()) null else page.nextContinue
                }
            }.onFailure { err ->
                loadMoreError = NetworkErrorFormatter.format(err, "更多页面").toCompactMessage()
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

    val nsLabel = ThbSpecialNamespaces.labelForId(selectedNsId)
    val subtitleText = buildString {
        append(nsLabel)
        if (committedFrom.isNotBlank()) append(" · 起自「$committedFrom」")
        if (items.isNotEmpty()) append(" · 已载入 ${items.size}${if (nextContinue != null) "+" else ""} 页")
    }

    SpecialPageScaffold(
        title = "所有页面",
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
                    contentDescription = "刷新页面列表"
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
                    placeholder = "从指定词条开始定位（如 博丽）",
                    leadingIcon = Icons.AutoMirrored.Rounded.FormatListBulleted,
                    submitLabel = "定位",
                    onSubmit = {
                        val clean = fromInput.trim()
                        if (clean != committedFrom) committedFrom = clean else refreshNonce++
                    }
                )

                SpecialNamespacePickerRow(
                    selectedNamespaceId = selectedNsId,
                    allowAllOption = false,
                    onSelectNamespace = { id -> selectedNsId = (id ?: 0).coerceAtLeast(0) }
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AllPagesRedirectFilter.entries.forEach { opt ->
                        val selected = opt == redirectFilter
                        FilterChip(
                            selected = selected,
                            onClick = { redirectFilterOrdinal = opt.ordinal },
                            shape = CircleShape,
                            label = { Text(opt.label) },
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
            }

            AnimatedContent(
                targetState = Triple(isLoading && items.isEmpty(), errorMsg != null && items.isEmpty(), items.isEmpty()),
                transitionSpec = {
                    if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                    else fadeIn() togetherWith fadeOut()
                },
                label = "allPagesState",
                modifier = Modifier.weight(1f)
            ) { (showLoading, showError, showEmpty) ->
                when {
                    showLoading -> {
                        ExpressiveLoadingView(
                            message = "正在加载「$nsLabel」页面目录…",
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    showError -> {
                        SpecialErrorStateCard(
                            message = errorMsg ?: "无法加载所有页面",
                            onRetry = { refreshNonce++ },
                            modifier = Modifier.padding(horizontal = hPad)
                        )
                    }

                    showEmpty -> {
                        SpecialEmptyStateCard(
                            icon = Icons.AutoMirrored.Rounded.FormatListBulleted,
                            title = "当前位置之后暂无页面",
                            description = "在「$nsLabel」下从「$committedFrom」起没有更多匹配条件的词条。",
                            actionLabel = if (committedFrom.isNotBlank()) "从头浏览" else null,
                            onAction = {
                                fromInput = ""
                                committedFrom = ""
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
                                top = 6.dp,
                                bottom = 28.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                        ) {
                            itemsIndexed(
                                items = items,
                                key = { _, item -> "ap_${item.namespace}_${item.title}" }
                            ) { idx, item ->
                                PageIndexRowCard(
                                    item = item,
                                    index = idx,
                                    count = items.size,
                                    onClick = { onOpenArticle(item.title) }
                                )
                            }

                            item(key = "ap_footer") {
                                SpecialPaginationFooter(
                                    isLoadingMore = isLoadingMore,
                                    hasMore = nextContinue != null,
                                    loadMoreError = loadMoreError,
                                    loadedCount = items.size,
                                    unitLabel = "个页面",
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
