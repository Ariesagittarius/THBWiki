package cc.thbwiki.reader.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.MemberDirectoryFilter
import cc.thbwiki.reader.data.model.UserGroupTier
import cc.thbwiki.reader.data.model.UserProfileFormatters
import cc.thbwiki.reader.data.model.WikiMemberItem
import cc.thbwiki.reader.data.model.WikiSiteUserStats
import cc.thbwiki.reader.data.model.WikiUserGroupBadge
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.components.safeNormalizedFraction
import cc.thbwiki.reader.ui.components.wikiCollapseTransition
import cc.thbwiki.reader.ui.components.wikiExpandTransition
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

private object MemberDirectorySessionCache {
    var selectedFilter: MemberDirectoryFilter = MemberDirectoryFilter.ACTIVE
    var searchQuery: String = ""
    var members: List<WikiMemberItem> = emptyList()
    var nextContinueFrom: String? = null
    var lastLoadedKey: String? = null
    var siteStats: WikiSiteUserStats? = null
    var scrollIndex: Int = 0
    var scrollOffset: Int = 0
}

/**
 * Pure-native Material 3 Expressive (MD3E) THBWiki member directory & real-time prefix search page:
 * - Collapsing [LargeFlexibleTopAppBar] with live site member counts
 * - Capsule `auprefix` debounced search input
 * - Horizontal [FilterChip] group selector (`活跃` / `管理员` [`sysop|bureaucrat`] / `有编辑` / `机器人` / `全部`)
 * - [WikiSegmentedItemContainer] segmented member rows with [MaterialShapes] identity avatar frames,
 *   `avatar.thbwiki.cc` portraits, authentic THBWiki group badges, and monospace edit-count pills
 * - `aufrom` cursor pagination on bottom scroll, tapping any member navigates directly to [UserProfileScreen]
 */
@Composable
fun MemberDirectoryScreen(
    repository: WikiRepository,
    onBack: () -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onOpenTopUsers: (() -> Unit)? = null,
    onOpenContributionScores: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val adaptive = rememberThbAdaptiveMetrics()
    val reduceMotion = LocalThbReduceMotion.current

    var selectedFilter by remember { mutableStateOf(MemberDirectorySessionCache.selectedFilter) }
    var searchQuery by remember { mutableStateOf(MemberDirectorySessionCache.searchQuery) }
    val searchFieldState = rememberTextFieldState(MemberDirectorySessionCache.searchQuery)
    LaunchedEffect(searchFieldState) {
        snapshotFlow { searchFieldState.text.toString() }.collect { next ->
            if (next != searchQuery) {
                searchQuery = next
            }
        }
    }
    var members by remember { mutableStateOf(MemberDirectorySessionCache.members) }
    var nextContinueFrom by remember { mutableStateOf(MemberDirectorySessionCache.nextContinueFrom) }
    var siteStats by remember { mutableStateOf(MemberDirectorySessionCache.siteStats) }

    var isLoadingInitial by remember {
        mutableStateOf(MemberDirectorySessionCache.members.isEmpty())
    }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var refreshNonce by remember { mutableStateOf(0) }

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = MemberDirectorySessionCache.scrollIndex,
        initialFirstVisibleItemScrollOffset = MemberDirectorySessionCache.scrollOffset
    )
    DisposableEffect(Unit) {
        onDispose {
            MemberDirectorySessionCache.selectedFilter = selectedFilter
            MemberDirectorySessionCache.searchQuery = searchQuery
            MemberDirectorySessionCache.members = members
            MemberDirectorySessionCache.nextContinueFrom = nextContinueFrom
            MemberDirectorySessionCache.siteStats = siteStats
            MemberDirectorySessionCache.scrollIndex = listState.firstVisibleItemIndex
            MemberDirectorySessionCache.scrollOffset = listState.firstVisibleItemScrollOffset
        }
    }

    // Hydrate site-wide member statistics (cached in repository)
    LaunchedEffect(refreshNonce) {
        runCatching {
            repository.fetchSiteUserStats(forceRefresh = refreshNonce > 0)
        }.onSuccess { stats ->
            siteStats = stats
            MemberDirectorySessionCache.siteStats = stats
        }
    }

    // Debounced query / filter loader (`auprefix` + group/activity filter)
    LaunchedEffect(selectedFilter, searchQuery, refreshNonce) {
        val trimmedQuery = searchQuery.trim()
        val requestKey = "${selectedFilter.name}|$trimmedQuery"
        if (refreshNonce == 0 &&
            MemberDirectorySessionCache.lastLoadedKey == requestKey &&
            members.isNotEmpty()
        ) {
            isLoadingInitial = false
            return@LaunchedEffect
        }

        if (trimmedQuery.isNotEmpty() && refreshNonce == 0) {
            delay(300L)
        }

        isLoadingInitial = true
        errorMsg = null
        runCatching {
            repository.fetchMemberDirectory(
                prefix = trimmedQuery,
                filter = selectedFilter,
                continueFrom = null,
                limit = 30
            )
        }.onSuccess { page ->
            members = page.items
            nextContinueFrom = page.nextContinueFrom
            MemberDirectorySessionCache.members = page.items
            MemberDirectorySessionCache.nextContinueFrom = page.nextContinueFrom
            MemberDirectorySessionCache.lastLoadedKey = requestKey
            if (listState.firstVisibleItemIndex > 0) {
                listState.scrollToItem(0, 0)
            }
        }.onFailure { e ->
            errorMsg = NetworkErrorFormatter.format(e, "维基成员目录").toCompactMessage()
        }
        isLoadingInitial = false
    }

    fun loadMore() {
        val token = nextContinueFrom ?: return
        if (isLoadingMore || isLoadingInitial) return
        val activeFilter = selectedFilter
        val activePrefix = searchQuery.trim()
        scope.launch {
            isLoadingMore = true
            runCatching {
                repository.fetchMemberDirectory(
                    prefix = activePrefix,
                    filter = activeFilter,
                    continueFrom = token,
                    limit = 30
                )
            }.onSuccess { page ->
                if (activeFilter == selectedFilter && activePrefix == searchQuery.trim()) {
                    val seenNames = members.mapTo(HashSet()) { it.username }
                    val appended = page.items.filter { it.username !in seenNames }
                    val merged = members + appended
                    members = merged
                    nextContinueFrom = if (page.nextContinueFrom == token) null else page.nextContinueFrom
                    MemberDirectorySessionCache.members = merged
                    MemberDirectorySessionCache.nextContinueFrom = nextContinueFrom
                }
            }
            isLoadingMore = false
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 5
        }
    }
    LaunchedEffect(shouldLoadMore, nextContinueFrom) {
        if (shouldLoadMore && nextContinueFrom != null) {
            loadMore()
        }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val subtitleText = remember(siteStats) {
        val s = siteStats
        if (s != null && (s.activeUsers > 0 || s.adminCount > 0)) {
            buildList {
                if (s.activeUsers > 0) add("活跃 ${UserProfileFormatters.formatEditCount(s.activeUsers)} 人")
                if (s.adminCount > 0) add("管理员 ${UserProfileFormatters.formatEditCount(s.adminCount)} 位")
                if (s.totalUsers > 0) add("共 ${UserProfileFormatters.formatEditCount(s.totalUsers)} 注册")
            }.joinToString(" · ")
        } else {
            "THBWiki 社区编者与维护者名录"
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        text = "维基成员",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                subtitle = {
                    Text(
                        text = subtitleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { refreshNonce += 1 }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "刷新成员列表"
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = adaptive.browseMaxWidth)
                    .fillMaxSize()
            ) {
                // 1. Capsule real-time `auprefix` search bar
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = adaptive.browseHorizontalPadding, vertical = 6.dp)
                        .height(48.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "检索成员",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "按用户名前缀实时检索…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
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
                                    searchQuery = ""
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "清除关键词",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // 2. Horizontal MD3E FilterChip group selector
                LazyRow(
                    contentPadding = PaddingValues(
                        horizontal = adaptive.browseHorizontalPadding,
                        vertical = 6.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(MemberDirectoryFilter.entries, key = { it.name }) { filter ->
                        val selected = selectedFilter == filter
                        FilterChip(
                            selected = selected,
                            onClick = {
                                if (selectedFilter != filter) {
                                    selectedFilter = filter
                                }
                            },
                            label = {
                                Text(
                                    text = filter.label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (selected) Icons.Rounded.Check else filterIconFor(filter),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                labelColor = MaterialTheme.colorScheme.onSurface,
                                iconColor = MaterialTheme.colorScheme.primary,
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = MaterialTheme.colorScheme.outlineVariant
                            )
                        )
                    }
                }

                // 3. Member list / loading / error / empty body
                val memberCacheWindow = remember {
                    LazyLayoutCacheWindow(aheadFraction = 0.55f, behindFraction = 0.3f)
                }
                LazyColumn(
                    state = listState,
                    cacheWindow = memberCacheWindow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = adaptive.browseHorizontalPadding,
                        end = adaptive.browseHorizontalPadding,
                        top = 6.dp,
                        bottom = 28.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                ) {
                    // Compact live community stats overview + restrained leaderboard links
                    item(key = "member_stats_overview") {
                        val stats = siteStats
                        val showLeaderboardPills = searchQuery.isBlank() &&
                            (onOpenTopUsers != null || onOpenContributionScores != null)
                        val showStats = stats != null && searchQuery.isBlank() && (stats.activeUsers > 0 || stats.totalUsers > 0)
                        AnimatedVisibility(
                            visible = showStats || showLeaderboardPills,
                            enter = wikiExpandTransition(),
                            exit = wikiCollapseTransition()
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (showStats) {
                                    MemberStatsSummaryBand(stats = stats!!)
                                }
                                if (showLeaderboardPills) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (onOpenTopUsers != null) {
                                            MemberLeaderboardEntryPill(
                                                label = "用户排行榜",
                                                icon = Icons.Rounded.EmojiEvents,
                                                onClick = onOpenTopUsers,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        if (onOpenContributionScores != null) {
                                            MemberLeaderboardEntryPill(
                                                label = "贡献得分",
                                                icon = Icons.Rounded.Leaderboard,
                                                onClick = onOpenContributionScores,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                            }
                        }
                    }

                    when {
                        isLoadingInitial && members.isEmpty() -> {
                            item(key = "members_loading") {
                                ExpressiveLoadingView(message = "少女祈祷中…")
                            }
                        }

                        errorMsg != null && members.isEmpty() -> {
                            item(key = "members_error") {
                                MemberDirectoryErrorCard(
                                    message = errorMsg ?: "无法加载成员目录",
                                    onRetry = { refreshNonce += 1 }
                                )
                            }
                        }

                        members.isEmpty() -> {
                            item(key = "members_empty") {
                                MemberDirectoryEmptyState(
                                    filter = selectedFilter,
                                    query = searchQuery.trim(),
                                    onSearchInAll = {
                                        selectedFilter = MemberDirectoryFilter.ALL
                                    },
                                    onClearQuery = {
                                        searchFieldState.clearText()
                                        searchQuery = ""
                                    }
                                )
                            }
                        }

                        else -> {
                            itemsIndexed(
                                items = members,
                                key = { idx, m -> "${m.userId}_${m.username}_$idx" }
                            ) { index, member ->
                                MemberSegmentedRow(
                                    member = member,
                                    index = index,
                                    count = members.size,
                                    reduceMotion = reduceMotion,
                                    onClick = { onOpenUserProfile(member.username, member.userId) }
                                )
                            }

                            item(key = "members_footer") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .navigationBarsPadding()
                                        .padding(vertical = 16.dp),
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
                                                    text = "正在载入更多编者…",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        nextContinueFrom != null -> {
                                            TextButton(onClick = { loadMore() }) {
                                                Text("加载更多成员")
                                            }
                                        }
                                        else -> {
                                            Text(
                                                text = "已加载全部 ${members.size} 位「${selectedFilter.label}」成员",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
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

private fun filterIconFor(filter: MemberDirectoryFilter): ImageVector = when (filter) {
    MemberDirectoryFilter.ACTIVE -> Icons.Rounded.Bolt
    MemberDirectoryFilter.ADMIN -> Icons.Rounded.Shield
    MemberDirectoryFilter.WITH_EDITS -> Icons.Rounded.EditNote
    MemberDirectoryFilter.BOT -> Icons.Rounded.SmartToy
    MemberDirectoryFilter.ALL -> Icons.Rounded.Groups
}

@Composable
private fun MemberLeaderboardEntryPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier
            .expressivePressMotion(interaction, pressedScale = 0.98f)
            .clip(RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(28.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun MemberStatsSummaryBand(
    stats: WikiSiteUserStats
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MemberStatChipTile(
            label = "近期活跃",
            value = UserProfileFormatters.formatEditCount(stats.activeUsers),
            emblemShape = MaterialShapes.Flower.toShape(),
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.62f),
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.weight(1f)
        )
        MemberStatChipTile(
            label = "管理团队",
            value = UserProfileFormatters.formatEditCount(stats.adminCount),
            emblemShape = MaterialShapes.Burst.toShape(),
            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.weight(1f)
        )
        MemberStatChipTile(
            label = "注册编者",
            value = UserProfileFormatters.formatEditCount(stats.totalUsers),
            emblemShape = MaterialShapes.Cookie6Sided.toShape(),
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.62f),
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun MemberStatChipTile(
    label: String,
    value: String,
    emblemShape: Shape,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(emblemShape)
                        .background(containerColor)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = ThbCodeFontFamily,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.3).sp
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun memberAvatarShapeFor(member: WikiMemberItem): Shape = when {
    member.isPrivilegedStaff -> MaterialShapes.Flower.toShape()
    member.isBot -> MaterialShapes.Gem.toShape()
    else -> MaterialShapes.Cookie9Sided.toShape()
}

@Composable
private fun MemberSegmentedRow(
    member: WikiMemberItem,
    index: Int,
    count: Int,
    reduceMotion: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val avatarShape = memberAvatarShapeFor(member)
    // Use GPU-accelerated press scale instead of spring-animated padding(1.dp -> 0.dp):
    // underdamped M3E fastSpatialSpec() overshoots below 0.dp on release/scroll-cancel,
    // which crashes Modifier.padding with IllegalArgumentException("Padding must be non-negative").
    val avatarScale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.955f else 1f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "memberAvatarPressScale"
    )

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .expressivePressMotion(interactionSource, pressedScale = 0.988f)
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(),
                    role = Role.Button,
                    onClick = onClick
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Organic MaterialShapes identity avatar backed by avatar.thbwiki.cc
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .graphicsLayer {
                        val s = safeNormalizedFraction(avatarScale, min = 0.85f, max = 1.08f)
                        scaleX = s
                        scaleY = s
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(avatarShape)
                        .background(
                            when {
                                member.isAdmin -> MaterialTheme.colorScheme.primaryContainer
                                member.isBot -> MaterialTheme.colorScheme.tertiaryContainer
                                else -> MaterialTheme.colorScheme.secondaryContainer
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = member.username.take(1).uppercase(),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Black),
                        color = when {
                            member.isAdmin -> MaterialTheme.colorScheme.onPrimaryContainer
                            member.isBot -> MaterialTheme.colorScheme.onTertiaryContainer
                            else -> MaterialTheme.colorScheme.onSecondaryContainer
                        }
                    )
                    if (member.userId > 0) {
                        AsyncImage(
                            model = member.avatarUrl,
                            contentDescription = "${member.username} 的头像",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Subtle organic staff / bot seal at bottom-end corner
                val seal = when {
                    member.isPrivilegedStaff -> Triple(
                        Icons.Rounded.Verified,
                        MaterialTheme.colorScheme.primary,
                        MaterialTheme.colorScheme.onPrimary
                    )
                    member.isBot -> Triple(
                        Icons.Rounded.SmartToy,
                        MaterialTheme.colorScheme.tertiary,
                        MaterialTheme.colorScheme.onTertiary
                    )
                    else -> null
                }
                if (seal != null) {
                    Surface(
                        shape = MaterialShapes.Burst.toShape(),
                        color = seal.second,
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(18.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = seal.first,
                                contentDescription = null,
                                tint = seal.third,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    }
                }
            }

            // Identity name, group badge(s) & registration/activity meta
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = member.username,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    member.badges.take(2).forEach { badge ->
                        MemberCompactRoleBadge(badge = badge)
                    }
                    val metaText = buildString {
                        val recent = member.recentActions
                        if (recent != null && recent > 0) {
                            append("近期 $recent 动")
                        } else if (!member.registrationIso.isNullOrBlank()) {
                            append(UserProfileFormatters.formatRegistrationDate(member.registrationIso))
                        }
                    }
                    if (metaText.isNotBlank()) {
                        Text(
                            text = metaText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Monospace edit-count pill + chevron
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val (pillBg, pillFg) = when {
                    member.editCount >= 1000 ->
                        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                    member.editCount >= 100 ->
                        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                    else ->
                        MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    shape = CircleShape,
                    color = pillBg
                ) {
                    Text(
                        text = "${UserProfileFormatters.formatEditCount(member.editCount)} 编辑",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = ThbCodeFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = pillFg,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun MemberCompactRoleBadge(badge: WikiUserGroupBadge) {
    val (bg, fg) = when (badge.tier) {
        UserGroupTier.ADMIN ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        UserGroupTier.EDITOR ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        UserGroupTier.SPECIAL ->
            MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        UserGroupTier.BOT ->
            MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurface
        UserGroupTier.MEMBER ->
            MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = CircleShape,
        color = bg
    ) {
        Text(
            text = badge.label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (badge.tier == UserGroupTier.ADMIN) FontWeight.Bold else FontWeight.Medium,
                fontSize = 10.5.sp
            ),
            color = fg,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun MemberDirectoryEmptyState(
    filter: MemberDirectoryFilter,
    query: String,
    onSearchInAll: () -> Unit,
    onClearQuery: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = MaterialShapes.Ghostish.toShape(),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.PersonSearch,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Text(
                text = if (query.isNotBlank()) {
                    "在「${filter.label}」中未找到以「$query」开头的成员"
                } else {
                    "当前「${filter.label}」分组暂无成员数据"
                },
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "MediaWiki 用户名检索按前缀匹配（区分首字以外字符），可尝试缩短前缀或切换至「全部」分组。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (query.isNotBlank() && filter != MemberDirectoryFilter.ALL) {
                    FilledTonalButton(onClick = onSearchInAll) {
                        Text("在「全部」中检索")
                    }
                }
                if (query.isNotBlank()) {
                    TextButton(onClick = onClearQuery) {
                        Text("清空搜索")
                    }
                }
            }
        }
    }
}

@Composable
private fun MemberDirectoryErrorCard(
    message: String,
    onRetry: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            FilledTonalButton(onClick = onRetry) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("重新加载")
            }
        }
    }
}
