package cc.thbwiki.reader.ui.screens.special

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.ContributionScoreItem
import cc.thbwiki.reader.data.special.ContributionScoresPeriod
import cc.thbwiki.reader.data.special.ContributionScoresResult
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.WikiConnectedModeGroup
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

private object SpecialContributionScoresSessionCache {
    val boards = mutableMapOf<ContributionScoresPeriod, ContributionScoresResult>()
}

private sealed interface ContributionScoresUiState {
    data object Loading : ContributionScoresUiState
    data class Loaded(val result: ContributionScoresResult) : ContributionScoresUiState
    data class Error(val message: String) : ContributionScoresUiState
}

/**
 * Pure-native MD3E screen for `特殊:贡献得分` (`Special:ContributionScores`).
 *
 * Shares the calm community leaderboard language with [SpecialTopUsersScreen]:
 * - Connected segmented period selector (`近 7 天` / `近 30 天` / `历史总榜`)
 * - Soft tonal Top-3 rows with organic rank seals, avatars, achievement titles, monospace primary
 *   score badge, and secondary `编辑 X 页 · 总计 Y 次` capsule
 * - Tapping a row opens native `UserProfileScreen`; tapping the trailing edit badge jumps directly
 *   to that user's Contributions tab (`initialTab = 1`).
 */
@Composable
fun SpecialContributionScoresScreen(
    repository: WikiRepository,
    initialPeriod: ContributionScoresPeriod = ContributionScoresPeriod.DAYS_7,
    onBack: () -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onOpenUserContributions: (username: String, userId: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val listState = rememberLazyListState()
    val numFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }

    var selectedPeriodName by rememberSaveable(initialPeriod) { mutableStateOf(initialPeriod.name) }
    val activePeriod = remember(selectedPeriodName) {
        ContributionScoresPeriod.entries.firstOrNull { it.name == selectedPeriodName }
            ?: ContributionScoresPeriod.DAYS_7
    }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var uiState by remember { mutableStateOf<ContributionScoresUiState>(ContributionScoresUiState.Loading) }

    LaunchedEffect(activePeriod, refreshNonce) {
        val cached = SpecialContributionScoresSessionCache.boards[activePeriod]
        if (refreshNonce == 0 && cached != null && cached.items.isNotEmpty()) {
            uiState = ContributionScoresUiState.Loaded(cached)
            return@LaunchedEffect
        }
        uiState = ContributionScoresUiState.Loading
        runCatching {
            repository.specialCommunityRankings.fetchContributionScores(
                period = activePeriod,
                limit = 50
            )
        }.onSuccess { result ->
            if (result.items.isNotEmpty()) {
                SpecialContributionScoresSessionCache.boards[activePeriod] = result
            }
            uiState = ContributionScoresUiState.Loaded(result)
            if (listState.firstVisibleItemIndex > 0) {
                listState.scrollToItem(0, 0)
            }
        }.onFailure { err ->
            uiState = ContributionScoresUiState.Error(
                NetworkErrorFormatter.format(err, "贡献得分榜").toCompactMessage()
            )
        }
    }

    val showBackToTop by remember {
        computedStateOf { listState.firstVisibleItemIndex >= 8 }
    }
    val loadedResult = (uiState as? ContributionScoresUiState.Loaded)?.result
    val subtitleText = if (loadedResult != null && loadedResult.items.isNotEmpty()) {
        "${activePeriod.label} · ${loadedResult.items.size} 人"
    } else {
        activePeriod.label
    }

    SpecialPageScaffold(
        title = "贡献得分",
        subtitle = subtitleText,
        onBack = onBack,
        modifier = modifier,
        actions = {
            IconButton(
                onClick = { refreshNonce++ },
                enabled = uiState !is ContributionScoresUiState.Loading
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "刷新贡献得分榜"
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
                    options = ContributionScoresPeriod.entries.map { it.label },
                    selectedIndex = ContributionScoresPeriod.entries.indexOf(activePeriod).coerceAtLeast(0),
                    onSelect = { idx ->
                        val next = ContributionScoresPeriod.entries.getOrNull(idx) ?: return@WikiConnectedModeGroup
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
                label = "contribScoresPhase",
                modifier = Modifier.weight(1f)
            ) { _ ->
                when (val current = uiState) {
                    ContributionScoresUiState.Loading -> ExpressiveLoadingView(
                        message = "加载中…",
                        modifier = Modifier.fillMaxSize()
                    )

                    is ContributionScoresUiState.Error -> SpecialErrorStateCard(
                        message = current.message,
                        onRetry = { refreshNonce++ },
                        modifier = Modifier.padding(horizontal = hPad)
                    )

                    is ContributionScoresUiState.Loaded -> {
                        val items = current.result.items
                        if (items.isEmpty()) {
                            SpecialEmptyStateCard(
                                icon = Icons.Rounded.Leaderboard,
                                title = "暂无数据",
                                description = "当前周期无得分记录",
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
                                    items = items,
                                    key = { idx, item -> "cs_${activePeriod.id}_${item.rank}_${item.username}_$idx" }
                                ) { idx, item ->
                                    ContributionScoreRowCard(
                                        item = item,
                                        numFmt = numFmt,
                                        index = idx,
                                        count = items.size,
                                        onOpenProfile = { onOpenUserProfile(item.username, item.userId) },
                                        onOpenContributions = { onOpenUserContributions(item.username, item.userId) }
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
private fun ContributionScoreRowCard(
    item: ContributionScoreItem,
    numFmt: NumberFormat,
    index: Int,
    count: Int,
    onOpenProfile: () -> Unit,
    onOpenContributions: () -> Unit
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
                .heightIn(min = if (isTop3) 76.dp else 66.dp)
                .clickable(onClick = onOpenProfile)
                .padding(start = 14.dp, end = 10.dp, top = if (isTop3) 12.dp else 10.dp, bottom = if (isTop3) 12.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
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
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (isTop3) FontWeight.ExtraBold else FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!item.achievementTitle.isNullOrBlank()) {
                        SpecialTonalBadge(
                            text = item.achievementTitle,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    SpecialTonalBadge(
                        text = "${numFmt.format(item.pagesEdited)} 页 · ${numFmt.format(item.totalEdits)} 次",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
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
                        text = "${numFmt.format(item.score)} 分",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = ThbCodeFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        ),
                        color = when (item.rank) {
                            1 -> MaterialTheme.colorScheme.onPrimaryContainer
                            2 -> MaterialTheme.colorScheme.onSecondaryContainer
                            3 -> MaterialTheme.colorScheme.onTertiaryContainer
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.5.dp)
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onOpenContributions)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EditNote,
                            contentDescription = "查看用户贡献",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "贡献",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
