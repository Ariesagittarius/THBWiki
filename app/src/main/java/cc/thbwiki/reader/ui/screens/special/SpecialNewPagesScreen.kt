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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.UserProfileFormatters
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.SpecialNewPageItem
import cc.thbwiki.reader.data.special.SpecialNewPagesFilter
import cc.thbwiki.reader.data.special.ThbSpecialNamespaces
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.NamespacePill
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import kotlinx.coroutines.launch
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Pure-native MD3E community new-articles timeline for `特殊:最新页面` (`Special:NewPages`).
 *
 * Features verified THBWiki namespace picker chips, exclude-redirects switch (`rcshow=!redirect`),
 * optional creator filter (`rcuser`), layered timeline cards with byte-size capsules, clickable
 * creator chips, East-8 CST timestamps, and initial creation summaries.
 */
@Composable
fun SpecialNewPagesScreen(
    repository: WikiRepository,
    initialNamespaceId: Int? = null,
    initialExcludeRedirects: Boolean = true,
    initialCreator: String = "",
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val isDark = LocalThbDarkTheme.current
    val listState = rememberLazyListState()

    var selectedNsId by rememberSaveable(initialNamespaceId) { mutableStateOf(initialNamespaceId) }
    var excludeRedirects by rememberSaveable(initialExcludeRedirects) { mutableStateOf(initialExcludeRedirects) }
    var showCreatorInput by rememberSaveable(initialCreator) { mutableStateOf(initialCreator.isNotBlank()) }
    var creatorDraft by rememberSaveable(initialCreator) { mutableStateOf(initialCreator.trim()) }
    var committedCreator by rememberSaveable(initialCreator) { mutableStateOf(initialCreator.trim()) }

    var items by remember { mutableStateOf<List<SpecialNewPageItem>>(emptyList()) }
    var nextContinue by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    val activeFilter = remember(selectedNsId, excludeRedirects, committedCreator) {
        SpecialNewPagesFilter(
            namespaceId = selectedNsId,
            excludeRedirects = excludeRedirects,
            creator = committedCreator
        )
    }

    LaunchedEffect(activeFilter, refreshNonce) {
        isLoading = true
        errorMsg = null
        loadMoreError = null
        runCatching {
            repository.specialMediaAndFeed.fetchNewPages(
                filter = activeFilter,
                continueToken = null,
                limit = 35
            )
        }.onSuccess { page ->
            items = page.items
            nextContinue = page.nextContinue
            if (listState.firstVisibleItemIndex > 0) {
                listState.scrollToItem(0, 0)
            }
        }.onFailure { err ->
            errorMsg = NetworkErrorFormatter.format(err, "最新页面动态").toCompactMessage()
        }
        isLoading = false
    }

    fun loadMore() {
        val token = nextContinue ?: return
        if (isLoading || isLoadingMore) return
        val snapFilter = activeFilter
        scope.launch {
            isLoadingMore = true
            loadMoreError = null
            runCatching {
                repository.specialMediaAndFeed.fetchNewPages(
                    filter = snapFilter,
                    continueToken = token,
                    limit = 35
                )
            }.onSuccess { page ->
                if (snapFilter == activeFilter) {
                    val seen = items.mapTo(HashSet()) { "${it.rcId}_${it.pageId}_${it.title}" }
                    val fresh = page.items.filter { "${it.rcId}_${it.pageId}_${it.title}" !in seen }
                    items = items + fresh
                    nextContinue = if (page.nextContinue == token || fresh.isEmpty()) null else page.nextContinue
                }
            }.onFailure { err ->
                loadMoreError = NetworkErrorFormatter.format(err, "更多新建词条").toCompactMessage()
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

    val nsLabel = selectedNsId?.let(ThbSpecialNamespaces::labelForId) ?: "全部命名空间"
    val subtitleText = buildString {
        append(nsLabel)
        if (excludeRedirects) append(" · 已排除重定向")
        if (committedCreator.isNotBlank()) append(" · 创建者：$committedCreator")
        if (items.isNotEmpty()) append(" · ${items.size}${if (nextContinue != null) "+" else ""} 篇")
    }

    SpecialPageScaffold(
        title = "最新页面",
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
                    contentDescription = "刷新最新页面"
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
                    FilterChip(
                        selected = excludeRedirects,
                        onClick = { excludeRedirects = !excludeRedirects },
                        shape = CircleShape,
                        label = { Text("排除重定向") },
                        leadingIcon = if (excludeRedirects) {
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
                        selected = showCreatorInput || committedCreator.isNotBlank(),
                        onClick = {
                            showCreatorInput = !showCreatorInput
                            if (!showCreatorInput && committedCreator.isNotBlank()) {
                                creatorDraft = ""
                                committedCreator = ""
                            }
                        },
                        shape = CircleShape,
                        label = {
                            Text(
                                if (committedCreator.isNotBlank()) "创建者：$committedCreator"
                                else "按创建者筛选"
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (committedCreator.isNotBlank()) Icons.Rounded.Check else Icons.Rounded.FilterList,
                                contentDescription = null,
                                modifier = Modifier.size(FilterChipDefaults.IconSize)
                            )
                        }
                    )
                }

                AnimatedVisibility(visible = showCreatorInput) {
                    SpecialSearchInputBar(
                        value = creatorDraft,
                        onValueChange = { creatorDraft = it },
                        placeholder = "输入创建者用户名（如 Sophon3266）",
                        leadingIcon = Icons.Rounded.Person,
                        submitLabel = "应用",
                        onSubmit = {
                            val clean = creatorDraft.trim()
                            if (clean != committedCreator) committedCreator = clean else refreshNonce++
                        }
                    )
                }
            }

            AnimatedContent(
                targetState = Triple(isLoading && items.isEmpty(), errorMsg != null && items.isEmpty(), items.isEmpty()),
                transitionSpec = {
                    if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                    else fadeIn() togetherWith fadeOut()
                },
                label = "specialNewPagesState",
                modifier = Modifier.weight(1f)
            ) { (showLoading, showError, showEmpty) ->
                when {
                    showLoading -> {
                        ExpressiveLoadingView(
                            message = "正在拉取社区新建词条流…",
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    showError -> {
                        SpecialErrorStateCard(
                            message = errorMsg ?: "无法加载最新页面",
                            onRetry = { refreshNonce++ },
                            modifier = Modifier.padding(horizontal = hPad)
                        )
                    }

                    showEmpty -> {
                        SpecialEmptyStateCard(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "暂无符合条件的新建页面",
                            description = "在当前命名空间与创建者筛选下近期没有新建记录。",
                            actionLabel = if (selectedNsId != null || committedCreator.isNotBlank() || excludeRedirects) {
                                "放宽筛选"
                            } else null,
                            onAction = {
                                selectedNsId = null
                                excludeRedirects = false
                                creatorDraft = ""
                                committedCreator = ""
                                showCreatorInput = false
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
                                key = { idx, item -> "np_${item.rcId}_${item.pageId}_$idx" }
                            ) { idx, item ->
                                NewPageTimelineCard(
                                    item = item,
                                    index = idx,
                                    count = items.size,
                                    isDark = isDark,
                                    onOpenArticle = {
                                        val directUser = if (item.namespace == 2) {
                                            WikiUserIdentity.extractDirectUserPageName(item.title)
                                        } else null
                                        if (directUser != null) {
                                            onOpenUserProfile(directUser, 0)
                                        } else {
                                            onOpenArticle(item.title)
                                        }
                                    },
                                    onOpenUserProfile = {
                                        if (item.user.isNotBlank()) {
                                            onOpenUserProfile(item.user, item.userId)
                                        }
                                    }
                                )
                            }

                            item(key = "np_footer") {
                                SpecialPaginationFooter(
                                    isLoadingMore = isLoadingMore,
                                    hasMore = nextContinue != null,
                                    loadMoreError = loadMoreError,
                                    loadedCount = items.size,
                                    unitLabel = "篇新页面",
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
private fun NewPageTimelineCard(
    item: SpecialNewPageItem,
    index: Int,
    count: Int,
    isDark: Boolean,
    onOpenArticle: () -> Unit,
    onOpenUserProfile: () -> Unit
) {
    val formattedTime = remember(item.timestampIso) {
        WikiRevisionFormatters.formatCstTime(item.timestampIso)
    }
    val sizeText = remember(item.sizeBytes) {
        "+${formatByteSize(item.sizeBytes.coerceAtLeast(0).toLong())}"
    }
    val summaryText = remember(item.comment, item.parsedCommentHtml) {
        val raw = item.comment.ifBlank { WikiRevisionFormatters.extractPlainSummary(item.parsedCommentHtml) }
        val (sec, body) = UserProfileFormatters.parseEditComment(raw)
        buildString {
            if (!sec.isNullOrBlank()) append("「$sec」")
            if (body.isNotBlank()) {
                if (isNotEmpty()) append(" ")
                append(body)
            }
        }
    }
    val (sizeBg, sizeFg) = if (isDark) {
        Color(0xFF163D2B) to Color(0xFF90E6B6)
    } else {
        Color(0xFFDDF6E8) to Color(0xFF0C5633)
    }

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenArticle)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Surface(
                shape = MaterialShapes.Cookie6Sided.toShape(),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "新建页面",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Header row: Namespace + Size capsule + Flags + Time
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (item.namespace != 0) {
                        NamespacePill(item.namespace)
                    } else {
                        SpecialTonalBadge(
                            text = "主词条",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = sizeBg
                    ) {
                        Text(
                            text = sizeText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontFamily = ThbCodeFontFamily
                            ),
                            color = sizeFg,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                        )
                    }
                    if (item.isRedirect) {
                        SpecialTonalBadge(
                            text = "重定向",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                    Spacer(Modifier.weight(1f))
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
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                // Title
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // Creator chip + tags
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (item.user.isNotBlank()) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClick = onOpenUserProfile)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = item.user,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (item.isBot) {
                        SpecialTonalBadge(text = "机器人")
                    }
                    item.tags.take(2).forEach { rawTag ->
                        val label = WikiRevisionFormatters.localizeTag(rawTag)
                        if (label.isNotBlank()) {
                            SpecialTonalBadge(text = label)
                        }
                    }
                }

                // Initial edit summary strip
                if (summaryText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
    }
}
