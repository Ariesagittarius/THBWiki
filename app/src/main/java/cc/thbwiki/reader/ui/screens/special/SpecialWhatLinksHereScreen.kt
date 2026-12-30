package cc.thbwiki.reader.ui.screens.special

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.WikiNamespaceMapper
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.BacklinkRelationKind
import cc.thbwiki.reader.data.special.WhatLinksHereCursor
import cc.thbwiki.reader.data.special.WhatLinksHereFilter
import cc.thbwiki.reader.data.special.WhatLinksHereItem
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.NamespacePill
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import kotlinx.coroutines.launch

/**
 * Pure-native MD3E screen for `特殊:链入页面` (`Special:WhatLinksHere`).
 *
 * Features:
 * - Target title input bar + THBWiki verified namespace filter chips + relation toggles
 *   (`含链入` / `含嵌入` / `含文件使用` / `含重定向`)
 * - Segmented list with semantic relation badges and secondary redirect expansion (`redirlinks`)
 * - One-tap open article OR one-tap pivot to inspect WhatLinksHere of any listed page
 */
@Composable
fun SpecialWhatLinksHereScreen(
    repository: WikiRepository,
    initialTargetTitle: String = "",
    initialNamespaceId: Int? = null,
    initialHideLinks: Boolean = false,
    initialHideTransclusions: Boolean = false,
    initialHideRedirects: Boolean = false,
    initialHideImages: Boolean = false,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val listState = rememberLazyListState()

    var queryInput by rememberSaveable(initialTargetTitle) { mutableStateOf(initialTargetTitle.trim()) }
    var activeTarget by rememberSaveable(initialTargetTitle) { mutableStateOf(initialTargetTitle.trim()) }
    var selectedNsId by rememberSaveable(initialNamespaceId) { mutableStateOf(initialNamespaceId) }
    var includeLinks by rememberSaveable { mutableStateOf(!initialHideLinks) }
    var includeTransclusions by rememberSaveable { mutableStateOf(!initialHideTransclusions) }
    var includeImageUsage by rememberSaveable { mutableStateOf(!initialHideImages) }
    var includeRedirects by rememberSaveable { mutableStateOf(!initialHideRedirects) }

    var items by remember { mutableStateOf<List<WhatLinksHereItem>>(emptyList()) }
    var nextCursor by remember { mutableStateOf<WhatLinksHereCursor?>(null) }
    var isLoading by remember { mutableStateOf(activeTarget.isNotBlank()) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var expandedRedirectKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    val isFileTarget = remember(activeTarget) {
        activeTarget.isNotBlank() && WikiNamespaceMapper.resolveNamespaceId(activeTarget) == 6
    }

    val activeFilter = remember(
        activeTarget,
        selectedNsId,
        includeLinks,
        includeTransclusions,
        includeImageUsage,
        includeRedirects
    ) {
        WhatLinksHereFilter(
            targetTitle = activeTarget,
            namespaceId = selectedNsId,
            includeLinks = includeLinks,
            includeTransclusions = includeTransclusions,
            includeImageUsage = includeImageUsage,
            includeRedirects = includeRedirects
        )
    }

    LaunchedEffect(activeFilter, refreshNonce) {
        if (activeFilter.targetTitle.isBlank()) {
            items = emptyList()
            nextCursor = null
            errorMsg = null
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        errorMsg = null
        loadMoreError = null
        expandedRedirectKeys = emptySet()
        runCatching {
            repository.specialDirectory.fetchWhatLinksHere(filter = activeFilter, cursor = null)
        }.onSuccess { page ->
            items = page.items
            nextCursor = page.nextCursor
            if (listState.firstVisibleItemIndex > 0) {
                listState.scrollToItem(0, 0)
            }
        }.onFailure { err ->
            errorMsg = NetworkErrorFormatter.format(err, "链入页面").toCompactMessage()
        }
        isLoading = false
    }

    fun loadMore() {
        val cursor = nextCursor ?: return
        if (isLoading || isLoadingMore) return
        val snapshotFilter = activeFilter
        scope.launch {
            isLoadingMore = true
            loadMoreError = null
            runCatching {
                repository.specialDirectory.fetchWhatLinksHere(filter = snapshotFilter, cursor = cursor)
            }.onSuccess { page ->
                if (snapshotFilter == activeFilter) {
                    val existingByKey = items.associateBy { "${it.namespace}:${it.title}" }.toMutableMap()
                    val ordered = items.toMutableList()
                    for (fresh in page.items) {
                        val key = "${fresh.namespace}:${fresh.title}"
                        val prev = existingByKey[key]
                        if (prev == null) {
                            existingByKey[key] = fresh
                            ordered.add(fresh)
                        } else {
                            val idx = ordered.indexOfFirst { "${it.namespace}:${it.title}" == key }
                            if (idx >= 0) {
                                val mergedItem = prev.copy(
                                    relations = prev.relations + fresh.relations,
                                    isRedirect = prev.isRedirect || fresh.isRedirect,
                                    redirectLinks = (prev.redirectLinks + fresh.redirectLinks)
                                        .distinctBy { "${it.namespace}:${it.title}" }
                                )
                                ordered[idx] = mergedItem
                                existingByKey[key] = mergedItem
                            }
                        }
                    }
                    items = ordered
                    nextCursor = page.nextCursor
                }
            }.onFailure { err ->
                loadMoreError = NetworkErrorFormatter.format(err, "更多链入页面").toCompactMessage()
            }
            isLoadingMore = false
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && last >= total - 4
        }
    }
    LaunchedEffect(shouldLoadMore, nextCursor) {
        if (shouldLoadMore && nextCursor != null && loadMoreError == null) {
            loadMore()
        }
    }

    val showBackToTop by remember {
        computedStateOf { listState.firstVisibleItemIndex >= 6 }
    }

    val subtitleText = when {
        activeTarget.isBlank() -> "查看哪些页面链接、嵌入或使用了指定词条"
        isLoading && items.isEmpty() -> "正在查询「$activeTarget」的链入页面…"
        items.isNotEmpty() -> "「$activeTarget」· 已载入 ${items.size}${if (nextCursor != null) "+" else ""} 项"
        else -> "目标：$activeTarget"
    }

    SpecialPageScaffold(
        title = "链入页面",
        subtitle = subtitleText,
        onBack = onBack,
        modifier = modifier,
        actions = {
            if (activeTarget.isNotBlank()) {
                IconButton(
                    onClick = { refreshNonce++ },
                    enabled = !isLoading
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "刷新链入列表"
                    )
                }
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
            // Controls area: Target input + Namespace chips + Relation toggles
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = hPad, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpecialSearchInputBar(
                    value = queryInput,
                    onValueChange = { queryInput = it },
                    placeholder = "输入词条或文件标题（如 博丽灵梦）",
                    leadingIcon = Icons.Rounded.Link,
                    submitLabel = "查询",
                    onSubmit = {
                        val clean = queryInput.trim()
                        if (clean != activeTarget) {
                            activeTarget = clean
                        } else if (clean.isNotBlank()) {
                            refreshNonce++
                        }
                    }
                )

                SpecialNamespacePickerRow(
                    selectedNamespaceId = selectedNsId,
                    allowAllOption = true,
                    onSelectNamespace = { selectedNsId = it }
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RelationToggleChip("含链入", includeLinks) { includeLinks = !includeLinks }
                    RelationToggleChip("含嵌入", includeTransclusions) { includeTransclusions = !includeTransclusions }
                    RelationToggleChip(
                        label = if (isFileTarget) "含文件使用" else "文件使用（仅文件页）",
                        selected = includeImageUsage && isFileTarget,
                        enabled = isFileTarget
                    ) { includeImageUsage = !includeImageUsage }
                    RelationToggleChip("含重定向", includeRedirects) { includeRedirects = !includeRedirects }
                }
            }

            AnimatedContent(
                targetState = Triple(
                    activeTarget.isBlank(),
                    isLoading && items.isEmpty(),
                    errorMsg != null && items.isEmpty()
                ),
                transitionSpec = {
                    if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                    else fadeIn() togetherWith fadeOut()
                },
                label = "whatLinksHereState",
                modifier = Modifier.weight(1f)
            ) { (noTarget, showLoading, showError) ->
                when {
                    noTarget -> {
                        SpecialEmptyStateCard(
                            icon = Icons.Rounded.Hub,
                            title = "输入词条标题开始查询",
                            description = "可查看所有链接至该词条的页面、模板嵌入来源，以及重定向的间接链入关系。",
                            modifier = Modifier.padding(horizontal = hPad)
                        )
                    }

                    showLoading -> {
                        ExpressiveLoadingView(
                            message = "正在检索「$activeTarget」的链入关系…",
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    showError -> {
                        SpecialErrorStateCard(
                            message = errorMsg ?: "无法获取链入页面",
                            onRetry = { refreshNonce++ },
                            modifier = Modifier.padding(horizontal = hPad)
                        )
                    }

                    items.isEmpty() -> {
                        SpecialEmptyStateCard(
                            icon = Icons.Rounded.Link,
                            title = "未找到匹配的链入页面",
                            description = "在当前命名空间与筛选条件下，没有页面链入或嵌入「$activeTarget」。",
                            actionLabel = if (selectedNsId != null || !includeLinks || !includeTransclusions || !includeRedirects) {
                                "重置筛选条件"
                            } else null,
                            onAction = {
                                selectedNsId = null
                                includeLinks = true
                                includeTransclusions = true
                                includeImageUsage = true
                                includeRedirects = true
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
                                key = { _, item -> "wlh_${item.namespace}_${item.title}" }
                            ) { idx, item ->
                                val itemKey = "${item.namespace}:${item.title}"
                                val isExpanded = itemKey in expandedRedirectKeys
                                WhatLinksHereRowCard(
                                    item = item,
                                    index = idx,
                                    count = items.size,
                                    isRedirectExpanded = isExpanded,
                                    onToggleRedirectExpand = {
                                        expandedRedirectKeys = if (isExpanded) {
                                            expandedRedirectKeys - itemKey
                                        } else {
                                            expandedRedirectKeys + itemKey
                                        }
                                    },
                                    onOpenArticle = onOpenArticle,
                                    onPivotWhatLinksHere = { newTarget ->
                                        queryInput = newTarget
                                        activeTarget = newTarget
                                    }
                                )
                            }

                            item(key = "wlh_footer") {
                                SpecialPaginationFooter(
                                    isLoadingMore = isLoadingMore,
                                    hasMore = nextCursor != null,
                                    loadMoreError = loadMoreError,
                                    loadedCount = items.size,
                                    unitLabel = "个链入页面",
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
private fun RelationToggleChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        enabled = enabled,
        onClick = onClick,
        shape = CircleShape,
        label = { Text(label) },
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhatLinksHereRowCard(
    item: WhatLinksHereItem,
    index: Int,
    count: Int,
    isRedirectExpanded: Boolean,
    onToggleRedirectExpand: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onPivotWhatLinksHere: (String) -> Unit
) {
    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenArticle(item.title) }
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (item.namespace != 0) {
                            NamespacePill(item.namespace)
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        item.relations.forEach { rel ->
                            val (bg, fg) = when (rel) {
                                BacklinkRelationKind.LINK ->
                                    MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                                BacklinkRelationKind.EMBED ->
                                    MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                                BacklinkRelationKind.IMAGE_USAGE ->
                                    MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                                BacklinkRelationKind.REDIRECT ->
                                    MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            SpecialTonalBadge(text = rel.label, containerColor = bg, contentColor = fg)
                        }

                        if (item.redirectLinks.isNotEmpty()) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable(onClick = onToggleRedirectExpand)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = if (isRedirectExpanded) "收起间接链入 (${item.redirectLinks.size})"
                                        else "展开间接链入 (${item.redirectLinks.size})",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Icon(
                                        imageVector = if (isRedirectExpanded) Icons.Rounded.ExpandLess
                                        else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                IconButton(
                    onClick = { onPivotWhatLinksHere(item.title) }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Hub,
                        contentDescription = "查看「${item.title}」的链入页面",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            AnimatedVisibility(visible = isRedirectExpanded && item.redirectLinks.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        item.redirectLinks.forEach { child ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 42.dp)
                                    .clickable { onOpenArticle(child.title) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = child.title,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (child.namespace != 0) {
                                    NamespacePill(child.namespace)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
