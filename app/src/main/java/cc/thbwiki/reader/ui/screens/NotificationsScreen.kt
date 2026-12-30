package cc.thbwiki.reader.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.notifications.NotificationDateGroup
import cc.thbwiki.reader.data.notifications.NotificationFormatters
import cc.thbwiki.reader.data.notifications.NotificationItem
import cc.thbwiki.reader.data.notifications.NotificationLink
import cc.thbwiki.reader.data.notifications.NotificationReadFilter
import cc.thbwiki.reader.data.notifications.NotificationSection
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.components.AuthLoginSheet
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.WikiConnectedModeGroup
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.navigation.ExternalBrowserLauncher
import cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter
import cc.thbwiki.reader.ui.navigation.ThbWikiLinkTarget
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cc.thbwiki.reader.ui.viewmodel.NotificationsUiEffect
import cc.thbwiki.reader.ui.viewmodel.NotificationsViewModel
import cc.thbwiki.reader.ui.viewmodel.wikiViewModel

/**
 * Pure-native Material 3 Expressive MediaWiki Echo Notifications screen (`特殊:通知`):
 * - Connected 3-way filter (`全部` / `未读` / `已读`) + Echo section chips (`全部类型` / `提醒` / `消息`)
 * - Date-grouped segmented stacks (`WikiSegmentedItemContainer`) with per-group "标记该组为已读"
 * - Tap-to-open primary & secondary links with silent auto-mark-read and in-app link resolution
 * - Tap unread/read dot to toggle read state with optimistic update, rollback, and Snackbar Undo
 * - Full `notcontinue` pagination, CSRF-retry mutations, and inline `AuthLoginSheet` when signed out.
 */
@Composable
fun NotificationsScreen(
    repository: WikiRepository,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val adaptive = rememberThbAdaptiveMetrics()
    val reduceMotion = LocalThbReduceMotion.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val authState by repository.auth.sessionState.collectAsState()
    val globalUnreadCount by repository.notifications.unreadCount.collectAsState()
    val loggedInUser = (authState as? AuthSessionState.LoggedIn)?.user

    val viewModel: NotificationsViewModel = wikiViewModel { handle ->
        NotificationsViewModel(repository, handle)
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(loggedInUser?.userId) {
        viewModel.syncUser(loggedInUser?.userId)
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is NotificationsUiEffect.ShowSnackbar -> {
                    snackbarHostState.showSnackbar(effect.message)
                }
                is NotificationsUiEffect.ShowUndoReadSnackbar -> {
                    val res = snackbarHostState.showSnackbar(
                        message = effect.message,
                        actionLabel = "撤销",
                        withDismissAction = true,
                        duration = SnackbarDuration.Short
                    )
                    if (res == SnackbarResult.ActionPerformed) {
                        viewModel.undoToggleReadState(
                            targetIds = effect.targetIds,
                            wasMarkedRead = effect.markedRead,
                            previousItems = effect.previousItems,
                            previousUnreadCount = effect.previousUnreadCount
                        )
                    }
                }
            }
        }
    }

    val activeFilter = uiState.activeFilter
    val activeSection = uiState.activeSection
    val items = uiState.items
    val nextContinue = uiState.nextContinue
    val isLoading = uiState.isLoading
    val isLoadingMore = uiState.isLoadingMore
    val isMutating = uiState.isMutating
    val errorMessage = uiState.errorMessage

    var showLoginSheet by remember { mutableStateOf(false) }
    var showMarkAllConfirmDialog by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()

    fun openNotificationUrl(url: String?, fallbackTitle: String? = null) {
        val cleanUrl = url?.trim().orEmpty()
        if (cleanUrl.isNotEmpty()) {
            when (val resolved = ThbWikiLinkRouter.resolveUrl(cleanUrl)) {
                is ThbWikiLinkTarget.Article -> {
                    onOpenArticle(resolved.title)
                    return
                }
                is ThbWikiLinkTarget.UserContributions -> {
                    onOpenUserProfile(resolved.username, 0)
                    return
                }
                is ThbWikiLinkTarget.ExternalSpecialPage -> {
                    // Hand off through openArticle so SpecialPageRouter handles native special pages too
                    onOpenArticle(resolved.title)
                    return
                }
                null -> {
                    ExternalBrowserLauncher.openInExternalBrowser(context, cleanUrl)
                    return
                }
            }
        }
        val title = fallbackTitle?.trim().orEmpty()
        if (title.isNotEmpty()) {
            onOpenArticle(title)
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
    LaunchedEffect(shouldLoadMore, nextContinue) {
        if (shouldLoadMore && nextContinue != null) {
            viewModel.loadMore()
        }
    }

    val dateGroups = remember(items) {
        NotificationFormatters.groupByDate(items)
    }

    val loadedUnreadCount = remember(items) {
        items.count { !it.isRead }
    }

    val subtitleText = when {
        loggedInUser == null -> "登录后查看站点提醒与消息"
        globalUnreadCount > 0 -> "${globalUnreadCount} 条未读 · 已载入 ${items.size} 条"
        items.isNotEmpty() -> "已全部阅读 · 共 ${items.size} 条"
        isLoading -> "正在同步通知…"
        else -> "暂无新通知"
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding()
            )
        },
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        text = "通知",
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
                    if (loggedInUser != null) {
                        val canMarkAll = (globalUnreadCount > 0 || loadedUnreadCount > 0) && !isMutating
                        IconButton(
                            onClick = {
                                if (globalUnreadCount >= 5) {
                                    showMarkAllConfirmDialog = true
                                } else {
                                    viewModel.executeMarkAllRead()
                                }
                            },
                            enabled = canMarkAll
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DoneAll,
                                contentDescription = "全部标为已读"
                            )
                        }
                        IconButton(
                            onClick = { viewModel.loadInitial() },
                            enabled = !isLoading
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "刷新通知"
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        if (loggedInUser == null) {
            NotificationsSignedOutState(
                onLoginClick = { showLoginSheet = true },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = adaptive.browseHorizontalPadding)
            )
        } else {
            val modeOptions = remember(globalUnreadCount) {
                listOf(
                    NotificationReadFilter.ALL.label,
                    if (globalUnreadCount > 0) "未读 ($globalUnreadCount)" else NotificationReadFilter.UNREAD.label,
                    NotificationReadFilter.READ.label
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // Connected 3-way filter control + Echo section chips
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = adaptive.browseHorizontalPadding, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WikiConnectedModeGroup(
                        options = modeOptions,
                        selectedIndex = activeFilter.ordinal,
                        onSelect = { idx ->
                            NotificationReadFilter.entries.getOrNull(idx)?.let { viewModel.selectFilter(it) }
                        },
                        fillWidth = true
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NotificationSection.entries.forEach { sec ->
                            val selected = sec == activeSection
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        viewModel.selectSection(sec)
                                    }
                                },
                                label = { Text(sec.label) },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(FilterChipDefaults.IconSize)
                                        )
                                    }
                                } else {
                                    null
                                }
                            )
                        }
                    }
                }

                AnimatedContent(
                    targetState = Triple(isLoading && items.isEmpty(), errorMessage != null && items.isEmpty(), dateGroups.isEmpty()),
                    transitionSpec = {
                        if (reduceMotion) {
                            fadeIn(snap()) togetherWith fadeOut(snap())
                        } else {
                            fadeIn() togetherWith fadeOut()
                        }
                    },
                    label = "notifications_body_state",
                    modifier = Modifier.weight(1f)
                ) { (showInitialLoading, showError, showEmpty) ->
                    when {
                        showInitialLoading -> {
                            ExpressiveLoadingView(
                                message = "正在加载通知…",
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        showError -> {
                            NotificationsErrorState(
                                message = errorMessage ?: "无法获取通知",
                                onRetry = { viewModel.loadInitial() },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = adaptive.browseHorizontalPadding)
                            )
                        }
                        showEmpty -> {
                            NotificationsEmptyState(
                                filter = activeFilter,
                                section = activeSection,
                                onSwitchToAll = {
                                    viewModel.selectFilter(NotificationReadFilter.ALL)
                                    viewModel.selectSection(NotificationSection.ALL)
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = adaptive.browseHorizontalPadding)
                            )
                        }
                        else -> {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = adaptive.browseHorizontalPadding,
                                    end = adaptive.browseHorizontalPadding,
                                    top = 6.dp,
                                    bottom = 32.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                dateGroups.forEachIndexed { groupIdx, group ->
                                    item(key = "hdr_${group.dateKey}") {
                                        NotificationDateGroupHeader(
                                            group = group,
                                            isFirstGroup = groupIdx == 0,
                                            isMutating = isMutating,
                                            onMarkGroupRead = {
                                                val ids = group.unreadIds
                                                viewModel.toggleReadState(
                                                    targetIds = ids,
                                                    markRead = true,
                                                    snackbarLabel = "已将「${group.displayLabel}」的 ${group.unreadItemCount} 条通知标为已读"
                                                )
                                            }
                                        )
                                    }

                                    itemsIndexed(
                                        items = group.items,
                                        key = { _, item -> "notif_${item.id}" }
                                    ) { index, item ->
                                        NotificationRowCard(
                                            item = item,
                                            index = index,
                                            count = group.items.size,
                                            onCardClick = {
                                                if (!item.isRead) {
                                                    viewModel.toggleReadState(
                                                        targetIds = item.allIds,
                                                        markRead = true,
                                                        snackbarLabel = null,
                                                        allowUndo = false
                                                    )
                                                }
                                                openNotificationUrl(
                                                    url = item.primaryLink?.url,
                                                    fallbackTitle = item.titleFull
                                                )
                                            },
                                            onToggleRead = {
                                                val nextRead = !item.isRead
                                                viewModel.toggleReadState(
                                                    targetIds = item.allIds,
                                                    markRead = nextRead,
                                                    snackbarLabel = if (nextRead) "已标为已读" else "已标为未读"
                                                )
                                            },
                                            onSecondaryLinkClick = { link ->
                                                if (!item.isRead) {
                                                    viewModel.toggleReadState(
                                                        targetIds = item.allIds,
                                                        markRead = true,
                                                        snackbarLabel = null,
                                                        allowUndo = false
                                                    )
                                                }
                                                openNotificationUrl(link.url)
                                            }
                                        )
                                    }
                                }

                                item(key = "notif_footer") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 20.dp)
                                            .navigationBarsPadding(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        when {
                                            isLoadingMore -> {
                                                LoadingIndicator(modifier = Modifier.size(32.dp))
                                            }
                                            nextContinue != null -> {
                                                TextButton(onClick = { viewModel.loadMore() }) {
                                                    Text("加载更多通知")
                                                }
                                            }
                                            else -> {
                                                Text(
                                                    text = "已显示全部通知",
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

    if (showLoginSheet) {
        AuthLoginSheet(
            authRepository = repository.auth,
            contextHint = "登录 THBWiki 账号后即可查看并管理站点通知",
            onLoginSuccess = {
                showLoginSheet = false
                viewModel.loadInitial()
            },
            onDismiss = { showLoginSheet = false }
        )
    }

    if (showMarkAllConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showMarkAllConfirmDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DoneAll,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    text = "全部标为已读？",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Text(
                    text = "将当前 ${if (activeSection == NotificationSection.ALL) "全部" else activeSection.label} 下的未读通知一并标为已读。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        showMarkAllConfirmDialog = false
                        viewModel.executeMarkAllRead()
                    }
                ) {
                    Text("全部已读")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMarkAllConfirmDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun NotificationDateGroupHeader(
    group: NotificationDateGroup,
    isFirstGroup: Boolean,
    isMutating: Boolean,
    onMarkGroupRead: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = if (isFirstGroup) 4.dp else 16.dp,
                bottom = 8.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(MaterialShapes.Sunny.toShape())
                .background(
                    if (group.unreadItemCount > 0) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (group.unreadItemCount > 0) {
                    Icons.Rounded.NotificationsActive
                } else {
                    Icons.Rounded.NotificationsNone
                },
                contentDescription = null,
                tint = if (group.unreadItemCount > 0) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(14.dp)
            )
        }

        Text(
            text = group.displayLabel,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        if (group.unreadItemCount > 0) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(enabled = !isMutating, onClick = onMarkGroupRead)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MarkEmailRead,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "标记该组为已读",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotificationRowCard(
    item: NotificationItem,
    index: Int,
    count: Int,
    onCardClick: () -> Unit,
    onToggleRead: () -> Unit,
    onSecondaryLinkClick: (NotificationLink) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val relativeTime = remember(item.timestampEpochMs) {
        NotificationFormatters.formatRelativeTime(item.timestampEpochMs)
    }
    val visual = resolveNotificationVisual(item)
    val containerColor = if (!item.isRead) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val border = if (!item.isRead) {
        BorderStroke(0.85.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f))
    } else {
        null
    }

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = containerColor,
        border = border,
        modifier = Modifier.expressivePressMotion(interactionSource, pressedScale = 0.99f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(),
                    onClick = onCardClick
                )
                .padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(38.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(visual.containerColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = visual.icon,
                    contentDescription = null,
                    tint = visual.contentColor,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = item.headerPlain,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = if (!item.isRead) FontWeight.SemiBold else FontWeight.Normal,
                        lineHeight = 22.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (item.bodyPlain.isNotBlank()) {
                    Text(
                        text = item.bodyPlain,
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (item.secondaryLinks.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item.secondaryLinks.take(3).forEach { link ->
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onSecondaryLinkClick(link) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = link.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val sectionLabel = if (item.isAlert) "提醒" else "消息"
                    Text(
                        text = sectionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                    )
                    if (item.bundledIds.isNotEmpty()) {
                        Text(
                            text = "· ${item.allIds.size} 条合并",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (relativeTime.isNotBlank()) {
                        Text(
                            text = relativeTime,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                        )
                    }
                }
            }

            // Accessible read/unread toggle dot (36dp touch target)
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(
                        role = Role.Button,
                        onClick = onToggleRead
                    )
                    .semantics {
                        contentDescription = if (!item.isRead) "标记为已读" else "标记为未读"
                    },
                contentAlignment = Alignment.Center
            ) {
                if (!item.isRead) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .border(
                                width = 1.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                shape = CircleShape
                            )
                    )
                }
            }
        }
    }
}

private data class NotificationVisualSpec(
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color
)

@Composable
private fun resolveNotificationVisual(item: NotificationItem): NotificationVisualSpec {
    val key = "${item.iconKey} ${item.type} ${item.category}".lowercase()
    return when {
        "achievement" in key || "badge" in key || "trophy" in key || "成就" in item.headerPlain -> {
            NotificationVisualSpec(
                icon = Icons.Rounded.EmojiEvents,
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
        "thank" in key -> {
            NotificationVisualSpec(
                icon = Icons.Rounded.Favorite,
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
        "mention" in key -> {
            NotificationVisualSpec(
                icon = Icons.Rounded.AlternateEmail,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        "talk" in key || "chat" in key || "flow" in key || "discussion" in key -> {
            NotificationVisualSpec(
                icon = Icons.Rounded.Forum,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        "revert" in key || "rollback" in key -> {
            NotificationVisualSpec(
                icon = Icons.Rounded.History,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
        }
        "rights" in key || "user-rights" in key -> {
            NotificationVisualSpec(
                icon = Icons.Rounded.VerifiedUser,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
        "welcome" in key || "milestone" in key || "edit" in key -> {
            NotificationVisualSpec(
                icon = Icons.Rounded.Edit,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
        else -> {
            NotificationVisualSpec(
                icon = if (item.isAlert) Icons.Rounded.Notifications else Icons.Rounded.AutoAwesome,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun NotificationsSignedOutState(
    onLoginClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(top = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(MaterialShapes.Cookie6Sided.toShape())
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(34.dp)
            )
        }
        Text(
            text = "登录后查看站点通知",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "成就解锁、编辑里程碑、讨论回复、@提及与编辑感谢都会集中显示在这里。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 320.dp)
        )
        Spacer(Modifier.height(4.dp))
        FilledTonalButton(onClick = onLoginClick) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Login,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text("登录 THBWiki 账号")
        }
    }
}

@Composable
private fun NotificationsEmptyState(
    filter: NotificationReadFilter,
    section: NotificationSection,
    onSwitchToAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isFiltered = filter != NotificationReadFilter.ALL || section != NotificationSection.ALL
    Column(
        modifier = modifier.padding(top = 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(MaterialShapes.SoftBurst.toShape())
                .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (filter == NotificationReadFilter.UNREAD) {
                    Icons.Rounded.DoneAll
                } else {
                    Icons.Rounded.NotificationsNone
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(30.dp)
            )
        }
        Text(
            text = when (filter) {
                NotificationReadFilter.UNREAD -> "所有通知都已读完"
                NotificationReadFilter.READ -> "暂无已读通知"
                NotificationReadFilter.ALL -> "还没有收到任何通知"
            },
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        if (isFiltered) {
            TextButton(onClick = onSwitchToAll) {
                Text("查看全部通知")
            }
        }
    }
}

@Composable
private fun NotificationsErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(top = 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(40.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 320.dp)
        )
        FilledTonalButton(onClick = onRetry) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text("重试")
        }
    }
}
