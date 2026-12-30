package cc.thbwiki.reader.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.SitewideFlowThreadComment
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.screens.special.SpecialEmptyStateCard
import cc.thbwiki.reader.ui.screens.special.SpecialErrorStateCard
import cc.thbwiki.reader.ui.screens.special.SpecialPageScaffold
import cc.thbwiki.reader.ui.screens.special.SpecialQuickBackToTopFab
import cc.thbwiki.reader.ui.screens.special.SpecialSearchInputBar
import cc.thbwiki.reader.ui.screens.special.SpecialTonalBadge
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class SitewideCommentFilter(val label: String) {
    ALL("全部"),
    ROOT_ONLY("主评"),
    REPLY_ONLY("回复")
}

/**
 * Pure-native MD3E sitewide gadget displaying real-time FlowThread comments across all THBWiki pages
 * (`action=flowthread&type=listall&limit=20&offset=...&formatversion=2`).
 */
@Composable
fun SitewideCommentsScreen(
    repository: WikiRepository,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val listState = rememberLazyListState()

    var items by remember { mutableStateOf<List<SitewideFlowThreadComment>>(emptyList()) }
    var hasMore by remember { mutableStateOf(false) }
    var nextOffset by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var filterName by rememberSaveable { mutableStateOf(SitewideCommentFilter.ALL.name) }
    val activeFilter = remember(filterName) {
        SitewideCommentFilter.entries.firstOrNull { it.name == filterName } ?: SitewideCommentFilter.ALL
    }

    LaunchedEffect(refreshNonce) {
        isLoading = true
        errorMsg = null
        loadMoreError = null
        runCatching {
            repository.loadSitewideComments(limit = 20, offset = 0, forceRefresh = true)
        }.onSuccess { page ->
            items = page.posts.distinctBy { it.id }
            hasMore = page.hasMore
            nextOffset = page.nextOffset
        }.onFailure { err ->
            errorMsg = NetworkErrorFormatter.format(err, "全站评论").toCompactMessage()
        }
        isLoading = false
    }

    fun loadMore() {
        if (isLoading || isLoadingMore || !hasMore) return
        scope.launch {
            isLoadingMore = true
            loadMoreError = null
            runCatching {
                repository.loadSitewideComments(limit = 20, offset = nextOffset, forceRefresh = true)
            }.onSuccess { page ->
                val seen = HashSet<String>(items.size + page.posts.size)
                val merged = ArrayList<SitewideFlowThreadComment>(items.size + page.posts.size)
                items.forEach { if (seen.add(it.id)) merged += it }
                page.posts.forEach { if (seen.add(it.id)) merged += it }
                items = merged
                hasMore = page.hasMore
                nextOffset = page.nextOffset
            }.onFailure { err ->
                loadMoreError = NetworkErrorFormatter.format(err, "更多评论").toCompactMessage()
            }
            isLoadingMore = false
        }
    }

    val filteredItems = remember(items, searchQuery, activeFilter) {
        val needle = searchQuery.trim().lowercase(Locale.ROOT)
        items.filter { comment ->
            val matchesFilter = when (activeFilter) {
                SitewideCommentFilter.ALL -> true
                SitewideCommentFilter.ROOT_ONLY -> !comment.isReply
                SitewideCommentFilter.REPLY_ONLY -> comment.isReply
            }
            if (!matchesFilter) return@filter false
            if (needle.isEmpty()) return@filter true
            comment.pageTitle.lowercase(Locale.ROOT).contains(needle) ||
                comment.username.lowercase(Locale.ROOT).contains(needle) ||
                comment.text.lowercase(Locale.ROOT).contains(needle)
        }
    }

    val shouldTriggerAutoLoad by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 4
        }
    }

    LaunchedEffect(shouldTriggerAutoLoad, hasMore, isLoading, isLoadingMore) {
        if (shouldTriggerAutoLoad && hasMore && !isLoading && !isLoadingMore) {
            loadMore()
        }
    }

    val showBackToTop by remember {
        computedStateOf { listState.firstVisibleItemIndex >= 6 }
    }

    val subtitleText = when {
        isLoading && items.isEmpty() -> "加载中…"
        searchQuery.isNotBlank() || activeFilter != SitewideCommentFilter.ALL ->
            "筛选 ${filteredItems.size} / ${items.size} 条"
        else -> "站内小工具 · 实时 ${items.size} 条"
    }

    SpecialPageScaffold(
        title = "全站实时评论",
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
                    contentDescription = "刷新"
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
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "筛选词条、用户或评论内容",
                    leadingIcon = Icons.Rounded.Forum,
                    onSubmit = {}
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SitewideCommentFilter.entries.forEach { filter ->
                        val selected = activeFilter == filter
                        FilterChip(
                            selected = selected,
                            onClick = { filterName = filter.name },
                            shape = CircleShape,
                            label = { Text(filter.label) },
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

            val uiStateKey = when {
                isLoading && items.isEmpty() -> 0
                errorMsg != null && items.isEmpty() -> 1
                filteredItems.isEmpty() -> 2
                else -> 3
            }

            AnimatedContent(
                targetState = uiStateKey,
                transitionSpec = {
                    if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                    else fadeIn() togetherWith fadeOut()
                },
                label = "sitewideCommentsState",
                modifier = Modifier.weight(1f)
            ) { state ->
                when (state) {
                    0 -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    1 -> {
                        SpecialErrorStateCard(
                            message = errorMsg ?: "无法加载全站评论",
                            onRetry = { refreshNonce++ },
                            modifier = Modifier.padding(horizontal = hPad, vertical = 12.dp)
                        )
                    }
                    2 -> {
                        SpecialEmptyStateCard(
                            icon = Icons.Rounded.Forum,
                            title = if (items.isEmpty()) "暂无评论" else "无匹配评论",
                            description = if (items.isEmpty()) {
                                "稍后刷新以获取最新全站评论。"
                            } else {
                                "调整关键词或切换筛选条件。"
                            },
                            actionLabel = if (items.isEmpty()) "刷新" else "重置",
                            onAction = {
                                if (items.isEmpty()) {
                                    refreshNonce++
                                } else {
                                    searchQuery = ""
                                    filterName = SitewideCommentFilter.ALL.name
                                }
                            },
                            modifier = Modifier.padding(horizontal = hPad, vertical = 12.dp)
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
                                bottom = 32.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                        ) {
                            itemsIndexed(
                                items = filteredItems,
                                key = { _, comment -> "sw_comment_${comment.id}" }
                            ) { idx, comment ->
                                SitewideCommentCard(
                                    comment = comment,
                                    index = idx,
                                    count = filteredItems.size,
                                    onOpenArticle = onOpenArticle,
                                    onOpenUserProfile = onOpenUserProfile
                                )
                            }

                            item(key = "sw_comments_footer") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    when {
                                        isLoadingMore -> {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(24.dp),
                                                strokeWidth = 2.5.dp
                                            )
                                        }
                                        loadMoreError != null -> {
                                            FilledTonalButton(onClick = { loadMore() }) {
                                                Text("加载失败，点击重试")
                                            }
                                        }
                                        hasMore -> {
                                            FilledTonalButton(onClick = { loadMore() }) {
                                                Text("加载更多")
                                            }
                                        }
                                        else -> {
                                            Text(
                                                text = "已加载全部评论",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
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

@Composable
private fun SitewideCommentCard(
    comment: SitewideFlowThreadComment,
    index: Int,
    count: Int,
    onOpenArticle: (String) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit
) {
    val isGuest = remember(comment.userId, comment.username) {
        comment.userId <= 0 || WikiUserIdentity.isAnonymousPlaceholder(comment.username)
    }
    var expanded by remember(comment.id) { mutableStateOf(false) }
    val timeLabel = remember(comment.timestamp) { formatSitewideCommentTime(comment.timestamp) }

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AsyncImage(
                    model = comment.avatarUrl,
                    contentDescription = comment.username,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .then(
                            if (!isGuest) {
                                Modifier.clickable { onOpenUserProfile(comment.username, comment.userId) }
                            } else {
                                Modifier
                            }
                        )
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = comment.username,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (isGuest) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .then(
                                    if (!isGuest) {
                                        Modifier.clickable { onOpenUserProfile(comment.username, comment.userId) }
                                    } else {
                                        Modifier
                                    }
                                )
                        )
                        if (comment.isReply) {
                            SpecialTonalBadge(
                                text = "回复",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f),
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                    if (timeLabel.isNotBlank()) {
                        Text(
                            text = timeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (comment.likeCount > 0) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ThumbUp,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = comment.likeCount.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                    }
                }
            }

            Text(
                text = comment.text,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (expanded) Int.MAX_VALUE else 6,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
            )

            if (comment.pageTitle.isNotBlank()) {
                Surface(
                    onClick = { onOpenArticle(comment.pageTitle) },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                    border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = if (comment.isReply) {
                                Icons.AutoMirrored.Rounded.Reply
                            } else {
                                Icons.AutoMirrored.Rounded.Article
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = comment.pageTitle,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun formatSitewideCommentTime(epochSeconds: Long): String {
    if (epochSeconds <= 0L) return ""
    val nowSec = System.currentTimeMillis() / 1000L
    val diff = nowSec - epochSeconds
    return when {
        diff in 0 until 60 -> "刚刚"
        diff in 60 until 3600 -> "${diff / 60} 分钟前"
        diff in 3600 until 86400 -> "${diff / 3600} 小时前"
        diff in 86400 until 7 * 86400 -> "${diff / 86400} 天前"
        else -> {
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            sdf.format(Date(epochSeconds * 1000L))
        }
    }
}
