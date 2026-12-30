package cc.thbwiki.reader.ui.screens.special

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.SpecialLogFilter
import cc.thbwiki.reader.data.special.SpecialLogItem
import cc.thbwiki.reader.data.special.WikiLogTypeFilter
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.NamespacePill
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Pure-native MD3E screen for `特殊:日志` (`Special:Log` / `Special:Logs`).
 *
 * Features:
 * - Horizontal scrollable log-type filter chips verified against THBWiki (`upload`, `create`,
 *   `delete`, `move`, `protect`, `block`, `rights`, `newusers`, `patrol`, `comments`, `maptable`…)
 * - Expandable Performer (`leuser`) & Target Page (`letitle`) filter drawer with active count badge
 * - Color-coded semantic timeline cards with formatted Chinese action summaries, clickable
 *   performer chips, target articles, and move destinations
 */
@Composable
fun SpecialLogScreen(
    repository: WikiRepository,
    initialLogType: String = "",
    initialUser: String = "",
    initialTargetPage: String = "",
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()

    var selectedType by rememberSaveable(initialLogType) {
        mutableStateOf(WikiLogTypeFilter.normalizeType(initialLogType))
    }
    var userDraft by rememberSaveable(initialUser) { mutableStateOf(initialUser.trim()) }
    var targetDraft by rememberSaveable(initialTargetPage) { mutableStateOf(initialTargetPage.trim()) }
    var committedUser by rememberSaveable(initialUser) { mutableStateOf(initialUser.trim()) }
    var committedTarget by rememberSaveable(initialTargetPage) { mutableStateOf(initialTargetPage.trim()) }
    var showAdvancedFilters by rememberSaveable {
        mutableStateOf(initialUser.isNotBlank() || initialTargetPage.isNotBlank())
    }

    var items by remember { mutableStateOf<List<SpecialLogItem>>(emptyList()) }
    var nextContinue by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    val activeFilter = remember(selectedType, committedUser, committedTarget) {
        SpecialLogFilter(
            type = selectedType,
            user = committedUser,
            title = committedTarget
        )
    }

    LaunchedEffect(activeFilter, refreshNonce) {
        isLoading = true
        errorMsg = null
        loadMoreError = null
        runCatching {
            repository.specialLogs.fetchLogs(filter = activeFilter, continueToken = null)
        }.onSuccess { page ->
            items = page.items
            nextContinue = page.nextContinue
            if (listState.firstVisibleItemIndex > 0) {
                listState.scrollToItem(0, 0)
            }
        }.onFailure { err ->
            errorMsg = NetworkErrorFormatter.format(err, "全站日志").toCompactMessage()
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
                repository.specialLogs.fetchLogs(filter = snapFilter, continueToken = token)
            }.onSuccess { page ->
                if (snapFilter == activeFilter) {
                    val seen = items.mapTo(HashSet()) { it.logId }
                    val fresh = page.items.filter { it.logId !in seen }
                    items = items + fresh
                    nextContinue = if (page.nextContinue == token || fresh.isEmpty()) null else page.nextContinue
                }
            }.onFailure { err ->
                loadMoreError = NetworkErrorFormatter.format(err, "更多日志").toCompactMessage()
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

    val typeLabel = if (selectedType.isBlank()) "全部日志" else WikiLogTypeFilter.labelForType(selectedType)
    val subtitleText = buildString {
        append(typeLabel)
        if (committedUser.isNotBlank()) append(" · 执行者：$committedUser")
        if (committedTarget.isNotBlank()) append(" · 页面：$committedTarget")
        if (items.isNotEmpty()) append(" · ${items.size}${if (nextContinue != null) "+" else ""} 条")
    }

    SpecialPageScaffold(
        title = "全站日志",
        subtitle = subtitleText,
        onBack = onBack,
        modifier = modifier,
        actions = {
            IconButton(onClick = { showAdvancedFilters = !showAdvancedFilters }) {
                BadgedBox(
                    badge = {
                        if (activeFilter.activeFilterCount > 0) {
                            Badge { Text(activeFilter.activeFilterCount.toString()) }
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FilterList,
                        contentDescription = "按执行者或目标页面筛选"
                    )
                }
            }
            IconButton(
                onClick = { refreshNonce++ },
                enabled = !isLoading
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "刷新日志"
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
            // Log type chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = hPad, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WikiLogTypeFilter.entries.forEach { preset ->
                    val selected = selectedType == preset.apiType
                    FilterChip(
                        selected = selected,
                        onClick = { selectedType = preset.apiType },
                        shape = CircleShape,
                        label = { Text(preset.label) },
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

            // Expandable user / target page filter drawer
            AnimatedVisibility(visible = showAdvancedFilters) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = hPad, vertical = 4.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = userDraft,
                            onValueChange = { userDraft = it },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            label = { Text("执行者用户名 (leuser)") },
                            placeholder = { Text("例如 VincentDirac") },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = targetDraft,
                            onValueChange = { targetDraft = it },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            label = { Text("目标页面标题 (letitle)") },
                            placeholder = { Text("例如 博丽灵梦 或 用户:示例") },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    userDraft = ""
                                    targetDraft = ""
                                    committedUser = ""
                                    committedTarget = ""
                                    keyboard?.hide()
                                },
                                shape = CircleShape,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("重置")
                            }
                            Button(
                                onClick = {
                                    committedUser = userDraft.trim()
                                    committedTarget = targetDraft.trim()
                                    keyboard?.hide()
                                    showAdvancedFilters = false
                                },
                                shape = CircleShape,
                                modifier = Modifier.weight(1.3f)
                            ) {
                                Text("应用筛选", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = Triple(isLoading && items.isEmpty(), errorMsg != null && items.isEmpty(), items.isEmpty()),
                transitionSpec = {
                    if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                    else fadeIn() togetherWith fadeOut()
                },
                label = "specialLogState",
                modifier = Modifier.weight(1f)
            ) { (showLoading, showError, showEmpty) ->
                when {
                    showLoading -> {
                        ExpressiveLoadingView(
                            message = "正在拉取站点操作日志…",
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    showError -> {
                        SpecialErrorStateCard(
                            message = errorMsg ?: "无法获取站点日志",
                            onRetry = { refreshNonce++ },
                            modifier = Modifier.padding(horizontal = hPad)
                        )
                    }

                    showEmpty -> {
                        SpecialEmptyStateCard(
                            icon = Icons.Rounded.History,
                            title = "未找到匹配的日志条目",
                            description = "在当前日志类型与筛选条件下暂无公开记录。",
                            actionLabel = if (selectedType.isNotBlank() || committedUser.isNotBlank() || committedTarget.isNotBlank()) {
                                "查看全部日志"
                            } else null,
                            onAction = {
                                selectedType = ""
                                userDraft = ""
                                targetDraft = ""
                                committedUser = ""
                                committedTarget = ""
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
                                key = { _, item -> "log_${item.logId}" }
                            ) { idx, item ->
                                LogEventRowCard(
                                    item = item,
                                    index = idx,
                                    count = items.size,
                                    onOpenArticle = onOpenArticle,
                                    onOpenUserProfile = onOpenUserProfile
                                )
                            }

                            item(key = "log_footer") {
                                SpecialPaginationFooter(
                                    isLoadingMore = isLoadingMore,
                                    hasMore = nextContinue != null,
                                    loadMoreError = loadMoreError,
                                    loadedCount = items.size,
                                    unitLabel = "条日志",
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

private data class LogVisualTone(
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color
)

@Composable
private fun logToneForType(type: String): LogVisualTone {
    val cs = MaterialTheme.colorScheme
    return when (type.trim().lowercase(Locale.ROOT)) {
        "upload" -> LogVisualTone(Icons.Rounded.CloudUpload, cs.primaryContainer, cs.onPrimaryContainer)
        "create" -> LogVisualTone(Icons.Rounded.AddCircleOutline, cs.primaryContainer, cs.onPrimaryContainer)
        "delete" -> LogVisualTone(Icons.Rounded.DeleteOutline, cs.errorContainer, cs.onErrorContainer)
        "move" -> LogVisualTone(Icons.AutoMirrored.Rounded.DriveFileMove, cs.secondaryContainer, cs.onSecondaryContainer)
        "protect" -> LogVisualTone(Icons.Rounded.Shield, cs.tertiaryContainer, cs.onTertiaryContainer)
        "block" -> LogVisualTone(Icons.Rounded.Block, cs.errorContainer, cs.onErrorContainer)
        "rights" -> LogVisualTone(Icons.Rounded.AdminPanelSettings, cs.tertiaryContainer, cs.onTertiaryContainer)
        "newusers" -> LogVisualTone(Icons.Rounded.PersonAdd, cs.secondaryContainer, cs.onSecondaryContainer)
        "patrol" -> LogVisualTone(Icons.Rounded.VerifiedUser, cs.secondaryContainer, cs.onSecondaryContainer)
        "comments" -> LogVisualTone(Icons.Rounded.Forum, cs.surfaceContainerHighest, cs.onSurfaceVariant)
        else -> LogVisualTone(Icons.Rounded.History, cs.surfaceContainerHigh, cs.onSurfaceVariant)
    }
}

@Composable
private fun LogEventRowCard(
    item: SpecialLogItem,
    index: Int,
    count: Int,
    onOpenArticle: (String) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit
) {
    val tone = logToneForType(item.type)
    val typeLabel = remember(item.type) { WikiLogTypeFilter.labelForType(item.type) }
    val formattedTime = remember(item.timestampIso) {
        WikiRevisionFormatters.formatCstTime(item.timestampIso)
    }
    val targetUserIfUserPage = remember(item.title, item.namespace) {
        if (item.namespace == 2) WikiUserIdentity.extractDirectUserPageName(item.title) else null
    }

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = item.title.isNotBlank()) {
                    if (targetUserIfUserPage != null) {
                        onOpenUserProfile(targetUserIfUserPage, 0)
                    } else {
                        onOpenArticle(item.title)
                    }
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Surface(
                shape = MaterialShapes.Cookie6Sided.toShape(),
                color = tone.containerColor,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = tone.icon,
                        contentDescription = typeLabel,
                        tint = tone.contentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Header: Type pill + Timestamp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    SpecialTonalBadge(
                        text = typeLabel,
                        containerColor = tone.containerColor,
                        contentColor = tone.contentColor
                    )
                    if (item.namespace != 0 && item.namespace != 2) {
                        NamespacePill(item.namespace)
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

                // Target title
                if (item.title.isNotBlank()) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Action summary
                if (item.actionSummary.isNotBlank()) {
                    Text(
                        text = item.actionSummary,
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Move destination shortcut pill
                if (!item.moveTargetTitle.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button) {
                                onOpenArticle(item.moveTargetTitle)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = item.moveTargetTitle,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Performer chip
                if (item.user.isNotBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                onOpenUserProfile(item.user, item.userId)
                            }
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
                } else if (item.isUserHidden) {
                    Text(
                        text = "执行者已隐藏",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    )
                }

                // Comment strip
                if (item.comment.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = item.comment,
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
    }
}
