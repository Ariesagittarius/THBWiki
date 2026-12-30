package cc.thbwiki.reader.ui.components.templates

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.InfoboxCellContent
import cc.thbwiki.reader.data.model.InfoboxGroupTone
import cc.thbwiki.reader.data.model.InfoboxRow
import cc.thbwiki.reader.data.model.InfoboxSubGroup
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.ui.components.ExpressiveExternalLinkChip
import cc.thbwiki.reader.ui.components.ExpressiveExternalLinkChipGroup
import cc.thbwiki.reader.ui.components.ExternalLinkExtractor
import cc.thbwiki.reader.data.music.MusicPlatformSearchHelper
import cc.thbwiki.reader.data.music.MusicSearchKind
import cc.thbwiki.reader.ui.components.LocalMusicSearchRequester
import cc.thbwiki.reader.ui.components.MusicSearchTonalPillButton
import cc.thbwiki.reader.ui.components.TouhouSparkleIcon
import cc.thbwiki.reader.ui.components.WikiBlockView
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.components.wikiCollapseTransition
import cc.thbwiki.reader.ui.components.wikiExpandTransition
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage

@Composable
fun InfoboxEditorialBlock(
    infobox: WikiBlock.Infobox,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val initialRows = remember(infobox.rows) { infobox.rows.take(6) }
    val extraRows = remember(infobox.rows) { if (infobox.rows.size > 6) infobox.rows.drop(6) else emptyList() }
    val onRequestMusicSearch = LocalMusicSearchRequester.current
    val musicSearchRequest = remember(infobox) { MusicPlatformSearchHelper.fromInfobox(infobox) }
    val reduceMotion = LocalThbReduceMotion.current
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "infoboxChevron"
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            if (infobox.title.isNotBlank() || (onRequestMusicSearch != null && musicSearchRequest != null)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (infobox.title.isNotBlank()) {
                        TouhouSparkleIcon(
                            size = 13.dp,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = infobox.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    if (onRequestMusicSearch != null && musicSearchRequest != null) {
                        Spacer(Modifier.width(8.dp))
                        MusicSearchTonalPillButton(
                            label = if (musicSearchRequest.kind == MusicSearchKind.ALBUM) "搜专辑" else "搜歌",
                            onClick = { onRequestMusicSearch(musicSearchRequest) }
                        )
                    }
                }
            }

            if (!infobox.imageUrl.isNullOrBlank()) {
                if (infobox.title.isNotBlank()) Spacer(Modifier.height(10.dp))
                val gImg = GalleryImage(
                    thumbnailUrl = infobox.imageUrl,
                    fullUrl = infobox.imageUrl,
                    caption = infobox.imageCaption,
                    contentRating = infobox.imageContentRating
                )
                val imgInteraction = remember { MutableInteractionSource() }
                cc.thbwiki.reader.ui.components.RatedImageGate(
                    imageKey = infobox.imageUrl,
                    rating = infobox.imageContentRating,
                    shape = MaterialTheme.shapes.small,
                    minHeight = 148.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AsyncImage(
                        model = infobox.imageUrl,
                        contentDescription = infobox.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .expressivePressMotion(imgInteraction)
                            .clip(MaterialTheme.shapes.small)
                            .clickable(
                                interactionSource = imgInteraction,
                                indication = androidx.compose.material3.ripple()
                            ) { onImageClick(gImg) }
                    )
                }
                if (infobox.imageCaption.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = infobox.imageCaption,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
            }

            if (infobox.title.isNotBlank() || !infobox.imageUrl.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
            }
            initialRows.forEachIndexed { index, row ->
                if (index > 0 && !row.isSectionHeader) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        thickness = 0.5.dp
                    )
                }
                InfoboxRowItemView(
                    row = row,
                    fontScale = fontScale,
                    revealedHeimuIds = revealedHeimuIds,
                    onToggleHeimu = onToggleHeimu,
                    onWikiLinkClick = onWikiLinkClick,
                    onRedLinkClick = onRedLinkClick,
                    onExternalLinkClick = onExternalLinkClick,
                    onFootnoteClick = onFootnoteClick,
                    onImageClick = onImageClick
                )
            }

            if (extraRows.isNotEmpty()) {
                AnimatedVisibility(
                    visible = expanded,
                    enter = wikiExpandTransition(),
                    exit = wikiCollapseTransition()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        extraRows.forEach { row ->
                            if (!row.isSectionHeader) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                    thickness = 0.5.dp
                                )
                            }
                            InfoboxRowItemView(
                                row = row,
                                fontScale = fontScale,
                                revealedHeimuIds = revealedHeimuIds,
                                onToggleHeimu = onToggleHeimu,
                                onWikiLinkClick = onWikiLinkClick,
                                onRedLinkClick = onRedLinkClick,
                                onExternalLinkClick = onExternalLinkClick,
                                onFootnoteClick = onFootnoteClick,
                                onImageClick = onImageClick
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                FilledTonalButton(
                    onClick = { expanded = !expanded },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .heightIn(min = 36.dp)
                ) {
                    Text(
                        text = if (expanded) "收起详情" else "展开全部 (${infobox.rows.size})",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(chevronRotation)
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoboxRowItemView(
    row: InfoboxRow,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit
) {
    if (row.isSectionHeader) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 4.dp),
            shape = MaterialTheme.shapes.extraSmall,
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.48f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                WikiRichText(
                    spans = row.valueSpans,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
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
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = row.label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(84.dp)
        )
        Spacer(Modifier.width(10.dp))
        if (row.valueBlocks.isNotEmpty()) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                row.valueBlocks.forEach { blk ->
                    WikiBlockView(
                        block = blk,
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick,
                        onImageClick = onImageClick
                    )
                }
            }
        } else {
            InfoboxValueCell(
                content = row.content,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun InfoboxValueCell(
    content: InfoboxCellContent,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    when (content) {
        is InfoboxCellContent.GroupedSections -> {
            InfoboxGroupedSectionsView(
                groups = content.groups,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is InfoboxCellContent.EndpointChips -> {
            InfoboxEndpointChipsView(
                content = content,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is InfoboxCellContent.NestedKeyValues -> {
            InfoboxNestedKeyValuesView(
                content = content,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }

        is InfoboxCellContent.Rich -> {
            WikiRichText(
                spans = content.spans,
                style = MaterialTheme.typography.bodyMedium,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = modifier
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InfoboxGroupedSectionsView(
    groups: List<InfoboxSubGroup>,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        groups.forEach { group ->
            val (pillBg, pillFg) = when (group.tone) {
                InfoboxGroupTone.ACTIVE -> cs.primaryContainer to cs.onPrimaryContainer
                InfoboxGroupTone.HISTORICAL -> cs.surfaceContainerHighest to cs.onSurfaceVariant
                InfoboxGroupTone.NEUTRAL -> cs.secondaryContainer to cs.onSecondaryContainer
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = pillBg
                ) {
                    Text(
                        text = group.title,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = pillFg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    group.items.forEach { itemSpans ->
                        InfoboxGroupEntityItem(
                            itemSpans = itemSpans,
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

@Composable
private fun InfoboxGroupEntityItem(
    itemSpans: List<WikiInlineSpan>,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit
) {
    val singleLink = itemSpans.singleOrNull() as? WikiInlineSpan.Link
    if (singleLink != null) {
        if (singleLink.isExternal) {
            val targetUrl = (singleLink.externalUrl ?: singleLink.targetPage).trim()
            val parsedLink = remember(targetUrl, singleLink.text) {
                ExternalLinkExtractor.classifyUrl(
                    url = targetUrl,
                    preferredLabel = singleLink.text
                )
            }
            ExpressiveExternalLinkChip(
                link = parsedLink,
                onExternalLinkClick = onExternalLinkClick,
                onWikiLinkClick = onWikiLinkClick
            )
        } else {
            InfoboxInternalEntityChip(
                link = singleLink,
                onClick = {
                    if (singleLink.isRedLink) {
                        onRedLinkClick(singleLink.targetPage)
                    } else {
                        onWikiLinkClick(singleLink.targetPage)
                    }
                }
            )
        }
        return
    }

    val approxLength = remember(itemSpans) {
        itemSpans.sumOf { span ->
            when (span) {
                is WikiInlineSpan.Text -> span.text.length
                is WikiInlineSpan.Link -> span.text.length
                is WikiInlineSpan.Ruby -> span.base.length
                is WikiInlineSpan.Heimu -> span.text.length
                is WikiInlineSpan.KeyCap -> span.text.length
                is WikiInlineSpan.Tooltip -> span.text.length
                else -> 4
            }
        }
    }

    if (approxLength <= 32) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f))
        ) {
            WikiRichText(
                spans = itemSpans,
                style = MaterialTheme.typography.labelMedium,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
            )
        }
    } else {
        WikiRichText(
            spans = itemSpans,
            style = MaterialTheme.typography.bodyMedium,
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

@Composable
private fun InfoboxInternalEntityChip(
    link: WikiInlineSpan.Link,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember(link.targetPage, link.text) { MutableInteractionSource() }
    val containerColor = if (link.isRedLink) {
        cs.surfaceContainerLow
    } else {
        cs.surfaceContainerHigh
    }
    val borderColor = if (link.isRedLink) {
        cs.error.copy(alpha = 0.30f)
    } else {
        cs.outlineVariant.copy(alpha = 0.55f)
    }
    val contentColor = if (link.isRedLink) {
        cs.error.copy(alpha = 0.76f)
    } else {
        cs.onSurface
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = BorderStroke(0.75.dp, borderColor),
        modifier = Modifier
            .expressivePressMotion(interaction, pressedScale = 0.96f)
            .clip(RoundedCornerShape(10.dp))
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClickLabel = "前往 ${link.text}",
                onClick = onClick
            )
    ) {
        Text(
            text = link.text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (link.isRedLink) FontWeight.Normal else FontWeight.Medium
            ),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun InfoboxEndpointChipsView(
    content: InfoboxCellContent.EndpointChips,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val parsedLinks = remember(content.endpoints) {
        ExternalLinkExtractor.fromEndpoints(content.endpoints)
    }
    if (content.trailingSpans.isEmpty()) {
        ExpressiveExternalLinkChipGroup(
            links = parsedLinks,
            onExternalLinkClick = onExternalLinkClick,
            onWikiLinkClick = onWikiLinkClick,
            maxCollapsedCount = 6,
            modifier = modifier
        )
    } else {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            ExpressiveExternalLinkChipGroup(
                links = parsedLinks,
                onExternalLinkClick = onExternalLinkClick,
                onWikiLinkClick = onWikiLinkClick,
                maxCollapsedCount = 6
            )
            WikiRichText(
                spans = content.trailingSpans,
                style = MaterialTheme.typography.bodySmall,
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

@Composable
private fun InfoboxNestedKeyValuesView(
    content: InfoboxCellContent.NestedKeyValues,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        content.entries.forEach { entry ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (entry.key.isNotBlank()) {
                    Text(
                        text = entry.key,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.widthIn(min = 44.dp, max = 76.dp)
                    )
                }
                if (entry.endpoints.isNotEmpty()) {
                    val parsedLinks = remember(entry.endpoints) {
                        ExternalLinkExtractor.fromEndpoints(entry.endpoints)
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ExpressiveExternalLinkChipGroup(
                            links = parsedLinks,
                            onExternalLinkClick = onExternalLinkClick,
                            onWikiLinkClick = onWikiLinkClick,
                            maxCollapsedCount = 4
                        )
                        if (entry.trailingSpans.isNotEmpty()) {
                            WikiRichText(
                                spans = entry.trailingSpans,
                                style = MaterialTheme.typography.bodySmall,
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
                } else {
                    WikiRichText(
                        spans = entry.valueSpans,
                        style = MaterialTheme.typography.bodyMedium,
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
