package cc.thbwiki.reader.ui.screens.special

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.RecentChangeEntry
import cc.thbwiki.reader.data.model.RevisionDiffTarget
import cc.thbwiki.reader.data.model.UserProfileFormatters
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.RecentChangesLinkedFilter
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.NamespacePill
import cc.thbwiki.reader.ui.components.RevisionDiffBottomSheet
import cc.thbwiki.reader.ui.components.WikiConnectedModeGroup
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import kotlinx.coroutines.launch
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Pure-native MD3E screen for `特殊:链出更改` (`Special:RecentChangesLinked`).
 *
 * Reuses the calm timeline visual language of `RecentChangesScreen` with:
 * - Compact target article input bar + connected `追踪链出 / 追踪链入` direction toggle
 * - Single-row namespace, days (`1/3/7/14/30 天`), minor-edit & bot filters
 * - Segmented edit timeline with byte-delta badges, clickable editor pills, and inline Diff inspection
 */
@Composable
fun SpecialRecentChangesLinkedScreen(
    repository: WikiRepository,
    initialTargetTitle: String = "",
    initialShowLinkedTo: Boolean = false,
    initialNamespaceId: Int? = null,
    initialDays: Int = 7,
    initialHideMinor: Boolean = false,
    initialHideBots: Boolean = true,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onPreviewRevision: (ArticleRevisionSnapshot) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val isDark = LocalThbDarkTheme.current
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }

    var queryInput by rememberSaveable(initialTargetTitle) { mutableStateOf(initialTargetTitle.trim()) }
    var activeTarget by rememberSaveable(initialTargetTitle) { mutableStateOf(initialTargetTitle.trim()) }
    var showLinkedTo by rememberSaveable(initialShowLinkedTo) { mutableStateOf(initialShowLinkedTo) }
    var selectedNsId by rememberSaveable(initialNamespaceId) { mutableStateOf(initialNamespaceId) }
    var selectedDays by rememberSaveable(initialDays) {
        mutableIntStateOf(initialDays.coerceIn(1, 30))
    }
    var hideMinor by rememberSaveable(initialHideMinor) { mutableStateOf(initialHideMinor) }
    var hideBots by rememberSaveable(initialHideBots) { mutableStateOf(initialHideBots) }

    var entries by remember { mutableStateOf<List<RecentChangeEntry>>(emptyList()) }
    var targetMissing by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(activeTarget.isNotBlank()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var daysMenuExpanded by remember { mutableStateOf(false) }
    var activeDiffTarget by remember { mutableStateOf<RevisionDiffTarget?>(null) }

    val filter = remember(activeTarget, showLinkedTo, selectedNsId, selectedDays, hideMinor, hideBots) {
        RecentChangesLinkedFilter(
            targetTitle = activeTarget,
            showLinkedTo = showLinkedTo,
            namespaceId = selectedNsId,
            days = selectedDays,
            hideMinor = hideMinor,
            hideBots = hideBots,
            limit = 50
        )
    }

    LaunchedEffect(filter, refreshNonce) {
        if (filter.targetTitle.isBlank()) {
            entries = emptyList()
            targetMissing = false
            errorMsg = null
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        errorMsg = null
        targetMissing = false
        runCatching {
            repository.specialRecentChangesLinked.fetchLinkedChanges(filter)
        }.onSuccess { result ->
            entries = result.entries
            targetMissing = result.targetMissing
            if (listState.firstVisibleItemIndex > 0) {
                listState.scrollToItem(0, 0)
            }
        }.onFailure { err ->
            errorMsg = NetworkErrorFormatter.format(err, "链出更改").toCompactMessage()
        }
        isLoading = false
    }

    val showBackToTop by remember {
        computedStateOf { listState.firstVisibleItemIndex >= 6 }
    }

    val subtitleText = when {
        activeTarget.isBlank() -> "相关页面动态"
        isLoading && entries.isEmpty() -> "加载中…"
        else -> buildList {
            add(activeTarget)
            add(if (showLinkedTo) "链入" else "链出")
            add("近 ${filter.effectiveDays} 天")
            if (entries.isNotEmpty()) add("${entries.size} 条")
        }.joinToString(" · ")
    }

    SpecialPageScaffold(
        title = "链出更改",
        subtitle = subtitleText,
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
        actions = {
            if (activeTarget.isNotBlank()) {
                IconButton(
                    onClick = { refreshNonce++ },
                    enabled = !isLoading
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "刷新链出更改"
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = hPad, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpecialSearchInputBar(
                    value = queryInput,
                    onValueChange = { queryInput = it },
                    placeholder = "输入词条名",
                    leadingIcon = Icons.Rounded.SwapHoriz,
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

                WikiConnectedModeGroup(
                    options = listOf("链出", "链入"),
                    selectedIndex = if (showLinkedTo) 1 else 0,
                    onSelect = { idx ->
                        val nextLinkedTo = idx == 1
                        if (showLinkedTo != nextLinkedTo) {
                            showLinkedTo = nextLinkedTo
                        }
                    },
                    compact = true,
                    fillWidth = true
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
                    Box {
                        AssistChip(
                            onClick = { daysMenuExpanded = true },
                            shape = CircleShape,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("近 ${filter.effectiveDays} 天") }
                        )
                        DropdownMenu(
                            expanded = daysMenuExpanded,
                            onDismissRequest = { daysMenuExpanded = false },
                            shape = RoundedCornerShape(18.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            RecentChangesLinkedFilter.DAY_OPTIONS.forEach { daysOpt ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "近 $daysOpt 天",
                                            fontWeight = if (daysOpt == selectedDays) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    trailingIcon = if (daysOpt == selectedDays) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                    } else null,
                                    onClick = {
                                        daysMenuExpanded = false
                                        selectedDays = daysOpt
                                    }
                                )
                            }
                        }
                    }

                    FilterChip(
                        selected = hideMinor,
                        onClick = { hideMinor = !hideMinor },
                        shape = CircleShape,
                        label = { Text("隐藏小编辑") },
                        leadingIcon = {
                            Icon(
                                imageVector = if (hideMinor) Icons.Rounded.Check else Icons.Rounded.FilterList,
                                contentDescription = null,
                                modifier = Modifier.size(FilterChipDefaults.IconSize)
                            )
                        }
                    )

                    FilterChip(
                        selected = hideBots,
                        onClick = { hideBots = !hideBots },
                        shape = CircleShape,
                        label = { Text("过滤机器人") },
                        leadingIcon = {
                            Icon(
                                imageVector = if (hideBots) Icons.Rounded.Check else Icons.Rounded.SmartToy,
                                contentDescription = null,
                                modifier = Modifier.size(FilterChipDefaults.IconSize)
                            )
                        }
                    )
                }
            }

            val phase = when {
                activeTarget.isBlank() -> 0
                isLoading && entries.isEmpty() -> 1
                errorMsg != null && entries.isEmpty() -> 2
                targetMissing -> 3
                entries.isEmpty() -> 4
                else -> 5
            }

            AnimatedContent(
                targetState = phase,
                transitionSpec = {
                    if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                    else fadeIn() togetherWith fadeOut()
                },
                label = "recentChangesLinkedState",
                modifier = Modifier.weight(1f)
            ) { currentPhase ->
                when (currentPhase) {
                    0 -> SpecialEmptyStateCard(
                        icon = Icons.Rounded.SwapHoriz,
                        title = "输入词条名",
                        description = "查看链出或链入页面的近期编辑",
                        modifier = Modifier.padding(horizontal = hPad)
                    )

                    1 -> ExpressiveLoadingView(
                        message = "加载中…",
                        modifier = Modifier.fillMaxSize()
                    )

                    2 -> SpecialErrorStateCard(
                        message = errorMsg ?: "加载失败",
                        onRetry = { refreshNonce++ },
                        modifier = Modifier.padding(horizontal = hPad)
                    )

                    3 -> SpecialEmptyStateCard(
                        icon = Icons.Rounded.Link,
                        title = "词条不存在",
                        description = "未找到「$activeTarget」",
                        modifier = Modifier.padding(horizontal = hPad)
                    )

                    4 -> SpecialEmptyStateCard(
                        icon = Icons.Rounded.History,
                        title = "暂无更改",
                        description = "近 ${filter.effectiveDays} 天无相关记录",
                        actionLabel = if (filter.effectiveDays < 30) "查近 30 天" else "重置筛选",
                        onAction = {
                            if (filter.effectiveDays < 30) {
                                selectedDays = 30
                            } else {
                                selectedNsId = null
                                hideMinor = false
                                hideBots = false
                            }
                        },
                        modifier = Modifier.padding(horizontal = hPad)
                    )

                    else -> LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding(),
                        contentPadding = PaddingValues(
                            start = hPad,
                            end = hPad,
                            top = 6.dp,
                            bottom = 32.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                    ) {
                        itemsIndexed(
                            items = entries,
                            key = { idx, item -> "rcl_${item.revId}_${item.title}_$idx" }
                        ) { index, entry ->
                            LinkedChangeTimelineRow(
                                entry = entry,
                                index = index,
                                count = entries.size,
                                isDark = isDark,
                                onOpenDiffOrArticle = {
                                    if (entry.hasRevisionDiff) {
                                        activeDiffTarget = entry.toDiffTarget()
                                    } else {
                                        val directUser = WikiUserIdentity.extractDirectUserPageName(entry.title)
                                        if (directUser != null) {
                                            onOpenUserProfile(directUser, entry.userId)
                                        } else {
                                            onOpenArticle(entry.title)
                                        }
                                    }
                                },
                                onOpenArticleDirect = { onOpenArticle(entry.title) },
                                onUserClick = {
                                    if (entry.user.isNotBlank()) {
                                        onOpenUserProfile(entry.user, entry.userId)
                                    }
                                }
                            )
                        }

                        item(key = "rcl_footer") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "共 ${entries.size} 条",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    activeDiffTarget?.let { target ->
        RevisionDiffBottomSheet(
            target = target,
            extraApi = repository.extraApi,
            onDismiss = { activeDiffTarget = null },
            onOpenArticle = { articleTitle ->
                activeDiffTarget = null
                onOpenArticle(articleTitle)
            },
            onPreviewRevision = { snapshot ->
                activeDiffTarget = null
                onPreviewRevision(snapshot)
            },
            onOpenUserProfile = { username, userId ->
                activeDiffTarget = null
                onOpenUserProfile(username, userId)
            },
            onBrowserLaunchFailed = {
                scope.launch { snackbarHostState.showSnackbar("未找到可用的外部浏览器") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinkedChangeTimelineRow(
    entry: RecentChangeEntry,
    index: Int,
    count: Int,
    isDark: Boolean,
    onOpenDiffOrArticle: () -> Unit,
    onOpenArticleDirect: () -> Unit,
    onUserClick: () -> Unit
) {
    val rowInteraction = remember(entry.rcId, entry.revId, index) { MutableInteractionSource() }
    val (sectionTag, summaryBody) = remember(entry.comment) {
        UserProfileFormatters.parseEditComment(entry.comment)
    }
    val summaryLine = remember(sectionTag, summaryBody) {
        buildString {
            if (!sectionTag.isNullOrBlank()) append("「$sectionTag」")
            if (summaryBody.isNotBlank()) {
                if (isNotEmpty()) append(" ")
                append(summaryBody)
            }
        }
    }
    val formattedTime = remember(entry.timestampIso) {
        WikiRevisionFormatters.formatCstTime(entry.timestampIso)
    }
    val diffText = remember(entry.diffBytes) {
        UserProfileFormatters.formatSizeDiff(entry.diffBytes)
    }
    val (diffBg, diffFg) = when {
        !entry.hasRevisionDiff ->
            MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
        entry.diffBytes == 0 ->
            MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
        entry.diffBytes > 0 ->
            if (isDark) Color(0xFF163D2B) to Color(0xFF90E6B6)
            else Color(0xFFDDF6E8) to Color(0xFF0C5633)
        else ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }
    val badgeLabel = if (entry.hasRevisionDiff) diffText else "日志"

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .expressivePressMotion(rowInteraction, pressedScale = 0.985f)
            .clickable(
                interactionSource = rowInteraction,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClickLabel = if (entry.hasRevisionDiff) "查看 ${entry.title} 的修订差异" else "打开 ${entry.title}",
                onClick = onOpenDiffOrArticle
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onOpenArticleDirect),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (entry.namespace != 0) {
                        NamespacePill(namespaceId = entry.namespace)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = diffBg,
                    modifier = Modifier.semantics { contentDescription = "字节变化 $badgeLabel" }
                ) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            fontFamily = if (entry.hasRevisionDiff) ThbCodeFontFamily else FontFamily.Default
                        ),
                        color = diffFg,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                if (entry.user.isNotBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onUserClick)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (entry.isBot) Icons.Rounded.SmartToy else Icons.Rounded.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = entry.user,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (entry.isNew) {
                    SpecialTonalBadge(
                        text = "新",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                } else if (entry.isMinor) {
                    SpecialTonalBadge(text = "小")
                }

                if (entry.isBot) {
                    SpecialTonalBadge(
                        text = "机",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }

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
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (summaryLine.isNotBlank() || entry.tags.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (summaryLine.isNotBlank()) {
                        Text(
                            text = summaryLine,
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (entry.tags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            entry.tags.take(3).forEach { rawTag ->
                                val label = WikiRevisionFormatters.localizeTag(rawTag)
                                if (label.isNotBlank()) {
                                    SpecialTonalBadge(
                                        text = label,
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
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
