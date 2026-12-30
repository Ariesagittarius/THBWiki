package cc.thbwiki.reader.ui.components.templates

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.VolumeInfoEntry
import cc.thbwiki.reader.data.model.VolumePubRow
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.RatedImageGate
import cc.thbwiki.reader.ui.components.TouhouSparkleIcon
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.components.wikiDirectionalContentTransform
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

@Composable
fun VolumeInfoCatalogBlock(
    catalog: WikiBlock.VolumeInfoCatalog,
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
    if (catalog.volumes.isEmpty()) return

    if (catalog.volumes.size == 1) {
        VolumeInfoCard(
            entry = catalog.volumes.first(),
            fontScale = fontScale,
            revealedHeimuIds = revealedHeimuIds,
            onToggleHeimu = onToggleHeimu,
            onWikiLinkClick = onWikiLinkClick,
            onRedLinkClick = onRedLinkClick,
            onExternalLinkClick = onExternalLinkClick,
            onFootnoteClick = onFootnoteClick,
            onImageClick = onImageClick,
            modifier = modifier
        )
        return
    }

    var selectedIdx by rememberSaveable(catalog.volumes.size) { mutableIntStateOf(0) }
    var showAllVolumes by rememberSaveable(catalog.volumes.size) { mutableStateOf(false) }
    val safeIdx = selectedIdx.coerceIn(0, catalog.volumes.lastIndex)
    val reduceMotion = LocalThbReduceMotion.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec()
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
            ) {
                Text(
                    text = "共 ${catalog.volumes.size} 卷",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            FilledTonalToggleButton(
                checked = showAllVolumes,
                onCheckedChange = { showAllVolumes = it },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                modifier = Modifier.heightIn(min = 34.dp)
            ) {
                Icon(
                    imageVector = if (showAllVolumes) Icons.Rounded.ViewCarousel else Icons.Rounded.ViewAgenda,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (showAllVolumes) "单卷切换" else "展开全部",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        if (!showAllVolumes) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(catalog.volumes) { idx, vol ->
                    val active = idx == safeIdx
                    FilterChip(
                        selected = active,
                        onClick = { selectedIdx = idx },
                        label = {
                            Text(
                                text = vol.shortTabLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    )
                }
            }

            val forwardTransform = wikiDirectionalContentTransform(forward = true)
            val backwardTransform = wikiDirectionalContentTransform(forward = false)

            AnimatedContent(
                targetState = safeIdx,
                transitionSpec = {
                    if (targetState >= initialState) forwardTransform else backwardTransform
                },
                label = "volumeInfoSwitch"
            ) { idx ->
                VolumeInfoCard(
                    entry = catalog.volumes[idx],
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
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                catalog.volumes.forEach { entry ->
                    VolumeInfoCard(
                        entry = entry,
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
    }
}

@Composable
private fun VolumeInfoCard(
    entry: VolumeInfoEntry,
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
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            if (entry.coverImage != null || entry.specs.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    if (entry.coverImage != null) {
                        val cover = entry.coverImage
                        val coverInteraction = remember(cover.thumbnailUrl) { MutableInteractionSource() }
                        RatedImageGate(
                            imageKey = cover.fullUrl.ifBlank { cover.thumbnailUrl },
                            rating = cover.contentRating,
                            shape = MaterialTheme.shapes.small,
                            minHeight = 148.dp,
                            compact = true
                        ) {
                            AsyncImage(
                                model = cover.thumbnailUrl,
                                contentDescription = entry.title,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .width(116.dp)
                                    .heightIn(min = 148.dp, max = 186.dp)
                                    .expressivePressMotion(coverInteraction)
                                    .clip(MaterialTheme.shapes.small)
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .clickable(
                                        interactionSource = coverInteraction,
                                        indication = androidx.compose.material3.ripple()
                                    ) { onImageClick(cover) }
                            )
                        }
                    }
                    if (entry.specs.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "规格信息",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    thickness = 0.5.dp
                                )
                                entry.specs.forEach { spec ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = spec.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.width(56.dp)
                                        )
                                        Text(
                                            text = spec.value,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            if (entry.title.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                ) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            if (entry.rows.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                entry.rows.forEachIndexed { idx, row ->
                    if (row.isSubHeader) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, bottom = 4.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                WikiRichText(
                                    spans = row.subHeaderSpans,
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
                    } else {
                        if (idx > 0 && !entry.rows[idx - 1].isSubHeader) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                thickness = 0.5.dp
                            )
                        }
                        VolumePubRowItemView(
                            row = row,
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
private fun VolumePubRowItemView(
    row: VolumePubRow,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = row.label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(74.dp)
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (row.primarySpans.isNotEmpty()) {
                        WikiRichText(
                            spans = row.primarySpans,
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
                if (row.priceSpans.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)) {
                            WikiRichText(
                                spans = row.priceSpans,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = ThbCodeFontFamily,
                                    fontWeight = FontWeight.Medium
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
            if (row.dateText.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = row.dateText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
