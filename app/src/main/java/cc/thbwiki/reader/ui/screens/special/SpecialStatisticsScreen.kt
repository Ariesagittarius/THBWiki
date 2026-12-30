package cc.thbwiki.reader.ui.screens.special

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.UserGroupTier
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.SiteStatisticsData
import cc.thbwiki.reader.data.special.SiteUserGroupStat
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import java.text.NumberFormat
import java.util.Locale
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

private sealed interface StatisticsUiState {
    data object Loading : StatisticsUiState
    data class Loaded(val data: SiteStatisticsData) : StatisticsUiState
    data class Error(val message: String) : StatisticsUiState
}

/**
 * Pure-native Material 3 Expressive Bento Dashboard for `特殊:统计` (`Special:Statistics`).
 *
 * Mirrors real `thwiki.cc` `meta=siteinfo&siprop=statistics|usergroups&sinumberingroup=1`:
 * - Expressive Hero Bento card: Articles, Total Pages, Total Edits, Content-page Ratio & Indexed Words
 * - Adaptive 2-column / 3-column Metric Bento grid: Media Files, Active Editors, Registered Users,
 *   Admins, Average Edits per Page, Job Queue
 * - Localized THBWiki User Groups distribution & permission counts (expandable sample rights)
 */
@Composable
fun SpecialStatisticsScreen(
    repository: WikiRepository,
    onBack: () -> Unit,
    onOpenMemberDirectory: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    var refreshNonce by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<StatisticsUiState>(StatisticsUiState.Loading) }
    var expandedGroupKeys by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(refreshNonce) {
        state = StatisticsUiState.Loading
        runCatching {
            repository.specialSiteInfo.fetchStatistics(forceRefresh = refreshNonce > 0)
        }.onSuccess { stats ->
            state = StatisticsUiState.Loaded(stats)
        }.onFailure { err ->
            state = StatisticsUiState.Error(
                NetworkErrorFormatter.format(err, "站点统计数据").toCompactMessage()
            )
        }
    }

    val loaded = (state as? StatisticsUiState.Loaded)?.data
    val numFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }

    val subtitleText = if (loaded != null) {
        "${numFmt.format(loaded.articles)} 篇正文词条 · ${numFmt.format(loaded.edits)} 次累计编辑"
    } else {
        "THBWiki 实时内容规模与社群用户组分布"
    }

    SpecialPageScaffold(
        title = "站点统计",
        subtitle = subtitleText,
        onBack = onBack,
        modifier = modifier,
        actions = {
            IconButton(
                onClick = { refreshNonce++ },
                enabled = state !is StatisticsUiState.Loading
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "刷新站点统计"
                )
            }
        }
    ) { _, adaptive ->
        val hPad = adaptive.browseHorizontalPadding

        AnimatedContent(
            targetState = state::class.simpleName.orEmpty(),
            transitionSpec = {
                if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                else fadeIn() togetherWith fadeOut()
            },
            label = "statisticsPhase",
            modifier = Modifier.fillMaxSize()
        ) { _ ->
            when (val current = state) {
                StatisticsUiState.Loading -> {
                    ExpressiveLoadingView(
                        message = "正在汇总 THBWiki 站点统计…",
                        modifier = Modifier.fillMaxSize()
                    )
                }

                is StatisticsUiState.Error -> {
                    SpecialErrorStateCard(
                        message = current.message,
                        onRetry = { refreshNonce++ },
                        modifier = Modifier.padding(horizontal = hPad)
                    )
                }

                is StatisticsUiState.Loaded -> {
                    val data = current.data
                    val metricTiles = remember(data) {
                        listOf(
                            StatMetricTile(
                                label = "媒体文件",
                                value = numFmt.format(data.images),
                                caption = "已上传图片、音频等文件",
                                icon = Icons.Rounded.Image,
                                toneIndex = 0
                            ),
                            StatMetricTile(
                                label = "活跃编辑者",
                                value = numFmt.format(data.activeUsers),
                                caption = "近 30 日执行过操作",
                                icon = Icons.Rounded.Insights,
                                toneIndex = 1
                            ),
                            StatMetricTile(
                                label = "注册用户",
                                value = numFmt.format(data.users),
                                caption = "全站累计注册账号",
                                icon = Icons.Rounded.Groups,
                                toneIndex = 2
                            ),
                            StatMetricTile(
                                label = "管理姬 / 管理员",
                                value = numFmt.format(data.admins),
                                caption = "sysop 站务维护成员",
                                icon = Icons.Rounded.AdminPanelSettings,
                                toneIndex = 0
                            ),
                            StatMetricTile(
                                label = "平均每页编辑",
                                value = String.format(Locale.US, "%.2f", data.editsPerPage),
                                caption = "全站累计编辑 ÷ 总页面",
                                icon = Icons.Rounded.BarChart,
                                toneIndex = 1
                            ),
                            StatMetricTile(
                                label = "后台任务队列",
                                value = numFmt.format(data.jobs),
                                caption = "当前待处理 MediaWiki 作业",
                                icon = Icons.Rounded.Schedule,
                                toneIndex = 2
                            )
                        )
                    }
                    val cols = if (adaptive.isExpandedOrWider) 3 else 2
                    val metricRows = remember(metricTiles, cols) { metricTiles.chunked(cols) }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding(),
                        contentPadding = PaddingValues(
                            start = hPad,
                            end = hPad,
                            top = 8.dp,
                            bottom = 32.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // 1. Hero Bento Card
                        item(key = "stats_hero") {
                            StatisticsHeroBentoCard(
                                data = data,
                                numFmt = numFmt,
                                isWide = adaptive.isMediumOrWider
                            )
                        }

                        // 2. Metric Bento Grid (adaptive 2 or 3 columns, ZERO IntrinsicSize!)
                        item(key = "stats_section_metrics") {
                            Text(
                                text = "核心运行指标",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                            )
                        }

                        itemsIndexed(
                            items = metricRows,
                            key = { rowIdx, _ -> "stat_row_$rowIdx" }
                        ) { _, rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowItems.forEach { tile ->
                                    BentoMetricCard(
                                        tile = tile,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(cols - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }

                        // 3. User Groups Distribution
                        if (data.userGroups.isNotEmpty()) {
                            item(key = "stats_section_groups") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 4.dp, end = 4.dp, top = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "站点用户组与权限分布（${data.userGroups.size}）",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable(onClick = onOpenMemberDirectory)
                                    ) {
                                        Text(
                                            text = "查看维基成员",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            item(key = "stats_groups_stack") {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                                ) {
                                    data.userGroups.forEachIndexed { idx, group ->
                                        val isExpanded = group.key in expandedGroupKeys
                                        UserGroupStatRow(
                                            group = group,
                                            numFmt = numFmt,
                                            index = idx,
                                            count = data.userGroups.size,
                                            isExpanded = isExpanded,
                                            onToggleExpand = {
                                                expandedGroupKeys = if (isExpanded) {
                                                    expandedGroupKeys - group.key
                                                } else {
                                                    expandedGroupKeys + group.key
                                                }
                                            }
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

private data class StatMetricTile(
    val label: String,
    val value: String,
    val caption: String,
    val icon: ImageVector,
    val toneIndex: Int
)

@Composable
private fun StatisticsHeroBentoCard(
    data: SiteStatisticsData,
    numFmt: NumberFormat,
    isWide: Boolean
) {
    Surface(
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialShapes.SoftBurst.toShape(),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.AutoStories,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(23.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "THBWiki 内容总览",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                    Text(
                        text = numFmt.format(data.articles),
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-0.5).sp
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "篇内容词条（主词条 / 附带文档 / 游戏对话 / 歌词）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                    )
                }
            }

            // Secondary hero row: Total pages + Total edits (+ Article words)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HeroSubStatPill(
                    icon = Icons.Rounded.Description,
                    label = "全站总页面",
                    value = numFmt.format(data.pages),
                    modifier = Modifier.weight(1f)
                )
                HeroSubStatPill(
                    icon = Icons.Rounded.EditNote,
                    label = "累计编辑次数",
                    value = numFmt.format(data.edits),
                    modifier = Modifier.weight(1f)
                )
                if (isWide && data.articleWords != null && data.articleWords > 0L) {
                    HeroSubStatPill(
                        icon = Icons.Rounded.AutoStories,
                        label = "索引总词数",
                        value = numFmt.format(data.articleWords),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Content page share progress bar
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "内容词条占全站页面比例",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.84f)
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f%%", data.articleShareRatio * 100f),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = ThbCodeFontFamily
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                LinearProgressIndicator(
                    progress = { data.articleShareRatio },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f),
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                )
                if (!isWide && data.articleWords != null && data.articleWords > 0L) {
                    Text(
                        text = "全文索引词量：约 ${numFmt.format(data.articleWords)} 词",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroSubStatPill(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.76f),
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
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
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
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = ThbCodeFontFamily
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BentoMetricCard(
    tile: StatMetricTile,
    modifier: Modifier = Modifier
) {
    val (iconBg, iconFg) = when (tile.toneIndex % 3) {
        0 -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        1 -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = iconBg,
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = tile.icon,
                            contentDescription = null,
                            tint = iconFg,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
                Text(
                    text = tile.label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = tile.value,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Black,
                    fontFamily = ThbCodeFontFamily
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = tile.caption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UserGroupStatRow(
    group: SiteUserGroupStat,
    numFmt: NumberFormat,
    index: Int,
    count: Int,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val (tierBg, tierFg) = when (group.tier) {
        UserGroupTier.ADMIN -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        UserGroupTier.EDITOR -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        UserGroupTier.SPECIAL -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        UserGroupTier.BOT -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
        UserGroupTier.MEMBER -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = group.sampleRights.isNotEmpty(), onClick = onToggleExpand)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = group.localizedName,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = group.key,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "${group.rightsCount} 项站点权限" + if (group.isImplicit) " · 隐式用户组" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (group.memberCount != null) {
                    SpecialTonalBadge(
                        text = "${numFmt.format(group.memberCount)} 人",
                        containerColor = tierBg,
                        contentColor = tierFg
                    )
                }

                if (group.sampleRights.isNotEmpty()) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (isExpanded) "收起权限列表" else "展开权限列表",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            AnimatedVisibility(visible = isExpanded && group.sampleRights.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    group.sampleRights.forEach { right ->
                        SpecialTonalBadge(
                            text = right,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (group.rightsCount > group.sampleRights.size) {
                        SpecialTonalBadge(
                            text = "…等共 ${group.rightsCount} 项",
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
