package cc.thbwiki.reader.ui.screens.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Festival
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.components.safeNonNegativeDp
import cc.thbwiki.reader.ui.components.wikiCollapseTransition
import cc.thbwiki.reader.ui.components.wikiExpandTransition
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThbAdaptiveMetrics

@Immutable
private data class PortalSubLink(
    val label: String,
    val onClick: () -> Unit
)

@Immutable
private data class SecondaryPortalTileData(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val badgeShape: Shape,
    val badgeContainer: Color,
    val badgeContent: Color,
    val onClick: () -> Unit
)

@Immutable
private data class QuickShortcutChipData(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

@Immutable
private data class DirectoryItemData(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

@Immutable
private data class CoreCategoryEntry(
    val label: String,
    val categoryTitle: String
)

/**
 * First-screen Material 3 Expressive guided portal navigation grid aligned 1:1 with THBWiki's
 * authentic `首页/导航` (`.navlist-grid`) and `首页/其他导航`:
 * - Header with official [SplitButtonLayout] for instant site-wide or category-scoped random draws.
 * - Tier 1 Hero Bento cards giving highest visual priority to 「角色」(`官方角色列表`) and
 *   「作品」(`官方作品`) with direct wiki sub-capsules and spring corner-morph feedback.
 * - Tier 2 calm structural 2x2 / 4-column grid with official [MaterialShapes] organic icon emblems,
 *   every tile navigating directly to its canonical THBWiki entry.
 * - Tier 3 quick [AssistChip] strip + collapsible full directory backed by [SegmentedListItem]
 *   and verified core THBWiki categories.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomePortalNavGrid(
    adaptive: ThbAdaptiveMetrics,
    onOpenArticle: (String) -> Unit,
    onRollRandomFeed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    var randomMenuExpanded by remember { mutableStateOf(false) }
    var directoryExpanded by rememberSaveable { mutableStateOf(false) }

    val randomMenuArrowRotation by animateFloatAsState(
        targetValue = if (randomMenuExpanded) 180f else 0f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "homeRandomSplitArrow"
    )
    val directoryArrowRotation by animateFloatAsState(
        targetValue = if (directoryExpanded) 180f else 0f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "homeDirectoryChevron"
    )

    val flowerShape = MaterialShapes.Flower.toShape()
    val cookie9Shape = MaterialShapes.Cookie9Sided.toShape()
    val softBurstShape = MaterialShapes.SoftBurst.toShape()
    val sunnyShape = MaterialShapes.Sunny.toShape()
    val archShape = MaterialShapes.Arch.toShape()
    val cloverShape = MaterialShapes.Clover4Leaf.toShape()
    val gemShape = MaterialShapes.Gem.toShape()

    val secondaryTiles = listOf(
        SecondaryPortalTileData(
            title = "音乐 · 歌词",
            subtitle = "原曲与音乐CD",
            icon = Icons.Rounded.MusicNote,
            badgeShape = sunnyShape,
            badgeContainer = MaterialTheme.colorScheme.secondaryContainer,
            badgeContent = MaterialTheme.colorScheme.onSecondaryContainer,
            onClick = { onOpenArticle("官方音乐") }
        ),
        SecondaryPortalTileData(
            title = "设定 · 资料",
            subtitle = "公式资料与对话",
            icon = Icons.AutoMirrored.Rounded.MenuBook,
            badgeShape = archShape,
            badgeContainer = MaterialTheme.colorScheme.primaryContainer,
            badgeContent = MaterialTheme.colorScheme.onPrimaryContainer,
            onClick = { onOpenArticle("东方公式资料源") }
        ),
        SecondaryPortalTileData(
            title = "同人 · 社团",
            subtitle = "社团与二次创作",
            icon = Icons.Rounded.Groups,
            badgeShape = cloverShape,
            badgeContainer = MaterialTheme.colorScheme.tertiaryContainer,
            badgeContent = MaterialTheme.colorScheme.onTertiaryContainer,
            onClick = { onOpenArticle("二次创作") }
        ),
        SecondaryPortalTileData(
            title = "展会 · 攻略",
            subtitle = "社群活动与考据",
            icon = Icons.Rounded.Festival,
            badgeShape = gemShape,
            badgeContainer = MaterialTheme.colorScheme.surfaceContainerHighest,
            badgeContent = MaterialTheme.colorScheme.onSurface,
            onClick = { onOpenArticle("展会活动") }
        )
    )

    val quickChips = remember(onOpenArticle) {
        listOf(
            QuickShortcutChipData("幻想乡年表", Icons.Rounded.Schedule) { onOpenArticle("幻想乡年表") },
            QuickShortcutChipData("符卡列表", Icons.Rounded.AutoAwesome) { onOpenArticle("符卡列表") },
            QuickShortcutChipData("世界观", Icons.Rounded.Public) { onOpenArticle("世界观") },
            QuickShortcutChipData("捏他列表", Icons.Rounded.Tag) { onOpenArticle("捏他列表") },
            QuickShortcutChipData("CP列表", Icons.Rounded.Groups) { onOpenArticle("东方CP列表") },
            QuickShortcutChipData("游戏对话", Icons.Rounded.ChatBubbleOutline) { onOpenArticle("游戏对话") },
            QuickShortcutChipData("附带文档", Icons.Rounded.Description) { onOpenArticle("附带文档") },
            QuickShortcutChipData("歌词分类", Icons.Rounded.Lyrics) { onOpenArticle("分类:歌词") },
            QuickShortcutChipData("同人专辑", Icons.Rounded.Album) { onOpenArticle("分类:同人专辑") }
        )
    }

    val fullDirectoryItems = remember(onOpenArticle) {
        listOf(
            DirectoryItemData(
                title = "附带文档",
                subtitle = "官方作品 Omake、角色设定与后记文本",
                icon = Icons.Rounded.Description,
                onClick = { onOpenArticle("附带文档") }
            ),
            DirectoryItemData(
                title = "二次创作总览",
                subtitle = "同人志、同人软件、同人视频与二次角色",
                icon = Icons.Rounded.Brush,
                onClick = { onOpenArticle("二次创作") }
            ),
            DirectoryItemData(
                title = "游戏攻略与分析考据",
                subtitle = "STG 通关攻略、机制解析与常用工具",
                icon = Icons.Rounded.EmojiEvents,
                onClick = { onOpenArticle("游戏攻略") }
            ),
            DirectoryItemData(
                title = "东方社群事件",
                subtitle = "东方圈历史大事记与年度专题活动",
                icon = Icons.Rounded.Festival,
                onClick = { onOpenArticle("东方相关事件") }
            ),
            DirectoryItemData(
                title = "资料概念导航",
                subtitle = "西方Project、ZUN 参与作品与常见问题",
                icon = Icons.Rounded.AccountTree,
                onClick = { onOpenArticle("模板:资料概念导航") }
            )
        )
    }

    val coreCategories = remember {
        listOf(
            CoreCategoryEntry("官方作品", "分类:官方作品"),
            CoreCategoryEntry("官方游戏", "分类:官方游戏"),
            CoreCategoryEntry("官方角色", "分类:官方角色"),
            CoreCategoryEntry("同人社团", "分类:同人社团"),
            CoreCategoryEntry("同人专辑", "分类:同人专辑"),
            CoreCategoryEntry("同人志", "分类:同人志"),
            CoreCategoryEntry("帮助文档", "分类:帮助文档"),
            CoreCategoryEntry("THBWiki", "分类:THBWiki")
        )
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = adaptive.browseMaxWidth)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Section header + official MD3E SplitButtonLayout random-draw entry
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = adaptive.browseHorizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = softBurstShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Explore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        text = "快速导航",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val splitColors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Box {
                    SplitButtonLayout(
                        leadingButton = {
                            SplitButtonDefaults.TonalLeadingButton(
                                onClick = { onOpenArticle("特殊:随机页面") },
                                colors = splitColors,
                                contentPadding = PaddingValues(start = 13.dp, end = 10.dp, top = 8.dp, bottom = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Casino,
                                    contentDescription = null,
                                    modifier = Modifier.size(SplitButtonDefaults.LeadingIconSize)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "随机词条",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        },
                        trailingButton = {
                            SplitButtonDefaults.TonalTrailingButton(
                                checked = randomMenuExpanded,
                                onCheckedChange = { randomMenuExpanded = it },
                                colors = splitColors
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "选择随机漫游分类",
                                    modifier = Modifier
                                        .size(SplitButtonDefaults.TrailingIconSize)
                                        .rotate(randomMenuArrowRotation)
                                )
                            }
                        }
                    )

                    DropdownMenu(
                        expanded = randomMenuExpanded,
                        onDismissRequest = { randomMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("随机官方角色") },
                            leadingIcon = { Icon(Icons.Rounded.Face, contentDescription = null) },
                            onClick = {
                                randomMenuExpanded = false
                                onOpenArticle("特殊:分类内随机/官方角色")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("随机官方游戏") },
                            leadingIcon = { Icon(Icons.Rounded.SportsEsports, contentDescription = null) },
                            onClick = {
                                randomMenuExpanded = false
                                onOpenArticle("特殊:分类内随机/官方游戏")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("随机官方原曲") },
                            leadingIcon = { Icon(Icons.Rounded.MusicNote, contentDescription = null) },
                            onClick = {
                                randomMenuExpanded = false
                                onOpenArticle("特殊:分类内随机/原曲")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("随机官方书籍") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null) },
                            onClick = {
                                randomMenuExpanded = false
                                onOpenArticle("特殊:分类内随机/官方出版物")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("随机同人专辑") },
                            leadingIcon = { Icon(Icons.Rounded.Album, contentDescription = null) },
                            onClick = {
                                randomMenuExpanded = false
                                onOpenArticle("特殊:分类内随机/同人专辑")
                            }
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        DropdownMenuItem(
                            text = { Text("刷新首页推荐") },
                            leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                            onClick = {
                                randomMenuExpanded = false
                                onRollRandomFeed()
                            }
                        )
                    }
                }
            }

            // Tier 1: Dual Hero Bento Cards — direct canonical wiki targets aligned with THBWiki `首页/导航`
            val characterSubLinks = remember(onOpenArticle) {
                listOf(
                    PortalSubLink("场景") { onOpenArticle("官方场景") },
                    PortalSubLink("年表") { onOpenArticle("幻想乡年表") }
                )
            }
            val worksSubLinks = remember(onOpenArticle) {
                listOf(
                    PortalSubLink("游戏") { onOpenArticle("官方游戏") },
                    PortalSubLink("书籍") { onOpenArticle("官方书籍") }
                )
            }

            val density = LocalDensity.current
            var heroRowHeightPx by remember(density.fontScale, adaptive.isMediumOrWider) { mutableIntStateOf(0) }
            val heroRowMinHeight = with(density) { heroRowHeightPx.toDp() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = adaptive.browseHorizontalPadding),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HeroPortalBentoCard(
                    title = "角色",
                    subtitle = "官方人物图鉴 · 设定",
                    icon = Icons.Rounded.Face,
                    emblemShape = flowerShape,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    emblemColor = MaterialTheme.colorScheme.primary,
                    onEmblemColor = MaterialTheme.colorScheme.onPrimary,
                    subLinks = characterSubLinks,
                    onClick = { onOpenArticle("官方角色列表") },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = heroRowMinHeight)
                        .onSizeChanged { if (it.height > heroRowHeightPx) heroRowHeightPx = it.height }
                )
                HeroPortalBentoCard(
                    title = "作品",
                    subtitle = "游戏 · 书籍 · 音乐CD",
                    icon = Icons.Rounded.SportsEsports,
                    emblemShape = cookie9Shape,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    emblemColor = MaterialTheme.colorScheme.tertiary,
                    onEmblemColor = MaterialTheme.colorScheme.onTertiary,
                    subLinks = worksSubLinks,
                    onClick = { onOpenArticle("官方作品") },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = heroRowMinHeight)
                        .onSizeChanged { if (it.height > heroRowHeightPx) heroRowHeightPx = it.height }
                )
            }

            // Tier 2: Secondary high-frequency portal grid (2x2 on phones, 4-col on tablets)
            var secondaryTileHeightPx by remember(density.fontScale, adaptive.isMediumOrWider) { mutableIntStateOf(0) }
            val secondaryTileMinHeight = with(density) { secondaryTileHeightPx.toDp() }
            if (adaptive.isMediumOrWider) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = adaptive.browseHorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    secondaryTiles.forEach { tile ->
                        SecondaryPortalTile(
                            tile = tile,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = secondaryTileMinHeight)
                                .onSizeChanged { if (it.height > secondaryTileHeightPx) secondaryTileHeightPx = it.height }
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = adaptive.browseHorizontalPadding),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    secondaryTiles.chunked(2).forEach { rowTiles ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowTiles.forEach { tile ->
                                SecondaryPortalTile(
                                    tile = tile,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = secondaryTileMinHeight)
                                        .onSizeChanged { if (it.height > secondaryTileHeightPx) secondaryTileHeightPx = it.height }
                                )
                            }
                        }
                    }
                }
            }

            // Tier 3: Scannable horizontal shortcut strip + stateful FilterChip to expand full directory
            LazyRow(
                contentPadding = PaddingValues(horizontal = adaptive.browseHorizontalPadding),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item(key = "portal_directory_toggle") {
                    FilterChip(
                        selected = directoryExpanded,
                        onClick = { directoryExpanded = !directoryExpanded },
                        label = {
                            Text(
                                text = if (directoryExpanded) "收起目录" else "全部专题",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (directoryExpanded) FontWeight.Bold else FontWeight.SemiBold
                                )
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.GridView,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(16.dp)
                                    .rotate(directoryArrowRotation)
                            )
                        },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.primary,
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedTrailingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = directoryExpanded,
                            borderColor = MaterialTheme.colorScheme.outlineVariant
                        )
                    )
                }

                items(quickChips, key = { it.label }) { chip ->
                    AssistChip(
                        onClick = chip.onClick,
                        label = {
                            Text(
                                text = chip.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium)
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = chip.icon,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        shape = CircleShape,
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            leadingIconContentColor = MaterialTheme.colorScheme.primary
                        ),
                        border = AssistChipDefaults.assistChipBorder(
                            enabled = true,
                            borderColor = MaterialTheme.colorScheme.outlineVariant
                        )
                    )
                }
            }

            // Expandable full THBWiki directory built with official MD3E SegmentedListItem
            AnimatedVisibility(
                visible = directoryExpanded,
                enter = wikiExpandTransition(),
                exit = wikiCollapseTransition()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = adaptive.browseHorizontalPadding),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                ) {
                    fullDirectoryItems.forEachIndexed { index, item ->
                        SegmentedListItem(
                            onClick = item.onClick,
                            shapes = ListItemDefaults.segmentedShapes(
                                index = index,
                                count = fullDirectoryItems.size
                            ),
                            colors = ListItemDefaults.segmentedColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ),
                            leadingContent = {
                                Surface(
                                    shape = MaterialShapes.Cookie6Sided.toShape(),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = item.icon,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            },
                            supportingContent = {
                                Text(
                                    text = item.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            trailingContent = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            content = {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        )
                    }

                    Spacer(Modifier.height(6.dp))

                    // Verified core THBWiki categories panel (replacing removed nonexistent category links)
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = MaterialShapes.Cookie6Sided.toShape(),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Category,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "站点核心分类",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "按 THBWiki 实存核心分类直达词条与子分类树",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                coreCategories.forEach { cat ->
                                    AssistChip(
                                        onClick = { onOpenArticle(cat.categoryTitle) },
                                        label = {
                                            Text(
                                                text = cat.label,
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                            )
                                        },
                                        shape = CircleShape,
                                        colors = AssistChipDefaults.assistChipColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                            labelColor = MaterialTheme.colorScheme.onSurface
                                        ),
                                        border = AssistChipDefaults.assistChipBorder(
                                            enabled = true,
                                            borderColor = MaterialTheme.colorScheme.outlineVariant
                                        )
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

@Composable
private fun HeroPortalBentoCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    emblemShape: Shape,
    containerColor: Color,
    contentColor: Color,
    emblemColor: Color,
    onEmblemColor: Color,
    subLinks: List<PortalSubLink>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val cornerRadius by animateDpAsState(
        targetValue = if (pressed && !reduceMotion) 20.dp else 28.dp,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "heroPortalCornerMorph"
    )
    val cardShape = RoundedCornerShape(safeNonNegativeDp(cornerRadius))

    Surface(
        shape = cardShape,
        color = containerColor,
        modifier = modifier
            .heightIn(min = 160.dp)
            .expressivePressMotion(interactionSource, pressedScale = 0.972f)
            .clip(cardShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Subtle organic silhouette accent tucked in top-end corner
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 22.dp, y = (-20).dp)
                    .size(96.dp)
                    .clip(emblemShape)
                    .background(emblemColor.copy(alpha = 0.09f))
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = emblemShape,
                        color = emblemColor,
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = onEmblemColor,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = contentColor.copy(alpha = 0.72f),
                        modifier = Modifier.size(19.dp)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.80f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (subLinks.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        subLinks.forEach { link ->
                            val subInteraction = remember(link.label) { MutableInteractionSource() }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.74f),
                                modifier = Modifier
                                    .expressivePressMotion(subInteraction, pressedScale = 0.95f)
                                    .clip(CircleShape)
                                    .clickable(
                                        interactionSource = subInteraction,
                                        indication = ripple(),
                                        role = Role.Button,
                                        onClick = link.onClick
                                    )
                            ) {
                                Text(
                                    text = link.label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = contentColor,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SecondaryPortalTile(
    tile: SecondaryPortalTileData,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val cornerRadius by animateDpAsState(
        targetValue = if (pressed && !reduceMotion) 16.dp else 22.dp,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "secondaryPortalCornerMorph"
    )
    val tileShape = RoundedCornerShape(safeNonNegativeDp(cornerRadius))

    Surface(
        shape = tileShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier
            .heightIn(min = 76.dp)
            .expressivePressMotion(interactionSource, pressedScale = 0.974f)
            .clip(tileShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.Button,
                onClick = tile.onClick
            )
            .semantics { role = Role.Button }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Surface(
                shape = tile.badgeShape,
                color = tile.badgeContainer,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = tile.icon,
                        contentDescription = null,
                        tint = tile.badgeContent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = tile.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = tile.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
