package cc.thbwiki.reader.ui.screens.special

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.SpecialCommunityRankingsRepository
import cc.thbwiki.reader.data.special.SpecialWafChallengeException
import cc.thbwiki.reader.data.special.TopUserRankItem
import cc.thbwiki.reader.data.special.TopUsersPeriod
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.WikiConnectedModeGroup
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.navigation.ExternalBrowserLauncher
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

private object SpecialTopUsersSessionCache {
    val boards = mutableMapOf<TopUsersPeriod, List<TopUserRankItem>>()
}

private sealed interface TopUsersUiState {
    data object Loading : TopUsersUiState
    data class Loaded(val items: List<TopUserRankItem>) : TopUsersUiState
    data class WafBlocked(val webUrl: String, val period: TopUsersPeriod) : TopUsersUiState
    data class Error(val message: String) : TopUsersUiState
}

/**
 * Pure-native MD3E screen unifying `特殊:用户排行榜` (`TopUsers`) and `特殊:新近用户排行榜`
 * (`TopUsersRecent` weekly / monthly) behind a calm connected segmented control.
 *
 * Highlights Top-3 users with soft tonal containers and organic [MaterialShapes] rank seals,
 * tapping any member opens native `UserProfileScreen`. If THBWiki's upstream SafeLine WAF gates
 * direct HTML retrieval, presents an honest, restrained fallback with quick pivot to the 100%
 * API-backed `特殊:贡献得分` board or external browser.
 */
@Composable
fun SpecialTopUsersScreen(
    repository: WikiRepository,
    initialPeriod: TopUsersPeriod = TopUsersPeriod.ALL_TIME,
    onBack: () -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onOpenContributionScores: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val listState = rememberLazyListState()

    var selectedPeriodName by rememberSaveable(initialPeriod) { mutableStateOf(initialPeriod.name) }
    val activePeriod = remember(selectedPeriodName) {
        TopUsersPeriod.entries.firstOrNull { it.name == selectedPeriodName } ?: TopUsersPeriod.ALL_TIME
    }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var uiState by remember { mutableStateOf<TopUsersUiState>(TopUsersUiState.Loading) }

    LaunchedEffect(activePeriod, refreshNonce) {
        val cached = SpecialTopUsersSessionCache.boards[activePeriod]
        if (refreshNonce == 0 && !cached.isNullOrEmpty()) {
            uiState = TopUsersUiState.Loaded(cached)
            return@LaunchedEffect
        }
        uiState = TopUsersUiState.Loading
        runCatching {
            repository.specialCommunityRankings.fetchTopUsers(
                period = activePeriod,
                bypassCache = refreshNonce > 0
            )
        }.onSuccess { result ->
            if (result.items.isNotEmpty()) {
                SpecialTopUsersSessionCache.boards[activePeriod] = result.items
            }
            uiState = TopUsersUiState.Loaded(result.items)
            if (listState.firstVisibleItemIndex > 0) {
                listState.scrollToItem(0, 0)
            }
        }.onFailure { err ->
            uiState = when (err) {
                is SpecialWafChallengeException -> TopUsersUiState.WafBlocked(
                    webUrl = err.webUrl,
                    period = activePeriod
                )
                else -> TopUsersUiState.Error(
                    NetworkErrorFormatter.format(err, activePeriod.label).toCompactMessage()
                )
            }
        }
    }

    val showBackToTop by remember {
        computedStateOf { listState.firstVisibleItemIndex >= 8 }
    }
    val loadedItems = (uiState as? TopUsersUiState.Loaded)?.items.orEmpty()
    val subtitleText = if (loadedItems.isNotEmpty()) {
        "${activePeriod.label} · ${loadedItems.size} 人"
    } else {
        activePeriod.label
    }

    SpecialPageScaffold(
        title = "用户排行榜",
        subtitle = subtitleText,
        onBack = onBack,
        modifier = modifier,
        actions = {
            IconButton(
                onClick = { refreshNonce++ },
                enabled = uiState !is TopUsersUiState.Loading
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "刷新排行榜"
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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = hPad, vertical = 8.dp)
            ) {
                WikiConnectedModeGroup(
                    options = TopUsersPeriod.entries.map { it.label },
                    selectedIndex = TopUsersPeriod.entries.indexOf(activePeriod).coerceAtLeast(0),
                    onSelect = { idx ->
                        val next = TopUsersPeriod.entries.getOrNull(idx) ?: return@WikiConnectedModeGroup
                        if (next != activePeriod) {
                            selectedPeriodName = next.name
                            refreshNonce = 0
                        }
                    },
                    fillWidth = true
                )
            }

            AnimatedContent(
                targetState = "${activePeriod.id}_${uiState::class.simpleName}",
                transitionSpec = {
                    if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                    else fadeIn() togetherWith fadeOut()
                },
                label = "topUsersPhase",
                modifier = Modifier.weight(1f)
            ) { _ ->
                when (val current = uiState) {
                    TopUsersUiState.Loading -> ExpressiveLoadingView(
                        message = "加载中…",
                        modifier = Modifier.fillMaxSize()
                    )

                    is TopUsersUiState.WafBlocked -> TopUsersWafNoticeCard(
                        period = current.period,
                        onRetry = { refreshNonce++ },
                        onOpenContributionScores = onOpenContributionScores,
                        onOpenWeb = {
                            ExternalBrowserLauncher.openInExternalBrowser(
                                context,
                                current.webUrl.ifBlank { SpecialCommunityRankingsRepository.buildTopUsersUrl(current.period) }
                            )
                        },
                        modifier = Modifier.padding(horizontal = hPad)
                    )

                    is TopUsersUiState.Error -> SpecialErrorStateCard(
                        message = current.message,
                        onRetry = { refreshNonce++ },
                        modifier = Modifier.padding(horizontal = hPad)
                    )

                    is TopUsersUiState.Loaded -> {
                        if (current.items.isEmpty()) {
                            SpecialEmptyStateCard(
                                icon = Icons.Rounded.EmojiEvents,
                                title = "暂无榜单",
                                description = "当前周期无数据",
                                actionLabel = "重试",
                                onAction = { refreshNonce++ },
                                modifier = Modifier.padding(horizontal = hPad)
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .navigationBarsPadding(),
                                contentPadding = PaddingValues(
                                    start = hPad,
                                    end = hPad,
                                    top = 4.dp,
                                    bottom = 36.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                            ) {
                                itemsIndexed(
                                    items = current.items,
                                    key = { idx, item -> "tu_${activePeriod.id}_${item.rank}_${item.username}_$idx" }
                                ) { idx, item ->
                                    val prevLevel = current.items.getOrNull(idx - 1)?.levelName.orEmpty()
                                    if (item.levelName.isNotBlank() && item.levelName != prevLevel) {
                                        Text(
                                            text = item.levelName,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(
                                                start = 4.dp,
                                                top = if (idx == 0) 2.dp else 12.dp,
                                                bottom = 4.dp
                                            )
                                        )
                                    }

                                    TopUserLeaderboardRow(
                                        item = item,
                                        index = idx,
                                        count = current.items.size,
                                        onClick = { onOpenUserProfile(item.username, item.userId) }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopUserLeaderboardRow(
    item: TopUserRankItem,
    index: Int,
    count: Int,
    onClick: () -> Unit
) {
    val isTop3 = item.rank in 1..3
    val rowBg = when (item.rank) {
        1 -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.44f)
        2 -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.40f)
        3 -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.40f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = rowBg
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isTop3) 72.dp else 62.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = if (isTop3) 12.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CommunityRankSeal(rank = item.rank)

            AsyncImage(
                model = item.avatarUrl,
                contentDescription = "${item.displayName} 的头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(if (isTop3) 44.dp else 38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (isTop3) FontWeight.ExtraBold else FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val showCanonicalSub = !item.displayName.equals(item.username, ignoreCase = true)
                if (showCanonicalSub || !item.achievementTitle.isNullOrBlank() || item.levelName.isNotBlank()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!item.achievementTitle.isNullOrBlank()) {
                            SpecialTonalBadge(
                                text = item.achievementTitle,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f),
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        } else if (item.levelName.isNotBlank()) {
                            SpecialTonalBadge(text = item.levelName)
                        }
                        if (showCanonicalSub) {
                            Text(
                                text = "@${item.username}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = when (item.rank) {
                    1 -> MaterialTheme.colorScheme.primaryContainer
                    2 -> MaterialTheme.colorScheme.secondaryContainer
                    3 -> MaterialTheme.colorScheme.tertiaryContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                }
            ) {
                Text(
                    text = item.formattedPoints,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = ThbCodeFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = when (item.rank) {
                        1 -> MaterialTheme.colorScheme.onPrimaryContainer
                        2 -> MaterialTheme.colorScheme.onSecondaryContainer
                        3 -> MaterialTheme.colorScheme.onTertiaryContainer
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun TopUsersWafNoticeCard(
    period: TopUsersPeriod,
    onRetry: () -> Unit,
    onOpenContributionScores: () -> Unit,
    onOpenWeb: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialShapes.Cookie6Sided.toShape(),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(54.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                Text(
                    text = "需安全验证",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "站点启用了人机校验，暂无法直连拉取。",
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(2.dp))
                Button(
                    onClick = onOpenContributionScores,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Leaderboard, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("贡献得分榜")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onRetry,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("重试")
                    }
                    OutlinedButton(
                        onClick = onOpenWeb,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("网页版")
                    }
                }
            }
        }
    }
}

@Composable
internal fun CommunityRankSeal(rank: Int) {
    val (shape, bg, fg) = when (rank) {
        1 -> Triple(
            MaterialShapes.SoftBurst.toShape(),
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.onPrimary
        )
        2 -> Triple(
            MaterialShapes.Cookie6Sided.toShape(),
            MaterialTheme.colorScheme.secondary,
            MaterialTheme.colorScheme.onSecondary
        )
        3 -> Triple(
            MaterialShapes.Flower.toShape(),
            MaterialTheme.colorScheme.tertiary,
            MaterialTheme.colorScheme.onTertiary
        )
        else -> Triple(
            RoundedCornerShape(10.dp),
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    Surface(
        shape = shape,
        color = bg,
        modifier = Modifier.size(if (rank in 1..3) 36.dp else 30.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = if (rank <= 999) "$rank" else "${rank / 1000}k",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (rank in 1..3) FontWeight.Black else FontWeight.Bold,
                    fontFamily = ThbCodeFontFamily,
                    fontSize = if (rank in 1..3) 13.sp else 11.5.sp
                ),
                color = fg,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
