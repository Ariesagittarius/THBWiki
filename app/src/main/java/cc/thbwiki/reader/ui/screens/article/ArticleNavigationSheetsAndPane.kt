package cc.thbwiki.reader.ui.screens.article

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.model.NavboxGroup
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.model.buildCommentThreads
import cc.thbwiki.reader.ui.components.ExpressiveCategoryChip
import cc.thbwiki.reader.ui.components.FlowThreadCommentComposerBar
import cc.thbwiki.reader.ui.components.rememberSmoothBottomSheetNestedScroll

/**
 * Compact-screen Table of Contents bottom sheet with live active-section tracking.
 */
@Composable
internal fun ArticleTocBottomSheet(
    tocSections: List<WikiSection>,
    activeTocIndex: Int?,
    canEditSection: Boolean,
    onSelectSection: (sectionIndex: String, anchor: String, title: String) -> Unit,
    onEditSection: (sectionIndex: String, sectionTitle: String) -> Unit,
    onOpenComments: () -> Unit,
    onDismiss: () -> Unit
) {
    val minTocLevel = tocSections.minOfOrNull { it.level } ?: 1
    val currentTocIdx = activeTocIndex
    val activeSection = currentTocIdx?.let { tocSections.getOrNull(it) }
    val tocListState = rememberLazyListState()
    LaunchedEffect(currentTocIdx) {
        if (currentTocIdx != null && currentTocIdx in tocSections.indices) {
            tocListState.scrollToItem((currentTocIdx - 2).coerceAtLeast(0))
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "章节目录",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.weight(1f))
                Surface(
                    shape = CircleShape,
                    color = if (activeSection != null) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                ) {
                    Text(
                        text = if (activeSection != null) {
                            val num = activeSection.number.ifBlank { "${(currentTocIdx ?: 0) + 1}" }
                            "正在阅读 · $num ${activeSection.title}"
                        } else {
                            "正在阅读 · 导语"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (activeSection != null) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = 188.dp)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(
                state = tocListState,
                modifier = Modifier.nestedScroll(rememberSmoothBottomSheetNestedScroll()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                itemsIndexed(tocSections) { idx, sec ->
                    val depth = (sec.level - minTocLevel).coerceIn(0, 3)
                    val isTop = depth == 0
                    val isActive = idx == currentTocIdx
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .then(
                                if (isActive) {
                                    Modifier.background(
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f)
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .clickable {
                                onDismiss()
                                onSelectSection(sec.index, sec.anchor, sec.title)
                            }
                            .padding(
                                start = (12 + depth * 18).dp,
                                end = 12.dp,
                                top = if (isTop) 11.dp else 8.dp,
                                bottom = if (isTop) 11.dp else 8.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isActive) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(18.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                        }
                        Text(
                            text = sec.number.ifBlank { "${idx + 1}" },
                            style = if (isTop || isActive) {
                                MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                            } else {
                                MaterialTheme.typography.labelMedium
                            },
                            color = when {
                                isActive -> MaterialTheme.colorScheme.primary
                                isTop -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.tertiary
                            }
                        )
                        Text(
                            text = sec.title,
                            style = if (isTop || isActive) {
                                MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold
                                )
                            } else {
                                MaterialTheme.typography.bodyMedium
                            },
                            color = when {
                                isActive -> MaterialTheme.colorScheme.onSecondaryContainer
                                isTop -> MaterialTheme.colorScheme.onSurface
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isActive) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Text(
                                    text = "当前",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (canEditSection && sec.index.toIntOrNull()?.let { it > 0 } == true) {
                            IconButton(
                                onClick = {
                                    onDismiss()
                                    onEditSection(sec.index, sec.title)
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.EditNote,
                                    contentDescription = "编辑「${sec.title}」",
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onDismiss()
                                onOpenComments()
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "☆",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.width(34.dp)
                        )
                        Text(
                            text = "访客评论",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact-screen navbox & breadcrumb jump-trail bottom sheet.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ArticleNavboxBottomSheet(
    showBreadcrumbBar: Boolean,
    displayBreadcrumbs: List<BreadcrumbUiItem>,
    navboxes: List<NavboxGroup>,
    onDismissBreadcrumbs: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
        ) {
            if (showBreadcrumbBar) {
                Text(
                    text = "跳转路径",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
                ArticleBreadcrumbTrail(
                    items = displayBreadcrumbs.map { crumb ->
                        crumb.copy(
                            onClick = {
                                onDismiss()
                                crumb.onClick()
                            }
                        )
                    },
                    onDismiss = {
                        onDismissBreadcrumbs()
                        if (navboxes.isEmpty()) {
                            onDismiss()
                        }
                    },
                    contentPadding = PaddingValues(0.dp)
                )
                if (navboxes.isNotEmpty()) {
                    HorizontalDivider(
                        thickness = 0.6.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        modifier = Modifier.padding(vertical = 14.dp)
                    )
                } else {
                    Spacer(Modifier.height(20.dp))
                }
            }
            if (navboxes.isNotEmpty()) {
                Text(
                    text = "相关词条导航",
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(Modifier.height(12.dp))
                LazyColumn(
                    modifier = Modifier.nestedScroll(rememberSmoothBottomSheetNestedScroll()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(bottom = 28.dp)
                ) {
                    items(navboxes) { group ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = group.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                group.links.forEachIndexed { idx, link ->
                                    ExpressiveCategoryChip(
                                        label = link.title,
                                        useSecondary = idx % 2 == 0,
                                        onClick = {
                                            onDismiss()
                                            if (!link.isRedLink) onOpenArticle(link.targetPage)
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

/**
 * Lightweight Material 3 Expressive navigation breadcrumb trail for cross-page & same-page jumps.
 * Built strictly from standard Compose / Material 3 components (Row + LazyRow + CircleShape Surface + ChevronRight + Close).
 */
@Composable
internal fun ArticleBreadcrumbTrail(
    items: List<BreadcrumbUiItem>,
    onDismiss: () -> Unit,
    compact: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp),
    modifier: Modifier = Modifier
) {
    if (items.size < 2) return
    val rowState = rememberLazyListState()
    LaunchedEffect(items.size, items.lastOrNull()?.label) {
        val lastIdx = (items.size - 1).coerceAtLeast(0)
        rowState.animateScrollToItem(lastIdx)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        LazyRow(
            state = rowState,
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            itemsIndexed(
                items = items,
                key = { idx, item -> "${idx}_${item.label}" }
            ) { idx, item ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (idx > 0) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                            modifier = Modifier.size(if (compact) 14.dp else 15.dp)
                        )
                    }
                    if (item.isCurrent) {
                        Surface(
                            shape = CircleShape,
                            color = if (item.isSamePage) {
                                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.86f)
                            } else {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.84f)
                            }
                        ) {
                            Text(
                                text = item.label,
                                style = if (compact) {
                                    MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium)
                                } else {
                                    MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium)
                                },
                                color = if (item.isSamePage) {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .widthIn(max = if (compact) 120.dp else 136.dp)
                                    .padding(
                                        horizontal = if (compact) 9.dp else 11.dp,
                                        vertical = if (compact) 4.dp else 5.dp
                                    )
                            )
                        }
                    } else {
                        Surface(
                            onClick = item.onClick,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                width = 0.6.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                        ) {
                            Text(
                                text = item.label,
                                style = if (compact) {
                                    MaterialTheme.typography.labelSmall
                                } else {
                                    MaterialTheme.typography.labelMedium
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .widthIn(max = if (compact) 104.dp else 118.dp)
                                    .padding(
                                        horizontal = if (compact) 9.dp else 11.dp,
                                        vertical = if (compact) 4.dp else 5.dp
                                    )
                            )
                        }
                    }
                }
            }
        }
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(if (compact) 28.dp else 32.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "关闭路径面板",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size(if (compact) 15.dp else 16.dp)
            )
        }
    }
}

/**
 * Official Material 3 Adaptive Supporting Pane for Expanded/Large screens (>= 840dp).
 * Renders persistent, side-by-side TOC / Navboxes / Comments without obstructing the article body.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ArticleSupportingPane(
    title: String,
    pageId: Int,
    tocSections: List<WikiSection>,
    navboxes: List<NavboxGroup>,
    breadcrumbs: List<BreadcrumbUiItem>,
    onDismissBreadcrumbs: () -> Unit,
    commentsState: ArticleCommentsState,
    authState: AuthSessionState,
    onRefreshComments: () -> Unit,
    activeTab: Int,
    onActiveTabChange: (Int) -> Unit,
    onSectionClick: (index: String, anchor: String, title: String) -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onClosePane: () -> Unit
) {
    val popularComments = commentsState.popularComments
    val latestComments = commentsState.latestComments
    val isLoadingComments = commentsState.isLoadingComments
    val commentTabIndex = commentsState.commentTabIndex
    val isSubmittingComment = commentsState.isSubmittingComment

    val totalComments = latestComments.size.coerceAtLeast(popularComments.size)
    val tabLabels = listOf(
        "目录",
        "导航",
        if (totalComments > 0) "评论 $totalComments" else "评论"
    )
    val safeTab = activeTab.coerceIn(0, tabLabels.lastIndex)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxSize()
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            VerticalDivider(
                thickness = 0.8.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                        tabLabels.forEachIndexed { idx, label ->
                            SegmentedButton(
                                selected = safeTab == idx,
                                onClick = { onActiveTabChange(idx) },
                                shape = SegmentedButtonDefaults.itemShape(idx, tabLabels.size),
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                    IconButton(
                        onClick = onClosePane,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "收起侧边栏",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                when (safeTab) {
                    0 -> {
                        if (tocSections.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "本词条暂无章节目录",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            val minTocLevel = tocSections.minOfOrNull { it.level } ?: 1
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                contentPadding = PaddingValues(bottom = 24.dp)
                            ) {
                                itemsIndexed(tocSections) { idx, sec ->
                                    val depth = (sec.level - minTocLevel).coerceIn(0, 3)
                                    val isTop = depth == 0
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                onSectionClick(sec.index, sec.anchor, sec.title)
                                            }
                                            .padding(
                                                start = (10 + depth * 14).dp,
                                                end = 10.dp,
                                                top = if (isTop) 9.dp else 7.dp,
                                                bottom = if (isTop) 9.dp else 7.dp
                                            ),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = sec.number.ifBlank { "${idx + 1}" },
                                            style = if (isTop) {
                                                MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                            } else {
                                                MaterialTheme.typography.labelSmall
                                            },
                                            color = if (isTop) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.tertiary
                                            }
                                        )
                                        Text(
                                            text = sec.title,
                                            style = if (isTop) {
                                                MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                                            } else {
                                                MaterialTheme.typography.bodySmall
                                            },
                                            color = if (isTop) {
                                                MaterialTheme.colorScheme.onSurface
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        if (navboxes.isEmpty() && breadcrumbs.size < 2) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "本词条暂无关联导航",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                contentPadding = PaddingValues(bottom = 24.dp)
                            ) {
                                if (breadcrumbs.size >= 2) {
                                    item(key = "supporting_breadcrumbs") {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = "跳转路径",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            ArticleBreadcrumbTrail(
                                                items = breadcrumbs,
                                                onDismiss = onDismissBreadcrumbs,
                                                compact = true,
                                                contentPadding = PaddingValues(0.dp)
                                            )
                                            if (navboxes.isNotEmpty()) {
                                                HorizontalDivider(
                                                    thickness = 0.6.dp,
                                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                                    modifier = Modifier.padding(top = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                items(navboxes) { group ->
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = group.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            group.links.forEachIndexed { idx, link ->
                                                ExpressiveCategoryChip(
                                                    label = link.title,
                                                    useSecondary = idx % 2 == 0,
                                                    onClick = {
                                                        if (!link.isRedLink) onOpenArticle(link.targetPage)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .imePadding()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.End
                            ) {
                                if (pageId > 0) {
                                    IconButton(
                                        onClick = onRefreshComments,
                                        enabled = !isLoadingComments && !isSubmittingComment,
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = "刷新评论列表",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(4.dp))
                                }
                                if (popularComments.isNotEmpty() && latestComments.isNotEmpty()) {
                                    val subTabs = listOf("热门", "最新")
                                    SingleChoiceSegmentedButtonRow {
                                        subTabs.forEachIndexed { idx, label ->
                                            SegmentedButton(
                                                selected = commentTabIndex == idx,
                                                onClick = { commentsState.commentTabIndex = idx },
                                                shape = SegmentedButtonDefaults.itemShape(idx, subTabs.size),
                                                label = {
                                                    Text(
                                                        text = label,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            val showingPopular = when {
                                popularComments.isEmpty() -> false
                                latestComments.isEmpty() -> true
                                else -> commentTabIndex == 0
                            }
                            val shownThreads = remember(popularComments, latestComments, showingPopular) {
                                if (showingPopular) {
                                    buildCommentThreads(popularComments, extraRepliesPool = latestComments)
                                } else {
                                    buildCommentThreads(latestComments)
                                }
                            }
                            val supportingCommentsListState = rememberSaveable(
                                title,
                                "supporting_comments",
                                showingPopular,
                                saver = LazyListState.Saver
                            ) {
                                LazyListState()
                            }
                            var expandedThreadIds by rememberSaveable(title, showingPopular) {
                                mutableStateOf(emptyList<String>())
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            ) {
                                when {
                                    isLoadingComments -> {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 36.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            LoadingIndicator(color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                    shownThreads.isEmpty() -> {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 32.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "暂无访客评论，来发表第一条讨论吧",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    else -> {
                                        LazyColumn(
                                            state = supportingCommentsListState,
                                            contentPadding = PaddingValues(bottom = 12.dp)
                                        ) {
                                            itemsIndexed(shownThreads, key = { idx, t -> "${t.comment.id}_$idx" }) { idx, thread ->
                                                if (idx > 0) {
                                                    HorizontalDivider(
                                                        thickness = 0.6.dp,
                                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                                                    )
                                                }
                                                val isExpanded = thread.comment.id in expandedThreadIds
                                                CommentThreadItem(
                                                    thread = thread,
                                                    isExpanded = isExpanded,
                                                    onToggleExpand = {
                                                        expandedThreadIds = if (isExpanded) {
                                                            expandedThreadIds - thread.comment.id
                                                        } else {
                                                            expandedThreadIds + thread.comment.id
                                                        }
                                                    },
                                                    onUserClick = onOpenUserProfile,
                                                    onReplyClick = commentsState::handleReplyCommentClick
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(
                                thickness = 0.6.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                modifier = Modifier.padding(vertical = 8.dp)
                            )

                            FlowThreadCommentComposerBar(
                                pageId = pageId,
                                authState = authState,
                                draftText = commentsState.commentDraft,
                                onDraftChange = { commentsState.commentDraft = it },
                                replyTarget = commentsState.replyTargetComment,
                                onCancelReply = { commentsState.replyTargetComment = null },
                                isSubmitting = isSubmittingComment,
                                submitError = commentsState.commentSubmitError,
                                onDismissError = { commentsState.commentSubmitError = null },
                                onSubmit = commentsState::submitFlowThreadComment,
                                onRequestLogin = { commentsState.requestCommentLogin(null) },
                                inputFocusRequester = commentsState.commentInputFocusRequester
                            )
                        }
                    }
                }
            }
        }
    }
}
