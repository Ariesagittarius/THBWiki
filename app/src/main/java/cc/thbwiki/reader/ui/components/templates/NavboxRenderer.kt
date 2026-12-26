package cc.thbwiki.reader.ui.components.templates

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.NavboxGroup
import cc.thbwiki.reader.data.model.NavboxLink
import cc.thbwiki.reader.data.model.NavboxSection
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.components.wikiCollapseTransition
import cc.thbwiki.reader.ui.components.wikiExpandTransition
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage

/**
 * Material 3 Expressive hierarchical renderer for THBWiki `.navbox` templates.
 *
 * Preserves full multi-level structure (`官方角色导航` -> `官方游戏` -> `PC-98平台` / `Windows平台`
 * -> `东方灵异传` / `东方封魔录` ...; work navboxes -> `角色` / `剧情` / `音乐` / `符卡`),
 * above/below editorial notes, collapsible subgroup accordions, and current-page highlighting.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NavboxEditorialCard(
    group: NavboxGroup,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    var expanded by rememberSaveable(group.title, group.initialExpanded) {
        mutableStateOf(group.initialExpanded)
    }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "navboxChevron"
    )

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (expanded) 0.65f else 0.42f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Expressive Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Explore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = if (group.sections.size > 1) {
                        "${group.sections.size} 个分组 · ${group.totalLinkCount} 项"
                    } else {
                        "${group.totalLinkCount} 项词条"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!group.titleTargetPage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onWikiLinkClick(group.titleTargetPage) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "主条目",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = "打开主条目",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(rotation)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = wikiExpandTransition(),
                exit = wikiCollapseTransition()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        thickness = 0.5.dp
                    )

                    // Optional top navbox-image emblem / banner (e.g. 上海爱丽丝幻乐团 logo on 模板:资料概念导航)
                    if (!group.imageUrl.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(
                                0.75.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                AsyncImage(
                                    model = group.imageUrl,
                                    contentDescription = group.imageAlt.ifBlank { group.title },
                                    contentScale = ContentScale.Inside,
                                    modifier = Modifier
                                        .widthIn(max = 280.dp)
                                        .heightIn(max = 136.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            }
                        }
                    }

                    // Above editorial note
                    if (group.aboveSpans.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                                WikiRichText(
                                    spans = group.aboveSpans,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        lineHeight = (18f * fontScale).sp
                                    ),
                                    fontScale = fontScale,
                                    revealedHeimuIds = revealedHeimuIds,
                                    onToggleHeimu = onToggleHeimu,
                                    onWikiLinkClick = onWikiLinkClick,
                                    onRedLinkClick = onRedLinkClick,
                                    onExternalLinkClick = onExternalLinkClick,
                                    onFootnoteClick = onFootnoteClick
                                )
                            }
                        }
                    }

                    // Structured Sections
                    val sectionsToRender = if (group.sections.isNotEmpty()) {
                        group.sections
                    } else {
                        listOf(NavboxSection(links = group.links))
                    }

                    sectionsToRender.forEach { section ->
                        NavboxSectionView(
                            section = section,
                            depth = 0,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick
                        )
                    }

                    // Below editorial note
                    if (group.belowSpans.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                WikiRichText(
                                    spans = group.belowSpans,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    fontScale = fontScale,
                                    revealedHeimuIds = revealedHeimuIds,
                                    onToggleHeimu = onToggleHeimu,
                                    onWikiLinkClick = onWikiLinkClick,
                                    onRedLinkClick = onRedLinkClick,
                                    onExternalLinkClick = onExternalLinkClick,
                                    onFootnoteClick = onFootnoteClick
                                )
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
private fun NavboxSectionView(
    section: NavboxSection,
    depth: Int,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit
) {
    if (section.children.isNotEmpty()) {
        val containsCurrent = remember(section) { sectionContainsCurrentPage(section) }
        val totalCount = remember(section) { countSectionLinks(section) }

        val reduceMotion = LocalThbReduceMotion.current

        if (section.collapsible) {
            var subExpanded by rememberSaveable(section.label, depth) {
                mutableStateOf(!section.initiallyCollapsed || containsCurrent)
            }
            val subRotation by animateFloatAsState(
                targetValue = if (subExpanded) 180f else 0f,
                animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "navboxSubChevron"
            )
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(
                    1.dp,
                    if (containsCurrent) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { subExpanded = !subExpanded }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = section.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (containsCurrent) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = "$totalCount",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(18.dp)
                                .rotate(subRotation)
                        )
                    }
                    AnimatedVisibility(
                        visible = subExpanded,
                        enter = wikiExpandTransition(),
                        exit = wikiCollapseTransition()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                thickness = 0.5.dp
                            )
                            section.children.forEach { child ->
                                NavboxSectionView(
                                    section = child,
                                    depth = depth + 1,
                                    onWikiLinkClick = onWikiLinkClick,
                                    onRedLinkClick = onRedLinkClick
                                )
                            }
                        }
                    }
                }
            }
        } else if (depth == 0 && section.label.isNotBlank()) {
            // Level-1 MD3E grouped card wall (e.g. "基础概念" -> [东方, 制作方, 同人], "内容", "资料")
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(
                    0.75.dp,
                    if (containsCurrent) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.36f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 11.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.5.dp)
                                .height(15.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MaterialTheme.colorScheme.tertiary)
                        )
                        Text(
                            text = section.label,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier
                                .weight(1f)
                                .then(
                                    if (!section.labelTargetPage.isNullOrBlank()) {
                                        Modifier.clickable { onWikiLinkClick(section.labelTargetPage) }
                                    } else Modifier
                                )
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                        ) {
                            Text(
                                text = "$totalCount",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    section.children.forEach { child ->
                        NavboxSectionView(
                            section = child,
                            depth = depth + 1,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick
                        )
                    }
                }
            }
        } else {
            // Deeper non-collapsible category group
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (section.label.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 2.dp, start = 2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(14.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MaterialTheme.colorScheme.tertiary)
                        )
                        Text(
                            text = section.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = if (!section.labelTargetPage.isNullOrBlank()) {
                                Modifier.clickable { onWikiLinkClick(section.labelTargetPage) }
                            } else Modifier
                        )
                    }
                }
                section.children.forEach { child ->
                    NavboxSectionView(
                        section = child,
                        depth = depth + 1,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick
                    )
                }
            }
        }
        return
    }

    // Leaf Group Row (e.g. "东方灵异传" -> [博丽灵梦, 神玉, 魅魔...])
    if (section.links.isEmpty()) return
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (depth == 0) {
            MaterialTheme.colorScheme.surfaceContainerLowest
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f)
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (section.label.isNotBlank()) {
                val target = section.labelTargetPage
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.68f),
                    modifier = if (!target.isNullOrBlank()) {
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onWikiLinkClick(target) }
                    } else Modifier
                ) {
                    Text(
                        text = section.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                section.links.forEach { link ->
                    NavboxLinkChip(
                        link = link,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick
                    )
                }
            }
        }
    }
}

@Composable
private fun NavboxLinkChip(
    link: NavboxLink,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit
) {
    val containerColor = when {
        link.isCurrentPage -> MaterialTheme.colorScheme.primary
        link.isRedLink -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
    }
    val contentColor = when {
        link.isCurrentPage -> MaterialTheme.colorScheme.onPrimary
        link.isRedLink -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    val border = when {
        link.isCurrentPage -> null
        link.isRedLink -> BorderStroke(0.8.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f))
        else -> BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    }

    Surface(
        shape = RoundedCornerShape(11.dp),
        color = containerColor,
        border = border,
        modifier = Modifier
            .clip(RoundedCornerShape(11.dp))
            .then(
                if (link.isCurrentPage) {
                    Modifier
                } else {
                    Modifier.clickable {
                        if (link.isRedLink) onRedLinkClick(link.targetPage)
                        else onWikiLinkClick(link.targetPage)
                    }
                }
            )
    ) {
        Text(
            text = link.title,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (link.isCurrentPage) FontWeight.Bold else FontWeight.Medium
            ),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

private fun sectionContainsCurrentPage(section: NavboxSection): Boolean {
    if (section.links.any { it.isCurrentPage }) return true
    return section.children.any { sectionContainsCurrentPage(it) }
}

private fun countSectionLinks(section: NavboxSection): Int {
    return section.links.size + section.children.sumOf { countSectionLinks(it) }
}
