package cc.thbwiki.reader.ui.screens.profile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.HistoryEdu
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.LoadedUserProfile
import cc.thbwiki.reader.data.model.UserAchievementInfo
import cc.thbwiki.reader.data.model.UserContributionItem
import cc.thbwiki.reader.data.model.UserProfileFormatters
import cc.thbwiki.reader.data.model.WikiUserAccountKind
import cc.thbwiki.reader.data.model.WikiUserInfo
import cc.thbwiki.reader.ui.components.NamespacePill
import cc.thbwiki.reader.ui.components.TouhouSparkleIcon
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.components.safeNormalizedFraction
import cc.thbwiki.reader.ui.components.wikiCollapseTransition
import cc.thbwiki.reader.ui.components.wikiExpandTransition
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThbAdaptiveMetrics
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Editorial metrics band laid directly on the `surfaceContainerLowest` canvas using crisp
 * `displaySmall` / `headlineSmall` numerals and organic `MaterialShapes` medallions.
 */
@Composable
internal fun UserMetricsLedger(
    profile: LoadedUserProfile,
    achievement: UserAchievementInfo?,
    adaptive: ThbAdaptiveMetrics,
    onJumpToContributions: () -> Unit
) {
    val userInfo = profile.userInfo
    val latestTime = profile.contributions.firstOrNull()?.timestampIso
        ?.let { UserProfileFormatters.formatContributionTime(it) }
        ?.takeIf { it.isNotBlank() }
        ?: "暂无近期记录"
    val recentCountLabel = if (profile.contributions.isNotEmpty()) {
        "最近 ${profile.contributions.size}${if (profile.contributionsContinue != null) "+" else ""} 条公开修订"
    } else {
        "暂无公开词条修订"
    }

    if (userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            EditorialMetricBlock(
                label = "公开编辑",
                value = "${profile.contributions.size}${if (profile.contributionsContinue != null) "+" else ""}",
                unit = "条",
                caption = "近期可查记录",
                emphasizeDisplay = true,
                icon = Icons.Rounded.EditNote,
                iconShape = MaterialShapes.Cookie6Sided.toShape(),
                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f)
            )
            EditorialMetricBlock(
                label = "最近活跃",
                value = latestTime,
                unit = null,
                caption = "IP 地址贡献时间",
                emphasizeDisplay = false,
                icon = Icons.Rounded.Schedule,
                iconShape = MaterialShapes.Clover4Leaf.toShape(),
                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f)
            )
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            EditorialMetricBlock(
                label = "累计编辑",
                value = UserProfileFormatters.formatEditCount(userInfo.editCount),
                unit = if (userInfo.editCount != null) "次" else null,
                caption = "总修订贡献",
                emphasizeDisplay = true,
                icon = Icons.Rounded.EditNote,
                iconShape = MaterialShapes.Cookie6Sided.toShape(),
                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f)
            )
            EditorialMetricBlock(
                label = "加入时长",
                value = UserProfileFormatters.formatTenureDuration(userInfo.registrationIso),
                unit = null,
                caption = if (!userInfo.registrationIso.isNullOrBlank()) {
                    "${UserProfileFormatters.formatRegistrationDate(userInfo.registrationIso)} 注册"
                } else {
                    "注册时间未公开"
                },
                emphasizeDisplay = false,
                icon = Icons.Rounded.CalendarToday,
                iconShape = MaterialShapes.Clover4Leaf.toShape(),
                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f)
            )
            if (adaptive.isMediumOrWider) {
                EditorialMetricBlock(
                    label = "最近活跃",
                    value = latestTime,
                    unit = null,
                    caption = recentCountLabel,
                    emphasizeDisplay = false,
                    icon = Icons.Rounded.Schedule,
                    iconShape = MaterialShapes.Pill.toShape(),
                    iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Lightweight MD3E Achievement Level & Score Progress Strip (only when available)
        AnimatedVisibility(
            visible = achievement?.hasProgressBarData == true,
            enter = wikiExpandTransition(),
            exit = wikiCollapseTransition()
        ) {
            achievement?.let { info ->
                UserAchievementProgressStrip(achievement = info)
            }
        }

        // Compact-window sleek tonal activity strip (avoids 3 cramped narrow columns on phones)
        if (!adaptive.isMediumOrWider) {
            val stripInteraction = remember { MutableInteractionSource() }
            val stripShape = RoundedCornerShape(22.dp)
            Surface(
                shape = stripShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .expressivePressMotion(stripInteraction, pressedScale = 0.985f)
                    .clip(stripShape)
                    .clickable(
                        interactionSource = stripInteraction,
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClickLabel = "查看最近编辑记录",
                        onClick = onJumpToContributions
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = MaterialShapes.Pill.toShape(),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(width = 32.dp, height = 24.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "最近活跃 · $latestTime",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = recentCountLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorialMetricBlock(
    label: String,
    value: String,
    unit: String?,
    caption: String,
    emphasizeDisplay: Boolean,
    icon: ImageVector,
    iconShape: Shape,
    iconContainer: Color,
    iconTint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = iconShape,
                    color = iconContainer,
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = value,
                    style = if (emphasizeDisplay) {
                        MaterialTheme.typography.displaySmall.copy(
                            fontSize = 30.sp,
                            lineHeight = 34.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-0.6).sp
                        )
                    } else {
                        MaterialTheme.typography.headlineSmall.copy(
                            fontSize = 21.sp,
                            lineHeight = 28.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!unit.isNullOrBlank()) {
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            }

            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Airy MD3E achievement level & score progress strip placed unobtrusively beneath the dual metric cards.
 */
@Composable
private fun UserAchievementProgressStrip(
    achievement: UserAchievementInfo
) {
    val reduceMotion = LocalThbReduceMotion.current
    val targetFraction = achievement.normalizedProgressFraction
    val animatedProgress by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "userAchievementProgress"
    )

    val scoreLabel = when {
        achievement.currentScore != null && achievement.nextLevelScore != null -> {
            val pct = achievement.progressPercent?.let { " · $it%" }.orEmpty()
            "${achievement.currentScore} / ${achievement.nextLevelScore}$pct"
        }
        !achievement.rawScoreText.isNullOrBlank() -> achievement.rawScoreText
        else -> ""
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = MaterialShapes.Gem.toShape(),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.EmojiEvents,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (achievement.level != null) {
                            Text(
                                text = "成就等级 Lv.${achievement.level}",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        } else {
                            Text(
                                text = "成就进度",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (achievement.achievementCount != null) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                            ) {
                                Text(
                                    text = "${achievement.achievementCount} 项成就",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.5.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    if (scoreLabel.isNotBlank()) {
                        Text(
                            text = scoreLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = ThbCodeFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                if (achievement.currentScore != null || achievement.progressPercent != null) {
                    LinearWavyProgressIndicator(
                        progress = { safeNormalizedFraction(animatedProgress) },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.tertiary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        amplitude = { p -> if (!reduceMotion && p > 0.02f && p < 0.99f) 0.7f else 0f },
                        wavelength = 20.dp
                    )
                }
            }
        }
    }
}

@Composable
internal fun AnonymousGuestNoticeCard(
    username: String,
    onBack: () -> Unit
) {
    val isDark = LocalThbDarkTheme.current
    val secondary = MaterialTheme.colorScheme.secondary

    Surface(
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val c = Offset(size.width * 0.5f, 76.dp.toPx())
                drawCircle(
                    color = secondary.copy(alpha = if (isDark) 0.10f else 0.08f),
                    radius = 72.dp.toPx(),
                    center = c,
                    style = Stroke(width = 1.dp.toPx())
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 26.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier.size(84.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(MaterialShapes.SoftBurst.toShape())
                            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
                    )
                    Surface(
                        shape = MaterialShapes.Ghostish.toShape(),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(62.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.PersonOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
                Text(
                    text = "匿名评论访客",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp
                    ),
                    color = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = "隐于雾中的访客（$username）",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "这条评论来自未登录或隐藏身份的匿名访客，没有关联 THBWiki 注册账号，因此暂不提供个人介绍页、用户组徽章与公开修订记录。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                FilledTonalButton(
                    onClick = onBack,
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("返回评论区")
                }
            }
        }
    }
}

/**
 * Official Material 3 Expressive [SegmentedListItem] stack displaying recent user edits with
 * tactile [expressivePressMotion], clear byte-diff badges (`+N` / `-N`), edit summaries, and timestamps.
 */
@Composable
internal fun UserContributionsSection(
    userInfo: WikiUserInfo,
    contributions: List<UserContributionItem>,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    onInspectDiff: (UserContributionItem) -> Unit,
    onLoadMore: () -> Unit
) {
    if (contributions.isEmpty()) {
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 26.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialShapes.SoftBurst.toShape(),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.HistoryEdu,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Text(
                    text = "暂无公开编辑记录",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS) {
                        "该 IP 地址在 THBWiki 暂无公开的词条修订记录，可能仅参与过评论区交流。"
                    } else {
                        "${userInfo.username} 尚未留下公开的词条编辑贡献。"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TouhouSparkleIcon(size = 12.dp, color = MaterialTheme.colorScheme.primary)
                Text(
                    text = "近期修订轨迹",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "点击查看本次改动",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            contributions.forEachIndexed { index, item ->
                ContributionSegmentedRow(
                    item = item,
                    index = index,
                    count = contributions.size,
                    onClick = { onInspectDiff(item) }
                )
            }
        }

        if (hasMore) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isLoadingMore) {
                    LoadingIndicator(color = MaterialTheme.colorScheme.primary)
                } else {
                    FilledTonalButton(
                        onClick = onLoadMore,
                        modifier = Modifier.heightIn(min = 46.dp)
                    ) {
                        Text("加载更多编辑记录")
                    }
                }
            }
        }
    }
}

@Composable
private fun ContributionSegmentedRow(
    item: UserContributionItem,
    index: Int,
    count: Int,
    onClick: () -> Unit
) {
    val isDark = LocalThbDarkTheme.current
    val rowInteraction = remember(item.revId, item.timestampIso, index) { MutableInteractionSource() }
    val (sectionTag, summaryBody) = remember(item.comment) {
        UserProfileFormatters.parseEditComment(item.comment)
    }
    val formattedTime = remember(item.timestampIso) {
        UserProfileFormatters.formatContributionTime(item.timestampIso)
    }
    val diffText = remember(item.sizeDiff) {
        UserProfileFormatters.formatSizeDiff(item.sizeDiff)
    }

    // Accessible semantic colors + explicit `+`/`-` sign (never color-only)
    val (diffBg, diffFg) = when {
        item.sizeDiff == null || item.sizeDiff == 0 ->
            MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
        item.sizeDiff > 0 ->
            if (isDark) Color(0xFF163D2B) to Color(0xFF90E6B6)
            else Color(0xFFDDF6E8) to Color(0xFF0C5633)
        else ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }

    val diffA11y = when {
        item.sizeDiff == null -> "字节变化未知"
        item.sizeDiff > 0 -> "增加 ${item.sizeDiff} 字节"
        item.sizeDiff < 0 -> "减少 ${-item.sizeDiff} 字节"
        else -> "字节数无变化"
    }

    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = ListItemDefaults.segmentedColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        interactionSource = rowInteraction,
        modifier = Modifier.expressivePressMotion(rowInteraction, pressedScale = 0.985f),
        supportingContent = {
            Column(
                modifier = Modifier.padding(top = 5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                val summaryLine = buildString {
                    if (!sectionTag.isNullOrBlank()) append("「$sectionTag」")
                    if (summaryBody.isNotBlank()) {
                        if (isNotEmpty()) append(" ")
                        append(summaryBody)
                    }
                }
                Text(
                    text = summaryLine.ifBlank { "无编辑摘要" },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (summaryLine.isNotBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (formattedTime.isNotBlank()) {
                    Text(
                        text = formattedTime,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.84f)
                    )
                }
            }
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = diffBg,
                    modifier = Modifier.semantics { contentDescription = diffA11y }
                ) {
                    Text(
                        text = diffText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp
                        ),
                        color = diffFg,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        },
        content = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (item.namespace != 0) {
                    NamespacePill(namespaceId = item.namespace)
                }
                if (item.isNewPage) {
                    ContributionFlagPill(
                        label = "新",
                        container = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                } else if (item.isMinor) {
                    ContributionFlagPill(
                        label = "小",
                        container = MaterialTheme.colorScheme.surfaceContainerHigh,
                        content = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    )
}

@Composable
private fun ContributionFlagPill(
    label: String,
    container: Color,
    content: Color
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = container
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            ),
            color = content,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
        )
    }
}
