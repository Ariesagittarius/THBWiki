package cc.thbwiki.reader.ui.components.templates

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.components.WikiBlockView
import cc.thbwiki.reader.ui.components.WikiRichText

/**
 * Decoupled renderer for MediaWiki `.mw-collapsible` blocks.
 * Supports arbitrary nesting depth (e.g. `游戏作品` -> `东方永夜抄` -> `Stage 3`) with clean
 * visual hierarchy and clickable rich titles while preserving the top-level Material 3 style.
 */
@Composable
fun CollapsibleEditorialRow(
    collapsible: WikiBlock.Collapsible,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier,
    nestedDepth: Int = 0
) {
    var expanded by rememberSaveable(collapsible.title, collapsible.initiallyCollapsed, nestedDepth) {
        mutableStateOf(!collapsible.initiallyCollapsed)
    }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "collapsibleChevron"
    )
    val isNested = nestedDepth > 0

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(if (isNested) 10.dp else 12.dp))
                .background(
                    if (isNested) {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    }
                )
                .clickable { expanded = !expanded }
                .padding(
                    horizontal = if (isNested) 10.dp else 14.dp,
                    vertical = if (isNested) 7.dp else 11.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                if (collapsible.titleSpans.isNotEmpty()) {
                    WikiRichText(
                        spans = collapsible.titleSpans,
                        style = if (isNested) {
                            MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                        } else {
                            MaterialTheme.typography.titleSmall
                        },
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick
                    )
                } else {
                    Text(
                        text = collapsible.title,
                        style = if (isNested) {
                            MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                        } else {
                            MaterialTheme.typography.titleSmall
                        },
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "收起" else "展开",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(if (isNested) 18.dp else 22.dp)
                    .rotate(rotation)
            )
        }
        val nestedRailColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
            exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut()
        ) {
            // Draw the nested 2.dp accent rail via drawBehind instead of Row(IntrinsicSize.Min)
            // so arbitrary child blocks (including SubcomposeLayout/DataTable/Timeline) never throw
            // IllegalStateException on intrinsic measurement.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        top = if (isNested) 6.dp else 10.dp,
                        bottom = if (isNested) 4.dp else 6.dp,
                        start = if (isNested) 4.dp else 0.dp
                    )
                    .then(
                        if (isNested) {
                            Modifier
                                .drawBehind {
                                    val barW = 2.dp.toPx()
                                    val radius = barW / 2f
                                    drawRoundRect(
                                        color = nestedRailColor,
                                        topLeft = Offset.Zero,
                                        size = Size(barW, size.height),
                                        cornerRadius = CornerRadius(radius, radius)
                                    )
                                }
                                .padding(start = 10.dp)
                        } else {
                            Modifier
                        }
                    ),
                verticalArrangement = Arrangement.spacedBy(if (isNested) 6.dp else 10.dp)
            ) {
                collapsible.blocks.forEach { inner ->
                    if (inner is WikiBlock.Collapsible) {
                        CollapsibleEditorialRow(
                            collapsible = inner,
                            fontScale = fontScale,
                            revealedHeimuIds = revealedHeimuIds,
                            onToggleHeimu = onToggleHeimu,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onFootnoteClick = onFootnoteClick,
                            onImageClick = onImageClick,
                            nestedDepth = nestedDepth + 1
                        )
                    } else {
                        WikiBlockView(
                            block = inner,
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
}
