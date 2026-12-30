package cc.thbwiki.reader.ui.components

import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import cc.thbwiki.reader.data.model.TimelineBar
import cc.thbwiki.reader.data.model.TimelineLegendItem
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import kotlin.math.roundToInt
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Pure-native Material 3 Expressive renderer for `模板:图形时间轴` / `模板:官方作品时间轴`
 * (`WikiBlock.GraphicalTimeline`).
 *
 * Features:
 * - Coordinate-normalized vertical axis & multi-lane bar layout with zero clipping of thin-bar labels.
 * - Dark-mode adaptive dividers (`outlineVariant`) and WCAG luminance-checked label ink.
 * - Interactive legend filter chips (tap to spotlight a series, tap again to clear; direct wiki-link jump).
 * - Tappable side-lane strips that reveal their bound series name and wiki jump button.
 * - Optional full-screen zoomable/scrollable dialog for comfortable exploration of tall timelines.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WikiGraphicalTimelineBlock(
    timeline: WikiBlock.GraphicalTimeline,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedLegendIndex by remember(timeline) { mutableIntStateOf(-1) }
    var showFullscreen by remember(timeline) { mutableStateOf(false) }

    val badgeShape = MaterialShapes.Cookie6Sided.toShape()

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Editorial Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = badgeShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Timeline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    if (timeline.titleSpans.isNotEmpty()) {
                        WikiRichText(
                            spans = timeline.titleSpans,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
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
                            text = timeline.titlePlain.ifBlank { "图形时间轴" },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    val tickSpanLabel = remember(timeline.ticks) {
                        val majors = timeline.ticks.filter { it.isMajor && it.label.isNotBlank() }
                        if (majors.size >= 2) {
                            "${majors.last().label} — ${majors.first().label} · ${timeline.bars.count { !it.isDivider }} 项"
                        } else {
                            "${timeline.bars.count { !it.isDivider }} 项时间轴记录"
                        }
                    }
                    Text(
                        text = tickSpanLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FilledTonalIconButton(
                    onClick = { showFullscreen = true },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInFull,
                        contentDescription = "全屏查看时间轴",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // 2. Interactive Legend Filter Chips
            if (timeline.legendItems.isNotEmpty()) {
                TimelineLegendChipFlow(
                    legendItems = timeline.legendItems,
                    selectedIndex = selectedLegendIndex,
                    onSelectIndex = { idx ->
                        selectedLegendIndex = if (selectedLegendIndex == idx) -1 else idx
                    },
                    onOpenTarget = onWikiLinkClick
                )
            }

            // Active legend spotlight banner (when a side-lane strip or legend chip is selected)
            val activeLegend = timeline.legendItems.getOrNull(selectedLegendIndex)
            CapturedAnimatedVisibility(visible = activeLegend != null) {
                activeLegend?.let { item ->
                    val swatchColor = parseHexColorOrNull(item.colorHex) ?: MaterialTheme.colorScheme.primary
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor)
                            )
                            Text(
                                text = "已高亮：${item.labelPlain}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (!item.primaryTargetPage.isNullOrBlank()) {
                                TextButton(
                                    onClick = { onWikiLinkClick(item.primaryTargetPage) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    modifier = Modifier.height(28.dp)
                                ) {
                                    Text(
                                        text = "查看词条",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = { selectedLegendIndex = -1 },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "清除高亮",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 3. Coordinate-Normalized Timeline Canvas + Interactive Overlay
            val canvasHeightDp = remember(timeline.scaleHeightEm) {
                (timeline.scaleHeightEm * 16.0f).coerceIn(360f, 1780f).dp
            }
            TimelineChartViewport(
                timeline = timeline,
                canvasHeight = canvasHeightDp,
                selectedLegendIndex = selectedLegendIndex,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onSelectLegend = { idx ->
                    selectedLegendIndex = if (selectedLegendIndex == idx) -1 else idx
                },
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick
            )

            // 4. Footer Caption
            if (timeline.captionSpans.isNotEmpty()) {
                HorizontalDivider(
                    thickness = 0.6.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
                WikiRichText(
                    spans = timeline.captionSpans,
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

    // Optional Full-Screen Interactive Timeline Dialog
    if (showFullscreen) {
        val dialogProperties = rememberThbDialogProperties(
            usePlatformDefaultWidth = false,
            blurBehindRadius = 18.dp
        )
        Dialog(
            onDismissRequest = { showFullscreen = false },
            properties = dialogProperties
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxSize()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Timeline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = timeline.titlePlain.ifBlank { "图形时间轴" },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { showFullscreen = false }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "关闭全屏"
                            )
                        }
                    }
                    HorizontalDivider(
                        thickness = 0.6.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (timeline.legendItems.isNotEmpty()) {
                            TimelineLegendChipFlow(
                                legendItems = timeline.legendItems,
                                selectedIndex = selectedLegendIndex,
                                onSelectIndex = { idx ->
                                    selectedLegendIndex = if (selectedLegendIndex == idx) -1 else idx
                                },
                                onOpenTarget = { target ->
                                    showFullscreen = false
                                    onWikiLinkClick(target)
                                }
                            )
                        }
                        val fullCanvasHeight = remember(timeline.scaleHeightEm) {
                            (timeline.scaleHeightEm * 19.0f).coerceIn(480f, 2240f).dp
                        }
                        TimelineChartViewport(
                            timeline = timeline,
                            canvasHeight = fullCanvasHeight,
                            selectedLegendIndex = selectedLegendIndex,
                            fontScale = fontScale,
                            revealedHeimuIds = revealedHeimuIds,
                            onToggleHeimu = onToggleHeimu,
                            onSelectLegend = { idx ->
                                selectedLegendIndex = if (selectedLegendIndex == idx) -1 else idx
                            },
                            onWikiLinkClick = { target ->
                                showFullscreen = false
                                onWikiLinkClick(target)
                            },
                            onRedLinkClick = onRedLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onFootnoteClick = onFootnoteClick
                        )
                        if (timeline.captionSpans.isNotEmpty()) {
                            WikiRichText(
                                spans = timeline.captionSpans,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                fontScale = fontScale,
                                revealedHeimuIds = revealedHeimuIds,
                                onToggleHeimu = onToggleHeimu,
                                onWikiLinkClick = { target ->
                                    showFullscreen = false
                                    onWikiLinkClick(target)
                                },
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimelineLegendChipFlow(
    legendItems: List<TimelineLegendItem>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    onOpenTarget: (String) -> Unit
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        legendItems.forEachIndexed { idx, item ->
            val isSelected = selectedIndex == idx
            val isDark = LocalThbDarkTheme.current
            val rawSwatch = parseHexColorOrNull(item.colorHex) ?: MaterialTheme.colorScheme.primary
            val swatchColor = harmonizeTimelineColor(rawSwatch, isDark)
            val chipInteraction = remember(idx, item.labelPlain) { MutableInteractionSource() }
            Surface(
                shape = CircleShape,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.8f)
                },
                border = BorderStroke(
                    width = if (isSelected) 1.dp else 0.6.dp,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    }
                ),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = chipInteraction,
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClick = { onSelectIndex(idx) }
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .border(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), CircleShape)
                    )
                    Text(
                        text = item.labelPlain,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private data class PositionedLabeledBar(
    val bar: TimelineBar,
    val rawCenterYPx: Float,
    val adjustedCenterYPx: Float,
    val barHeightPx: Float
)

@Composable
private fun TimelineChartViewport(
    timeline: WikiBlock.GraphicalTimeline,
    canvasHeight: Dp,
    selectedLegendIndex: Int,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onSelectLegend: (Int) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit
) {
    val isDark = LocalThbDarkTheme.current
    val density = LocalDensity.current
    val axisColor = MaterialTheme.colorScheme.outlineVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.28f else 0.38f)
    val minorTickColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.5f else 0.65f)
    val onSurface = MaterialTheme.colorScheme.onSurface
    val fallbackBarColor = MaterialTheme.colorScheme.primaryContainer
    val verticalPaddingDp = 16.dp
    val scaleColumnWidth = if (timeline.ticks.any { it.label.length >= 4 }) 54.dp else 44.dp

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = verticalPaddingDp, bottom = verticalPaddingDp, start = 6.dp, end = 10.dp)
                .height(canvasHeight)
        ) {
            // Left Scale Axis Column (Box + fixed canvasHeight avoids SubcomposeLayout intrinsic crash)
            if (timeline.ticks.isNotEmpty()) {
                val heightPx = with(density) { canvasHeight.toPx() }.coerceAtLeast(1f)
                Box(
                    modifier = Modifier
                        .width(scaleColumnWidth)
                        .fillMaxHeight()
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        // Main vertical axis line on the right edge
                        val axisX = size.width - 1.dp.toPx()
                        drawLine(
                            color = axisColor,
                            start = Offset(axisX, 0f),
                            end = Offset(axisX, size.height),
                            strokeWidth = 1.2.dp.toPx()
                        )
                        timeline.ticks.forEach { tick ->
                            val y = (tick.positionFraction * size.height).coerceIn(0f, size.height)
                            val tickLen = if (tick.isMajor) 7.dp.toPx() else 4.dp.toPx()
                            drawLine(
                                color = if (tick.isMajor) axisColor else minorTickColor,
                                start = Offset(axisX - tickLen, y),
                                end = Offset(axisX, y),
                                strokeWidth = if (tick.isMajor) 1.2.dp.toPx() else 0.9.dp.toPx()
                            )
                        }
                    }

                    timeline.ticks.filter { it.isMajor && it.label.isNotBlank() }.forEach { tick ->
                        val yPx = (tick.positionFraction * heightPx).roundToInt()
                        val halfTextPx = with(density) { 8.dp.roundToPx() }
                        Text(
                            text = tick.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = ThbCodeFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.5.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.End,
                            modifier = Modifier
                                .width(scaleColumnWidth - 10.dp)
                                .offset { IntOffset(0, (yPx - halfTextPx).coerceIn(-halfTextPx, heightPx.roundToInt())) }
                        )
                    }
                }
            }

            // Main Timeline Area (Box + onSizeChanged avoids SubcomposeLayout intrinsic crash)
            var measuredAreaWidthPx by remember(timeline) { mutableIntStateOf(0) }
            val fallbackAreaWidthPx = with(density) { 260.dp.toPx() }
            val areaHeightPx = with(density) { canvasHeight.toPx() }.coerceAtLeast(1f)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = 6.dp)
                    .onSizeChanged { measuredAreaWidthPx = it.width }
            ) {
                val areaWidthPx = (if (measuredAreaWidthPx > 0) measuredAreaWidthPx.toFloat() else fallbackAreaWidthPx)
                    .coerceAtLeast(1f)
                val minBarHeightPx = with(density) { 4.dp.toPx() }
                val minLabelGapPx = with(density) { 27.dp.toPx() }
                val tallBarThresholdPx = with(density) { 26.dp.toPx() }

                val unlabeledBars = remember(timeline.bars) {
                    timeline.bars.filter { !it.isDivider && it.labelPlain.isBlank() }
                }
                val dividerBars = remember(timeline.bars) {
                    timeline.bars.filter { it.isDivider }
                }

                // Compute collision-free vertical positions for labeled bars sharing overlapping X ranges
                val positionedLabeledBars = remember(timeline.bars, areaHeightPx, minLabelGapPx) {
                    val sorted = timeline.bars
                        .filter { !it.isDivider && it.labelPlain.isNotBlank() }
                        .sortedBy { it.topFraction + it.heightFraction * 0.5f }
                    val placed = mutableListOf<PositionedLabeledBar>()
                    for (bar in sorted) {
                        val rawCenter = ((bar.topFraction + bar.heightFraction * 0.5f) * areaHeightPx)
                            .coerceIn(0f, areaHeightPx)
                        val barH = (bar.heightFraction * areaHeightPx).coerceAtLeast(minBarHeightPx)
                        var adjCenter = rawCenter
                        for (prev in placed) {
                            val horizOverlap = bar.leftFraction < (prev.bar.leftFraction + prev.bar.widthFraction) &&
                                (bar.leftFraction + bar.widthFraction) > prev.bar.leftFraction
                            if (horizOverlap && (adjCenter - prev.adjustedCenterYPx) < minLabelGapPx) {
                                adjCenter = prev.adjustedCenterYPx + minLabelGapPx
                            }
                        }
                        adjCenter = adjCenter.coerceIn(13f, (areaHeightPx - 13f).coerceAtLeast(13f))
                        placed += PositionedLabeledBar(
                            bar = bar,
                            rawCenterYPx = rawCenter,
                            adjustedCenterYPx = adjCenter,
                            barHeightPx = barH
                        )
                    }
                    placed
                }

                // Layer 1: Subtle major-tick gridlines, harmonized vertical span ribbons,
                //          clean milestone hairlines + anchor dots (never slicing through text),
                //          and soft editorial tall blocks.
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Subtle horizontal major-tick gridlines
                    timeline.ticks.filter { it.isMajor }.forEach { tick ->
                        val y = (tick.positionFraction * size.height).coerceIn(0f, size.height)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 0.65.dp.toPx()
                        )
                    }

                    // Draw unlabelled continuous vertical span ribbons with harmonized palette & pill caps
                    unlabeledBars.forEach { bar ->
                        val isSelected = selectedLegendIndex >= 0 && bar.legendIndex == selectedLegendIndex
                        val isDimmed = selectedLegendIndex >= 0 && bar.legendIndex != selectedLegendIndex
                        val barAlpha = when {
                            isSelected -> 0.96f
                            isDimmed -> 0.14f
                            else -> if (isDark) 0.78f else 0.72f
                        }
                        val rawColor = parseHexColorOrNull(bar.backgroundColorHex) ?: fallbackBarColor
                        val fillColor = harmonizeTimelineColor(rawColor, isDark).copy(alpha = barAlpha)
                        val left = bar.leftFraction * size.width
                        val top = bar.topFraction * size.height
                        val width = (bar.widthFraction * size.width).coerceAtLeast(4.dp.toPx())
                        val height = (bar.heightFraction * size.height).coerceAtLeast(minBarHeightPx)
                        val radius = (width * 0.5f).coerceAtMost(6.dp.toPx())
                        drawRoundRect(
                            color = fillColor,
                            topLeft = Offset(left, top),
                            size = Size(width, height),
                            cornerRadius = CornerRadius(radius, radius)
                        )
                    }

                    // Draw labeled event bars:
                    // - Tall blocks (>= 26dp): soft tonal surface + crisp 3dp left accent stripe
                    // - Point/thin milestones (< 26dp): sleek 1.6dp horizontal hairline + anchor dot
                    //   (label pill sits cleanly above/over it with opaque surface, never struck through)
                    positionedLabeledBars.forEach { item ->
                        val bar = item.bar
                        val isDimmed = selectedLegendIndex >= 0 &&
                            bar.legendIndex != selectedLegendIndex &&
                            bar.legendIndex >= 0
                        val rawColor = parseHexColorOrNull(bar.backgroundColorHex) ?: fallbackBarColor
                        val accentColor = harmonizeTimelineColor(rawColor, isDark)
                        val left = bar.leftFraction * size.width
                        val width = (bar.widthFraction * size.width).coerceAtLeast(14.dp.toPx())
                        val rawTop = bar.topFraction * size.height
                        val rawH = bar.heightFraction * size.height

                        if (item.barHeightPx >= tallBarThresholdPx) {
                            val blockAlpha = if (isDimmed) 0.08f else if (isDark) 0.24f else 0.16f
                            val stripeAlpha = if (isDimmed) 0.22f else 0.90f
                            val stripeW = 3.dp.toPx()
                            drawRoundRect(
                                color = accentColor.copy(alpha = blockAlpha),
                                topLeft = Offset(left, rawTop),
                                size = Size(width, rawH),
                                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                            )
                            drawRoundRect(
                                color = accentColor.copy(alpha = stripeAlpha),
                                topLeft = Offset(left, rawTop + 2.dp.toPx()),
                                size = Size(stripeW, (rawH - 4.dp.toPx()).coerceAtLeast(4.dp.toPx())),
                                cornerRadius = CornerRadius(stripeW * 0.5f, stripeW * 0.5f)
                            )
                        } else {
                            val lineAlpha = if (isDimmed) 0.18f else if (isDark) 0.68f else 0.58f
                            val dotAlpha = if (isDimmed) 0.22f else 0.95f
                            val y = item.rawCenterYPx.coerceIn(0f, size.height)
                            val lineStroke = 1.6.dp.toPx()
                            drawLine(
                                color = accentColor.copy(alpha = lineAlpha),
                                start = Offset(left, y),
                                end = Offset((left + width).coerceAtMost(size.width), y),
                                strokeWidth = lineStroke
                            )
                            drawCircle(
                                color = accentColor.copy(alpha = dotAlpha),
                                radius = 3.2.dp.toPx(),
                                center = Offset(left, y)
                            )
                            // Subtle leader tick if collision-avoidance nudged the pill away from rawCenterYPx
                            val deltaY = item.adjustedCenterYPx - y
                            if (kotlin.math.abs(deltaY) > 4.dp.toPx()) {
                                drawLine(
                                    color = accentColor.copy(alpha = lineAlpha * 0.7f),
                                    start = Offset(left, y),
                                    end = Offset(left, item.adjustedCenterYPx),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                        }
                    }

                    // Draw vertical lane dividers (adapted to theme outlineVariant so dark mode looks crisp)
                    dividerBars.forEach { div ->
                        val x = ((div.leftFraction + div.widthFraction * 0.5f) * size.width)
                            .coerceIn(0f, size.width)
                        val top = div.topFraction * size.height
                        val bottom = ((div.topFraction + div.heightFraction) * size.height)
                            .coerceIn(top, size.height)
                        drawLine(
                            color = axisColor.copy(alpha = if (isDark) 0.52f else 0.62f),
                            start = Offset(x, top),
                            end = Offset(x, bottom),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                }

                // Layer 2: Clickable hit targets for side-lane strips bound to a legend item
                unlabeledBars.filter { it.legendIndex >= 0 }.forEach { bar ->
                    val leftPx = (bar.leftFraction * areaWidthPx).roundToInt()
                    val topPx = (bar.topFraction * areaHeightPx).roundToInt()
                    val widthDp = with(density) {
                        (bar.widthFraction * areaWidthPx).coerceAtLeast(12.dp.toPx()).toDp()
                    }
                    val heightDp = with(density) {
                        (bar.heightFraction * areaHeightPx).coerceAtLeast(16.dp.toPx()).toDp()
                    }
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(leftPx, topPx) }
                            .size(width = widthDp, height = heightDp)
                            .clickable(
                                interactionSource = remember(bar.id) { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = { onSelectLegend(bar.legendIndex) }
                            )
                    )
                }

                // Layer 3: Clean MD3E Floating Pill Badges for point milestones & crisp inset text for tall blocks
                val halfLabelHeightPx = with(density) { 11.dp.roundToPx() }
                val pillSurfaceColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.96f)
                positionedLabeledBars.forEach { item ->
                    val bar = item.bar
                    val isDimmed = selectedLegendIndex >= 0 &&
                        bar.legendIndex != selectedLegendIndex &&
                        bar.legendIndex >= 0
                    val leftPx = (bar.leftFraction * areaWidthPx).roundToInt()
                    val maxWidthDp = with(density) {
                        (bar.widthFraction * areaWidthPx).coerceAtLeast(96.dp.toPx()).toDp()
                    }
                    val isTallBlock = item.barHeightPx >= tallBarThresholdPx
                    val rawColor = parseHexColorOrNull(bar.backgroundColorHex) ?: fallbackBarColor
                    val accentColor = harmonizeTimelineColor(rawColor, isDark)

                    if (isTallBlock) {
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(leftPx + with(density) { 6.dp.roundToPx() }, (item.adjustedCenterYPx - halfLabelHeightPx).roundToInt()) }
                                .widthIn(max = (maxWidthDp - 8.dp).coerceAtLeast(56.dp))
                                .alpha(if (isDimmed) 0.28f else 1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            TimelineBarLabelText(
                                bar = bar,
                                textColor = onSurface,
                                fontScale = fontScale,
                                revealedHeimuIds = revealedHeimuIds,
                                onToggleHeimu = onToggleHeimu,
                                onWikiLinkClick = onWikiLinkClick,
                                onRedLinkClick = onRedLinkClick,
                                onExternalLinkClick = onExternalLinkClick,
                                onFootnoteClick = onFootnoteClick
                            )
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = pillSurfaceColor,
                            border = BorderStroke(0.75.dp, accentColor.copy(alpha = if (isDark) 0.55f else 0.45f)),
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        (leftPx + with(density) { 6.dp.roundToPx() }).coerceAtLeast(0),
                                        (item.adjustedCenterYPx - halfLabelHeightPx).roundToInt()
                                    )
                                }
                                .widthIn(max = (maxWidthDp - 6.dp).coerceAtLeast(88.dp))
                                .alpha(if (isDimmed) 0.26f else 1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(accentColor)
                                )
                                TimelineBarLabelText(
                                    bar = bar,
                                    textColor = onSurface,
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

                // Layer 4: Non-empty annotations (if any exist in this timeline)
                if (timeline.annotations.isNotEmpty()) {
                    timeline.annotations.forEach { annot ->
                        val yPx = (annot.topFraction * areaHeightPx).roundToInt()
                        val annotColor = parseHexColorOrNull(annot.colorHex)
                            ?: MaterialTheme.colorScheme.tertiary
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                            border = BorderStroke(0.6.dp, annotColor.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset { IntOffset(0, (yPx - halfLabelHeightPx).coerceAtLeast(0)) }
                                .padding(end = 2.dp)
                                .widthIn(max = 128.dp)
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) {
                                WikiRichText(
                                    spans = annot.spans,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        lineHeight = 13.sp,
                                        color = annotColor
                                    ),
                                    fontScale = 1f,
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

@Composable
private fun TimelineBarLabelText(
    bar: TimelineBar,
    textColor: Color,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit
) {
    if (bar.labelSpans.isNotEmpty()) {
        WikiRichText(
            spans = bar.labelSpans,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.5.sp,
                lineHeight = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor
            ),
            fontScale = fontScale.coerceAtMost(1.12f),
            revealedHeimuIds = revealedHeimuIds,
            onToggleHeimu = onToggleHeimu,
            onWikiLinkClick = onWikiLinkClick,
            onRedLinkClick = onRedLinkClick,
            onExternalLinkClick = onExternalLinkClick,
            onFootnoteClick = onFootnoteClick
        )
    } else {
        Text(
            text = bar.labelPlain,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.5.sp,
                lineHeight = 14.5.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Softens harsh raw web hex colors (e.g. `#00ffff`, `#00ff00`, `#ff00ff`) into a refined
 * Material 3 Expressive editorial palette while preserving each work's recognizable hue.
 */
private fun harmonizeTimelineColor(raw: Color, isDark: Boolean): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(
        android.graphics.Color.rgb(
            (raw.red * 255f).roundToInt().coerceIn(0, 255),
            (raw.green * 255f).roundToInt().coerceIn(0, 255),
            (raw.blue * 255f).roundToInt().coerceIn(0, 255)
        ),
        hsv
    )
    // Cap extreme neon saturation and normalize brightness for light vs dark editorial surfaces
    if (hsv[1] > 0.12f) {
        hsv[1] = hsv[1].coerceIn(0.28f, if (isDark) 0.58f else 0.66f)
        hsv[2] = if (isDark) {
            hsv[2].coerceIn(0.62f, 0.88f)
        } else {
            hsv[2].coerceIn(0.36f, 0.76f)
        }
    }
    return Color(android.graphics.Color.HSVToColor(hsv))
}

private fun parseHexColorOrNull(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    val clean = hex.trim().removePrefix("#")
    return runCatching {
        when (clean.length) {
            6 -> {
                val rgb = clean.toLong(16)
                Color(0xFF000000L or rgb)
            }
            8 -> {
                Color(clean.toLong(16))
            }
            else -> null
        }
    }.getOrNull()
}
