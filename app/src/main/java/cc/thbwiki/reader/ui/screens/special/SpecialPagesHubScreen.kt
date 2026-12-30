package cc.thbwiki.reader.ui.screens.special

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.special.SpecialCatalogEntry
import cc.thbwiki.reader.data.special.SpecialCatalogGroup
import cc.thbwiki.reader.data.special.SpecialPagesCatalog
import cc.thbwiki.reader.ui.components.LocalEditingCapabilities
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import kotlinx.coroutines.launch
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Pure-native MD3E hub screen for `特殊:特殊页面` (`Special:SpecialPages`).
 *
 * Provides instant search across Chinese name, English canonical name, and descriptions,
 * horizontal group filter chips, and clear tonal badges distinguishing native in-app tools
 * from long-tail web-only pages.
 */
@Composable
fun SpecialPagesHubScreen(
    onBack: () -> Unit,
    onOpenSpecialTarget: (String) -> Unit,
    onOpenSitewideComments: () -> Unit = {},
    onOpenTemplateBrowser: () -> Unit = {},
    onOpenCreatePage: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val listState = rememberLazyListState()

    var query by rememberSaveable { mutableStateOf("") }
    var selectedGroupName by rememberSaveable { mutableStateOf("") }
    var nativeOnly by rememberSaveable { mutableStateOf(false) }

    val selectedGroup = remember(selectedGroupName) {
        SpecialCatalogGroup.entries.firstOrNull { it.name == selectedGroupName }
    }

    val filteredEntries = remember(query, selectedGroup, nativeOnly) {
        SpecialPagesCatalog.filterEntries(
            query = query,
            group = selectedGroup,
            nativeOnly = nativeOnly
        )
    }

    val groupedEntries = remember(filteredEntries) {
        SpecialCatalogGroup.entries.mapNotNull { group ->
            val items = filteredEntries.filter { it.group == group }
            if (items.isEmpty()) null else group to items
        }
    }

    val showBackToTop by remember {
        computedStateOf { listState.firstVisibleItemIndex >= 8 }
    }

    val subtitleText = remember(filteredEntries.size, query, selectedGroup, nativeOnly) {
        if (query.isBlank() && selectedGroup == null && !nativeOnly) {
            "原生适配 ${SpecialPagesCatalog.NATIVE_COUNT} 项 · 收录 ${SpecialPagesCatalog.ALL_ENTRIES.size} 项站内工具"
        } else {
            "匹配 ${filteredEntries.size} 项特殊页面"
        }
    }

    SpecialPageScaffold(
        title = "特殊页面",
        subtitle = subtitleText,
        onBack = onBack,
        modifier = modifier,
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
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "搜索中文名、英文名或功能简介（如 分类树 / ListFiles）",
                    leadingIcon = Icons.Rounded.Apps,
                    onSubmit = {}
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val allSelected = selectedGroup == null
                    FilterChip(
                        selected = allSelected,
                        onClick = { selectedGroupName = "" },
                        shape = CircleShape,
                        label = { Text("全部") },
                        leadingIcon = if (allSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(FilterChipDefaults.IconSize)
                                )
                            }
                        } else null
                    )

                    SpecialCatalogGroup.entries.forEach { group ->
                        val selected = selectedGroup == group
                        FilterChip(
                            selected = selected,
                            onClick = {
                                selectedGroupName = if (selected) "" else group.name
                            },
                            shape = CircleShape,
                            label = { Text(group.title) },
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

                    FilterChip(
                        selected = nativeOnly,
                        onClick = { nativeOnly = !nativeOnly },
                        shape = CircleShape,
                        label = { Text("仅看原生") },
                        leadingIcon = {
                            Icon(
                                imageVector = if (nativeOnly) Icons.Rounded.Check else Icons.Rounded.Verified,
                                contentDescription = null,
                                modifier = Modifier.size(FilterChipDefaults.IconSize)
                            )
                        }
                    )
                }
            }

            AnimatedContent(
                targetState = groupedEntries.isEmpty(),
                transitionSpec = {
                    if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                    else fadeIn() togetherWith fadeOut()
                },
                label = "specialPagesHubState",
                modifier = Modifier.weight(1f)
            ) { isEmpty ->
                if (isEmpty) {
                    SpecialEmptyStateCard(
                        icon = Icons.Rounded.SearchOff,
                        title = "未找到匹配的特殊页面",
                        description = "尝试更换关键词，或清空分组筛选查看全部站内工具。",
                        actionLabel = "重置筛选",
                        onAction = {
                            query = ""
                            selectedGroupName = ""
                            nativeOnly = false
                        },
                        modifier = Modifier.padding(horizontal = hPad)
                    )
                } else {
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
                        if (query.isBlank() && selectedGroup == null) {
                            item(key = "hub_hero_summary") {
                                SpecialHubHeroSummaryCard(
                                    nativeCount = SpecialPagesCatalog.NATIVE_COUNT,
                                    webCount = SpecialPagesCatalog.WEB_FALLBACK_COUNT,
                                    onOpenCreatePage = onOpenCreatePage,
                                    modifier = Modifier.padding(bottom = 10.dp)
                                )
                            }
                        }

                        groupedEntries.forEach { (group, entries) ->
                            item(key = "group_hdr_${group.name}") {
                                SpecialCatalogGroupHeader(
                                    group = group,
                                    count = entries.size,
                                    modifier = Modifier.padding(top = 10.dp, bottom = 6.dp)
                                )
                            }

                            itemsIndexed(
                                items = entries,
                                key = { _, item -> "entry_${item.id}" }
                            ) { idx, entry ->
                                SpecialCatalogEntryRow(
                                    entry = entry,
                                    index = idx,
                                    count = entries.size,
                                    onClick = {
                                        when (entry.canonicalTarget) {
                                            SpecialPagesCatalog.GADGET_SITEWIDE_COMMENTS_TARGET -> onOpenSitewideComments()
                                            SpecialPagesCatalog.GADGET_TEMPLATE_BROWSER_TARGET -> onOpenTemplateBrowser()
                                            else -> onOpenSpecialTarget(entry.canonicalTarget)
                                        }
                                    }
                                )
                            }
                        }

                        item(key = "hub_bottom_spacer") {
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpecialHubHeroSummaryCard(
    nativeCount: Int,
    webCount: Int,
    onOpenCreatePage: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.68f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    shape = MaterialShapes.SoftBurst.toShape(),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Apps,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(23.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "THBWiki 原生特殊页面中心",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "已内置 $nativeCount 项零 WebView 原生页面与定向能力；另保留 $webCount 项长尾网页版入口供按需访问。",
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }
            }
            val createCallback = if (LocalEditingCapabilities.current.canCreatePages) onOpenCreatePage else null
            if (createCallback != null) {
                Surface(
                    onClick = createCallback,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.NoteAdd,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "新建页面",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpecialCatalogGroupHeader(
    group: SpecialCatalogGroup,
    count: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(30.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = groupIcon(group),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = group.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = group.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        SpecialTonalBadge(
            text = "$count 项",
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SpecialCatalogEntryRow(
    entry: SpecialCatalogEntry,
    index: Int,
    count: Int,
    onClick: () -> Unit
) {
    val containerColor = if (entry.isNative) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val border = if (!entry.isNative) {
        BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    } else {
        null
    }

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = containerColor,
        border = border
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = entry.chineseName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    when {
                        entry.isSiteGadget -> {
                            SpecialTonalBadge(
                                text = "站内小工具",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.9f),
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        entry.isNative -> {
                            SpecialTonalBadge(
                                text = "原生支持",
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        else -> {
                            SpecialTonalBadge(
                                text = "网页版",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Text(
                    text = entry.customCodeLabel ?: "Special:${entry.englishName}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = ThbCodeFontFamily,
                        fontSize = 11.sp
                    ),
                    color = if (entry.isSiteGadget) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.82f)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = entry.description,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = if (entry.isNative) {
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight
                } else {
                    Icons.AutoMirrored.Rounded.OpenInNew
                },
                contentDescription = if (entry.isNative) "进入${entry.chineseName}" else "前往网页版${entry.chineseName}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun groupIcon(group: SpecialCatalogGroup): ImageVector = when (group) {
    SpecialCatalogGroup.BROWSE_INDEX -> Icons.Rounded.Explore
    SpecialCatalogGroup.RECENT_LOGS -> Icons.Rounded.History
    SpecialCatalogGroup.MEDIA_FILES -> Icons.Rounded.Collections
    SpecialCatalogGroup.RANKINGS_MAINTENANCE -> Icons.Rounded.Leaderboard
    SpecialCatalogGroup.USER_PERSONAL -> Icons.Rounded.Person
    SpecialCatalogGroup.SITE_TECH -> Icons.Rounded.BarChart
}
