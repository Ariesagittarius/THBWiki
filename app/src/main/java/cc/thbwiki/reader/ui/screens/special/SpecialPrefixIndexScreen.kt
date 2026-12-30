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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FindInPage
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.AllPagesRedirectFilter
import cc.thbwiki.reader.data.special.SpecialPageIndexItem
import cc.thbwiki.reader.data.special.ThbSpecialNamespaces
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Pure-native MD3E screen for `特殊:前缀索引` (`Special:PrefixIndex`).
 *
 * Features real-time debounced prefix filtering, authoritative THBWiki namespace picker,
 * redirect filter chips, highlighted prefix matches, byte size badges, and infinite pagination.
 */
@Composable
fun SpecialPrefixIndexScreen(
    repository: WikiRepository,
    initialPrefix: String = "",
    initialNamespaceId: Int = 0,
    initialHideRedirects: Boolean = false,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val listState = rememberLazyListState()

    var prefixInput by rememberSaveable(initialPrefix) { mutableStateOf(initialPrefix.trim()) }
    var committedPrefix by rememberSaveable(initialPrefix) { mutableStateOf(initialPrefix.trim()) }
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

    // Real-time debounced prefix search (300ms)
    LaunchedEffect(prefixInput) {
        val clean = prefixInput.trim()
        if (clean != committedPrefix) {
            delay(300)
            committedPrefix = clean
        }
    }

    LaunchedEffect(committedPrefix, selectedNsId, redirectFilter, refreshNonce) {
        isLoading = true
        errorMsg = null
        loadMoreError = null
        runCatching {
            repository.specialDirectory.fetchPrefixIndex(
                prefix = committedPrefix,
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
            errorMsg = NetworkErrorFormatter.format(err, "前缀索引").toCompactMessage()
        }
        isLoading = false
    }

    fun loadMore() {
        val token = nextContinue ?: return
        if (isLoading || isLoadingMore) return
        val snapPrefix = committedPrefix
        val snapNs = selectedNsId
        val snapRedir = redirectFilter
        scope.launch {
            isLoadingMore = true
            loadMoreError = null
            runCatching {
                repository.specialDirectory.fetchPrefixIndex(
                    prefix = snapPrefix,
                    namespaceId = snapNs,
                    redirectFilter = snapRedir,
                    continueToken = token
                )
            }.onSuccess { page ->
                if (snapPrefix == committedPrefix && snapNs == selectedNsId && snapRedir == redirectFilter) {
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
        if (committedPrefix.isNotBlank()) append(" · 前缀「$committedPrefix」")
        if (items.isNotEmpty()) append(" · 已载入 ${items.size}${if (nextContinue != null) "+" else ""} 页")
    }

    SpecialPageScaffold(
        title = "前缀索引",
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
                    contentDescription = "刷新前缀索引"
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
                    value = prefixInput,
                    onValueChange = { prefixInput = it },
                    placeholder = "输入页面前缀实时筛选（如 东方红魔乡/）",
                    leadingIcon = Icons.Rounded.FindInPage,
                    onSubmit = {
                        val clean = prefixInput.trim()
                        if (clean != committedPrefix) committedPrefix = clean else refreshNonce++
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
                label = "prefixIndexState",
                modifier = Modifier.weight(1f)
            ) { (showLoading, showError, showEmpty) ->
                when {
                    showLoading -> {
                        ExpressiveLoadingView(
                            message = "正在检索「$nsLabel」前缀页面…",
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    showError -> {
                        SpecialErrorStateCard(
                            message = errorMsg ?: "无法加载前缀索引",
                            onRetry = { refreshNonce++ },
                            modifier = Modifier.padding(horizontal = hPad)
                        )
                    }

                    showEmpty -> {
                        SpecialEmptyStateCard(
                            icon = Icons.Rounded.FindInPage,
                            title = "未找到匹配前缀的页面",
                            description = "在「$nsLabel」下没有以前缀「$committedPrefix」开头的页面。",
                            actionLabel = if (committedPrefix.isNotBlank()) "清空前缀查看全部" else null,
                            onAction = {
                                prefixInput = ""
                                committedPrefix = ""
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
                                key = { _, item -> "pi_${item.namespace}_${item.title}" }
                            ) { idx, item ->
                                PageIndexRowCard(
                                    item = item,
                                    index = idx,
                                    count = items.size,
                                    highlightPrefix = committedPrefix,
                                    onClick = { onOpenArticle(item.title) }
                                )
                            }

                            item(key = "pi_footer") {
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

@Composable
internal fun PageIndexRowCard(
    item: SpecialPageIndexItem,
    index: Int,
    count: Int,
    highlightPrefix: String = "",
    onClick: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val displayTitle = remember(item.title, highlightPrefix, primary, onSurface) {
        buildAnnotatedString {
            val cleanPrefix = highlightPrefix.trim()
            val matchIdx = if (cleanPrefix.isNotEmpty()) {
                val colon = item.title.indexOf(':')
                val baseStart = if (item.namespace != 0 && colon >= 0) colon + 1 else 0
                if (item.title.regionMatches(baseStart, cleanPrefix, 0, cleanPrefix.length, ignoreCase = true)) {
                    baseStart
                } else -1
            } else -1

            if (matchIdx >= 0) {
                if (matchIdx > 0) append(item.title.substring(0, matchIdx))
                withStyle(SpanStyle(color = primary, fontWeight = FontWeight.ExtraBold)) {
                    append(item.title.substring(matchIdx, matchIdx + cleanPrefix.length))
                }
                append(item.title.substring(matchIdx + cleanPrefix.length))
            } else {
                append(item.title)
            }
        }
    }

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.isRedirect || item.lengthBytes != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (item.isRedirect) {
                            SpecialTonalBadge(
                                text = "重定向",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        if (item.lengthBytes != null) {
                            Text(
                                text = formatByteSize(item.lengthBytes.toLong()),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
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
