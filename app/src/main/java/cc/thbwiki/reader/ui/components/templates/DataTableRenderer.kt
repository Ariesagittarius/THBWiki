package cc.thbwiki.reader.ui.components.templates

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.TableCell
import cc.thbwiki.reader.data.model.TableRowMeta
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.ui.components.CompactTableAudioPlayer
import cc.thbwiki.reader.ui.components.ExpressiveExternalLinkChipGroup
import cc.thbwiki.reader.ui.components.ExternalLinkExtractor
import cc.thbwiki.reader.ui.components.NestedListView
import cc.thbwiki.reader.ui.components.RatedImageGate
import cc.thbwiki.reader.ui.components.WikiBlockView
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlin.math.abs
import kotlin.math.round

/**
 * Pure, JVM-testable column layout result for [DataTableEditorialBlock].
 */
internal data class ResolvedTableColumnLayout(
    val columnWidthsDp: List<Float>,
    val totalTableWidthDp: Float,
    val needsHorizontalScroll: Boolean
)

/**
 * Pure column-width estimator and container-aware proportional fitter for MediaWiki `wikitable` blocks.
 *
 * - Estimates each column's natural width from single-column cells first, then accommodates `colSpan > 1` spans.
 * - When the natural table width fits strictly inside the card's [availableWidthDp], scales columns
 *   proportionally to fill 100% of the available columns width (eliminating right-side whitespace on
 *   single-column notice boxes and narrow 2-column tables, and disabling unnecessary horizontal scroll).
 * - When the natural table width exceeds [availableWidthDp], preserves exact estimated column widths and
 *   keeps horizontal scrolling active.
 */
internal object DataTableColumnLayoutCalculator {
    const val ROW_HORIZONTAL_PADDING_DP: Float = 16f

    fun estimateNaturalColumnWidthsDp(table: WikiBlock.DataTable): List<Float> {
        val colCount = maxOf(table.headers.size, table.rows.maxOfOrNull { it.size } ?: 0)
        if (colCount <= 0) return emptyList()

        val widths = FloatArray(colCount)
        // Pass 1: Measure single-column (colSpan == 1) cells so narrow icon columns stay compact
        for (colIdx in 0 until colCount) {
            var maxScore = 0f
            var hasImage = false
            var hasText = false
            var hasRichBlock = false
            table.headers.getOrNull(colIdx)?.let { h ->
                if (!h.isColSpanContinuation && h.colSpan <= 1) {
                    maxScore = maxOf(maxScore, estimateCellWidthScore(h) + 28f)
                    if (h.images.isNotEmpty()) hasImage = true
                    if (extractCellPlainText(h).isNotBlank()) hasText = true
                    if (h.blocks.isNotEmpty()) hasRichBlock = true
                }
            }
            table.rows.take(160).forEach { row ->
                if (row.size == 1 && colCount >= 2) return@forEach
                row.getOrNull(colIdx)?.let { cell ->
                    if (!cell.isColSpanContinuation && !cell.isRowSpanContinuation && cell.colSpan <= 1) {
                        maxScore = maxOf(maxScore, estimateCellWidthScore(cell))
                        if (cell.images.isNotEmpty()) hasImage = true
                        if (extractCellPlainText(cell).isNotBlank()) hasText = true
                        if (cell.blocks.isNotEmpty()) hasRichBlock = true
                    }
                }
            }
            val isIconOnlyCol = hasImage && !hasText && !hasRichBlock
            val minW = when {
                hasRichBlock -> 220f
                isIconOnlyCol -> 64f
                hasImage -> 104f
                maxScore <= 30f -> 46f
                maxScore <= 64f -> 76f
                else -> 96f
            }
            val maxW = when {
                hasRichBlock -> 288f
                isIconOnlyCol -> 84f
                else -> 224f
            }
            widths[colIdx] = (maxScore + 28f).coerceIn(minW, maxW)
        }

        // Pass 2: Ensure multi-column (colSpan > 1) cells have enough combined width across their spanned columns
        fun accommodateSpanRow(row: List<TableCell>, extraPadding: Float) {
            if (row.size == 1 && colCount >= 2) return
            for (colIdx in 0 until colCount) {
                val cell = row.getOrNull(colIdx) ?: continue
                if (cell.isColSpanContinuation || cell.isRowSpanContinuation) continue
                val span = cell.colSpan.coerceIn(1, colCount - colIdx)
                if (span <= 1) continue
                val needed = (estimateCellWidthScore(cell) + extraPadding).coerceAtMost(288f * span)
                var currentSpanW = 0f
                for (off in 0 until span) currentSpanW += widths[colIdx + off]
                if (needed > currentSpanW) {
                    val deficit = (needed - currentSpanW) / span
                    for (off in 0 until span) {
                        widths[colIdx + off] = (widths[colIdx + off] + deficit).coerceAtMost(288f)
                    }
                }
            }
        }
        if (table.headers.isNotEmpty()) accommodateSpanRow(table.headers, 36f)
        table.rows.take(160).forEach { accommodateSpanRow(it, 28f) }

        return List(colCount) { widths[it] }
    }

    fun resolveColumnLayout(
        estimatedColumnWidthsDp: List<Float>,
        availableWidthDp: Float,
        rowHorizontalPaddingDp: Float = ROW_HORIZONTAL_PADDING_DP
    ): ResolvedTableColumnLayout {
        if (estimatedColumnWidthsDp.isEmpty()) {
            return ResolvedTableColumnLayout(
                columnWidthsDp = emptyList(),
                totalTableWidthDp = availableWidthDp.coerceAtLeast(0f),
                needsHorizontalScroll = false
            )
        }

        val safeWidths = estimatedColumnWidthsDp.map { it.coerceAtLeast(1f) }
        val estimatedColumnsSum = safeWidths.sum()
        val naturalTotalWidth = estimatedColumnsSum + rowHorizontalPaddingDp
        val availableColumnsWidth = (availableWidthDp - rowHorizontalPaddingDp).coerceAtLeast(0f)

        if (availableWidthDp <= 0f || availableColumnsWidth <= 0f) {
            return ResolvedTableColumnLayout(
                columnWidthsDp = safeWidths,
                totalTableWidthDp = naturalTotalWidth,
                needsHorizontalScroll = false
            )
        }

        if (estimatedColumnsSum < availableColumnsWidth) {
            if (safeWidths.size == 1) {
                return ResolvedTableColumnLayout(
                    columnWidthsDp = listOf(availableColumnsWidth),
                    totalTableWidthDp = availableWidthDp,
                    needsHorizontalScroll = false
                )
            }
            val scale = availableColumnsWidth / estimatedColumnsSum
            val scaled = MutableList(safeWidths.size) { 0f }
            val useIntegerTicks = availableColumnsWidth >= safeWidths.size * 2f
            var allocated = 0f
            for (i in 0 until safeWidths.lastIndex) {
                val raw = safeWidths[i] * scale
                val maxAllowed = (availableColumnsWidth - allocated - (safeWidths.lastIndex - i)).coerceAtLeast(1f)
                val w = if (useIntegerTicks) {
                    round(raw).coerceIn(1f, maxAllowed)
                } else {
                    raw
                }
                scaled[i] = w
                allocated += w
            }
            scaled[safeWidths.lastIndex] = (availableColumnsWidth - allocated).coerceAtLeast(0f)
            return ResolvedTableColumnLayout(
                columnWidthsDp = scaled,
                totalTableWidthDp = availableWidthDp,
                needsHorizontalScroll = false
            )
        }

        val overflows = naturalTotalWidth > availableWidthDp + 0.5f
        return ResolvedTableColumnLayout(
            columnWidthsDp = safeWidths,
            totalTableWidthDp = naturalTotalWidth,
            needsHorizontalScroll = overflows
        )
    }
}

/**
 * Decoupled renderer for MediaWiki `wikitable` / `sortable` data tables.
 * Supports 2D `rowspan`/`colspan` expanded rows:
 * - In default unsorted order, `isRowSpanContinuation` cells render blank so vertically merged
 *   groups read cleanly like the web layout while staying strictly aligned to their columns.
 * - When sorted by any column, carried `isRowSpanContinuation` values are shown on every row
 *   so sorted results keep their full context (stage, character, spellcard, etc.).
 */
/**
 * Splits large non-sortable, non-collapsible [WikiBlock.DataTable] blocks into rowSpan-safe
 * logical chunks so `LazyColumn` can virtualize and recycle long wiki tables (e.g. `官方作品`)
 * instead of composing 50–400 rows synchronously in a single frame.
 */
internal object DataTableChunkSplitter {
    const val CHUNK_THRESHOLD_ROWS = 12
    const val TARGET_ROWS_PER_CHUNK = 8

    fun shouldSplit(table: WikiBlock.DataTable): Boolean {
        if (table.rows.size <= CHUNK_THRESHOLD_ROWS) return false
        if (table.sortable) return false
        if (table.rowMetas.any { it.toggleTargetId != null || it.collapsibleGroupId != null }) return false
        return true
    }

    fun splitForLazyFeed(table: WikiBlock.DataTable): List<WikiBlock.DataTable> {
        if (!shouldSplit(table)) return listOf(table)
        val colCount = maxOf(table.headers.size, table.rows.maxOfOrNull { it.size } ?: 0)
        val cappedRows = table.rows.take(400)
        val chunks = mutableListOf<WikiBlock.DataTable>()
        val curRows = mutableListOf<List<TableCell>>()
        val curMetas = mutableListOf<TableRowMeta>()

        fun flushChunk(isFirst: Boolean) {
            if (curRows.isEmpty()) return
            chunks += WikiBlock.DataTable(
                headers = if (isFirst) table.headers else emptyList(),
                rows = curRows.toList(),
                caption = if (isFirst) table.caption else "",
                sortable = false,
                rowMetas = curMetas.toList()
            )
            curRows.clear()
            curMetas.clear()
        }

        for (idx in cappedRows.indices) {
            val row = cappedRows[idx]
            val meta = table.rowMetas.getOrNull(idx) ?: TableRowMeta()
            val isBannerRow = row.size == 1 && colCount >= 2
            val isRowSpanContinuation = !isBannerRow && row.firstOrNull()?.isRowSpanContinuation == true

            val shouldBreakBefore = curRows.isNotEmpty() && !isRowSpanContinuation && (
                (isBannerRow && curRows.size >= 2) ||
                    curRows.size >= TARGET_ROWS_PER_CHUNK
                )
            if (shouldBreakBefore) {
                flushChunk(isFirst = chunks.isEmpty())
            }
            curRows += row
            curMetas += meta
        }
        flushChunk(isFirst = chunks.isEmpty())
        return chunks
    }
}

@Composable
fun DataTableEditorialBlock(
    table: WikiBlock.DataTable,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier,
    precomputedColumnWidthsDp: List<Float>? = null,
    sharedScrollState: ScrollState? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        if (table.caption.isNotBlank()) {
            Text(
                text = table.caption,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        val estimatedColumnWidthsDp = precomputedColumnWidthsDp ?: remember(table) {
            DataTableColumnLayoutCalculator.estimateNaturalColumnWidthsDp(table)
        }
        val colCount = estimatedColumnWidthsDp.size

        val hasCustomRowFolding = remember(table) {
            table.rowMetas.any { it.toggleTargetId != null || it.collapsibleGroupId != null }
        }
        val groupRowCounts = remember(table) {
            table.rowMetas.mapNotNull { it.collapsibleGroupId }.groupingBy { it }.eachCount()
        }
        var expandedGroups by remember(table) {
            mutableStateOf(
                table.rowMetas
                    .filter { it.collapsibleGroupId != null && !it.initiallyCollapsed }
                    .mapNotNull { it.collapsibleGroupId }
                    .toSet()
            )
        }

        val canSort = table.headers.isNotEmpty() && table.rows.size >= 2 && !hasCustomRowFolding
        var sortCol by remember(table) { mutableIntStateOf(-1) }
        var sortAsc by remember(table) { mutableStateOf(true) }
        val isSorted = sortCol >= 0

        val displayRows = remember(table, sortCol, sortAsc, expandedGroups) {
            val indexed = table.rows.take(400).mapIndexed { idx, row ->
                row to table.rowMetas.getOrNull(idx)
            }
            val visible = if (hasCustomRowFolding) {
                indexed.filter { (_, meta) ->
                    val gid = meta?.collapsibleGroupId
                    gid == null || gid in expandedGroups
                }
            } else {
                indexed
            }
            if (sortCol < 0) return@remember visible
            val collator = java.text.Collator.getInstance(java.util.Locale.CHINA)
            visible.sortedWith { (r1, _), (r2, _) ->
                val s1 = r1.getOrNull(sortCol)?.let { extractCellPlainText(it) }.orEmpty()
                val s2 = r2.getOrNull(sortCol)?.let { extractCellPlainText(it) }.orEmpty()
                if (s1.isBlank() && s2.isBlank()) return@sortedWith 0
                if (s1.isBlank()) return@sortedWith 1
                if (s2.isBlank()) return@sortedWith -1
                val n1 = s1.replace(",", "").toDoubleOrNull()
                val n2 = s2.replace(",", "").toDoubleOrNull()
                val cmp = if (n1 != null && n2 != null) {
                    n1.compareTo(n2)
                } else {
                    collator.compare(s1, s2)
                }
                if (sortAsc) cmp else -cmp
            }
        }

        val reduceMotion = LocalThbReduceMotion.current
        val density = LocalDensity.current
        val initialViewportWidthDp = (LocalConfiguration.current.screenWidthDp - 36).coerceAtLeast(240).toFloat()
        val scrollState = sharedScrollState ?: rememberScrollState()
        var availableWidthDp by remember(initialViewportWidthDp) {
            mutableFloatStateOf(initialViewportWidthDp)
        }
        val resolvedLayout = remember(estimatedColumnWidthsDp, availableWidthDp) {
            DataTableColumnLayoutCalculator.resolveColumnLayout(
                estimatedColumnWidthsDp = estimatedColumnWidthsDp,
                availableWidthDp = availableWidthDp
            )
        }
        val columnWidths = remember(resolvedLayout) {
            resolvedLayout.columnWidthsDp.map { it.dp }
        }
        val totalTableWidth = resolvedLayout.totalTableWidthDp.dp

        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.52f)),
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { size ->
                    if (size.width > 0) {
                        val measuredDp = with(density) { size.width.toDp().value }
                        if (abs(measuredDp - availableWidthDp) > 2f) {
                            availableWidthDp = measuredDp
                        }
                    }
                }
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(
                            state = scrollState,
                            enabled = resolvedLayout.needsHorizontalScroll
                        )
                ) {
                    if (table.headers.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .width(totalTableWidth)
                                .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                                .padding(vertical = 10.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                        for (colIdx in 0 until colCount) {
                            val cell = table.headers.getOrNull(colIdx) ?: TableCell(isHeader = true)
                            if (cell.isColSpanContinuation) continue
                            val isActiveSort = sortCol == colIdx
                            val spanCount = cell.colSpan.coerceIn(1, colCount - colIdx)
                            val colW = (0 until spanCount).fold(0.dp) { acc, off -> acc + columnWidths[colIdx + off] }
                            Row(
                                modifier = Modifier
                                    .width(colW)
                                    .clip(RoundedCornerShape(10.dp))
                                    .then(
                                        if (canSort && spanCount == 1) {
                                            Modifier.clickable {
                                                if (sortCol != colIdx) {
                                                    sortCol = colIdx
                                                    sortAsc = true
                                                } else if (sortAsc) {
                                                    sortAsc = false
                                                } else {
                                                    sortCol = -1
                                                }
                                            }
                                        } else Modifier
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    TableCellView(
                                        cell = cell,
                                        isHeaderRow = true,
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
                                if (canSort && spanCount == 1) {
                                    val arrowIcon = when {
                                        !isActiveSort -> Icons.Rounded.UnfoldMore
                                        sortAsc -> Icons.Rounded.ArrowUpward
                                        else -> Icons.Rounded.ArrowDownward
                                    }
                                    Icon(
                                        imageVector = arrowIcon,
                                        contentDescription = "排序",
                                        tint = if (isActiveSort) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                                alpha = if (table.sortable) 0.78f else 0.45f
                                            )
                                        },
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                var logicalGroupIdx = -1
                displayRows.forEachIndexed { rIdx, (row, rowMeta) ->
                    val isBannerRow = row.size == 1 && colCount >= 2
                    val toggleGroupId = rowMeta?.toggleTargetId
                    val isRowSpanGroupContinuation = !isSorted && !isBannerRow &&
                        row.firstOrNull()?.isRowSpanContinuation == true
                    if (!isRowSpanGroupContinuation) {
                        logicalGroupIdx++
                    }
                    if (rIdx > 0 || table.headers.isNotEmpty()) {
                        HorizontalDivider(
                            modifier = Modifier.width(totalTableWidth),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(
                                alpha = if (isRowSpanGroupContinuation) 0.22f else 0.48f
                            ),
                            thickness = 0.5.dp
                        )
                    }
                    if (toggleGroupId != null) {
                        val isGroupExpanded = toggleGroupId in expandedGroups
                        val childCount = groupRowCounts[toggleGroupId] ?: 0
                        val toggleCell = row.firstOrNull { !it.isColSpanContinuation } ?: TableCell(isHeader = true)
                        val chevronRotation by animateFloatAsState(
                            targetValue = if (isGroupExpanded) 180f else 0f,
                            animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
                            label = "tableGroupChevron"
                        )
                        val toggleRowBg by animateColorAsState(
                            targetValue = if (isGroupExpanded) {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.52f)
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.34f)
                            },
                            animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
                            label = "tableGroupBg"
                        )
                        Row(
                            modifier = Modifier
                                .width(totalTableWidth)
                                .background(toggleRowBg)
                                .clickable {
                                    expandedGroups = if (isGroupExpanded) {
                                        expandedGroups - toggleGroupId
                                    } else {
                                        expandedGroups + toggleGroupId
                                    }
                                }
                                .padding(vertical = 9.dp, horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                TableCellView(
                                    cell = toggleCell,
                                    isHeaderRow = true,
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
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = when {
                                            isGroupExpanded -> "收起"
                                            childCount > 0 -> "展开 ($childCount)"
                                            else -> "展开"
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.ExpandMore,
                                        contentDescription = if (isGroupExpanded) "收起" else "展开",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .size(16.dp)
                                            .rotate(chevronRotation)
                                    )
                                }
                            }
                        }
                    } else if (isBannerRow) {
                        val bannerCell = row.first()
                        val bannerToneBg = resolveCellSemanticToneBackground(bannerCell.semanticTone)
                        Box(
                            modifier = Modifier
                                .width(totalTableWidth)
                                .background(bannerToneBg ?: MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.36f))
                                .padding(vertical = 9.dp, horizontal = 14.dp),
                            contentAlignment = if (bannerCell.alignCenter) Alignment.Center else Alignment.CenterStart
                        ) {
                            TableCellView(
                                cell = bannerCell.copy(semanticTone = null),
                                isHeaderRow = true,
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
                        Row(
                            modifier = Modifier
                                .width(totalTableWidth)
                                .background(
                                    if (logicalGroupIdx % 2 == 1) {
                                        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f)
                                    } else {
                                        Color.Transparent
                                    }
                                )
                                .padding(
                                    top = if (isRowSpanGroupContinuation) 6.dp else 10.dp,
                                    bottom = 10.dp,
                                    start = 8.dp,
                                    end = 8.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            for (colIdx in 0 until colCount) {
                                val cell = row.getOrNull(colIdx) ?: TableCell()
                                if (cell.isColSpanContinuation) continue
                                val spanCount = cell.colSpan.coerceIn(1, colCount - colIdx)
                                val cellWidth = (0 until spanCount).fold(0.dp) { acc, off ->
                                    acc + columnWidths[colIdx + off]
                                }
                                val hideMergedContent = !isSorted && cell.isRowSpanContinuation
                                if (hideMergedContent) {
                                    Box(
                                        modifier = Modifier
                                            .width(cellWidth)
                                            .padding(horizontal = 6.dp)
                                    )
                                } else {
                                    TableCellView(
                                        cell = cell,
                                        isHeaderRow = cell.isHeader,
                                        fontScale = fontScale,
                                        revealedHeimuIds = revealedHeimuIds,
                                        onToggleHeimu = onToggleHeimu,
                                        onWikiLinkClick = onWikiLinkClick,
                                        onRedLinkClick = onRedLinkClick,
                                        onExternalLinkClick = onExternalLinkClick,
                                        onFootnoteClick = onFootnoteClick,
                                        onImageClick = onImageClick,
                                        modifier = Modifier
                                            .width(cellWidth)
                                            .padding(horizontal = 6.dp)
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

@Composable
private fun TableCellView(
    cell: TableCell,
    isHeaderRow: Boolean,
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
    val toneBackground = resolveCellSemanticToneBackground(cell.semanticTone)
    val cellModifier = if (toneBackground != null) {
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(toneBackground)
            .padding(horizontal = 7.dp, vertical = 5.dp)
    } else {
        modifier
    }
    Column(
        modifier = cellModifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (cell.images.isNotEmpty()) {
            val context = LocalContext.current
            val captionText = remember(cell.spans) {
                buildString { appendPlainSpans(this, cell.spans) }.trim()
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                cell.images.forEach { img ->
                    val resolved = remember(img, captionText) {
                        if (img.caption.isBlank() && captionText.isNotBlank()) {
                            img.copy(caption = captionText)
                        } else img
                    }
                    val imageRequest = remember(resolved.thumbnailUrl) {
                        ImageRequest.Builder(context)
                            .data(resolved.thumbnailUrl)
                            .size(192)
                            .crossfade(false)
                            .build()
                    }
                    RatedImageGate(
                        imageKey = resolved.fullUrl.ifBlank { resolved.thumbnailUrl },
                        rating = resolved.contentRating,
                        shape = RoundedCornerShape(10.dp),
                        minHeight = 0.dp,
                        compact = true
                    ) {
                        AsyncImage(
                            model = imageRequest,
                            contentDescription = resolved.caption,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .height(68.dp)
                                .widthIn(min = 48.dp, max = 88.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .clickable { onImageClick(resolved) }
                                .padding(3.dp)
                        )
                    }
                }
            }
        }
        val endpointChips = cell.endpointChips
        if (endpointChips != null) {
            val parsedLinks = remember(endpointChips.endpoints) {
                ExternalLinkExtractor.fromEndpoints(endpointChips.endpoints)
            }
            ExpressiveExternalLinkChipGroup(
                links = parsedLinks,
                onExternalLinkClick = onExternalLinkClick,
                onWikiLinkClick = onWikiLinkClick,
                maxCollapsedCount = 6
            )
            if (endpointChips.trailingSpans.isNotEmpty()) {
                WikiRichText(
                    spans = endpointChips.trailingSpans,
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
        } else if (cell.spans.isNotEmpty()) {
            WikiRichText(
                spans = cell.spans,
                style = if (isHeaderRow) {
                    MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                } else {
                    MaterialTheme.typography.bodyMedium
                },
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick
            )
        }
        if (cell.listItems.isNotEmpty()) {
            NestedListView(
                items = cell.listItems,
                ordered = false,
                depth = 0,
                fontScale = fontScale * 0.94f,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick
            )
        }
        if (cell.blocks.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                cell.blocks.forEach { inner ->
                    when (inner) {
                        is WikiBlock.AudioTrack -> {
                            CompactTableAudioPlayer(track = inner)
                        }
                        is WikiBlock.Collapsible -> {
                            CollapsibleEditorialRow(
                                collapsible = inner,
                                fontScale = fontScale * 0.94f,
                                revealedHeimuIds = revealedHeimuIds,
                                onToggleHeimu = onToggleHeimu,
                                onWikiLinkClick = onWikiLinkClick,
                                onRedLinkClick = onRedLinkClick,
                                onExternalLinkClick = onExternalLinkClick,
                                onFootnoteClick = onFootnoteClick,
                                onImageClick = onImageClick,
                                nestedDepth = 1
                            )
                        }
                        else -> {
                            WikiBlockView(
                                block = inner,
                                fontScale = fontScale * 0.94f,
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
}

@Composable
private fun resolveCellSemanticToneBackground(tone: String?): Color? {
    if (tone.isNullOrBlank()) return null
    val isDark = cc.thbwiki.reader.ui.theme.LocalThbDarkTheme.current
    return when (tone.lowercase()) {
        "danger" -> MaterialTheme.colorScheme.errorContainer.copy(alpha = if (isDark) 0.46f else 0.55f)
        "success" -> if (isDark) Color(0xFF1E4A35).copy(alpha = 0.58f) else Color(0xFFD6F3E1)
        "info" -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDark) 0.44f else 0.55f)
        "warning" -> if (isDark) Color(0xFF564015).copy(alpha = 0.58f) else Color(0xFFFFECC2)
        "neutral" -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.80f)
        else -> null
    }
}

private fun appendPlainSpans(sb: StringBuilder, spans: List<WikiInlineSpan>) {
    spans.forEach { span ->
        when (span) {
            is WikiInlineSpan.Text -> sb.append(span.text)
            is WikiInlineSpan.Link -> sb.append(span.text)
            is WikiInlineSpan.Heimu -> sb.append(span.text)
            is WikiInlineSpan.Ruby -> sb.append(span.base)
            is WikiInlineSpan.SourceScope -> appendPlainSpans(sb, span.children)
            is WikiInlineSpan.SourceBadge -> sb.append("[${span.label}]")
            is WikiInlineSpan.KeyCap -> sb.append("[${span.text}]")
            is WikiInlineSpan.MathFormula -> sb.append(span.displayText)
            is WikiInlineSpan.Tooltip -> sb.append(span.text)
            is WikiInlineSpan.InlineImage -> Unit
            is WikiInlineSpan.FootnoteRef -> Unit
            is WikiInlineSpan.SearchAction -> Unit
        }
    }
}

private fun extractCellPlainText(cell: TableCell): String = buildString {
    appendPlainSpans(this, cell.spans)
    cell.listItems.forEach { item ->
        if (isNotEmpty()) append(' ')
        appendPlainSpans(this, item.spans)
    }
    cell.blocks.forEach { block ->
        if (block is WikiBlock.Collapsible) {
            if (isNotEmpty()) append(' ')
            append(block.title)
        }
    }
}.trim()

private fun estimateCellWidthScore(cell: TableCell): Float {
    if (cell.blocks.isNotEmpty()) return 248f
    cell.endpointChips?.let { chips ->
        val maxChipChars = chips.endpoints.maxOfOrNull { ep ->
            ep.label.trim().ifBlank { "外部链接" }.length
        } ?: 6
        val chipScore = (maxChipChars * 10.5f + 56f).coerceIn(112f, 220f)
        val trailingScore = if (chips.trailingSpans.isNotEmpty()) {
            val t = buildString { appendPlainSpans(this, chips.trailingSpans) }.trim()
            t.length * 9f
        } else 0f
        return maxOf(chipScore, trailingScore).coerceAtMost(220f)
    }
    val text = extractCellPlainText(cell)
    if (text.isBlank()) return if (cell.images.isNotEmpty()) 96f else 56f
    val longestLine = text.split('\n').maxOfOrNull { line ->
        var score = 0f
        for (ch in line) {
            score += if (ch.code > 127) 14.5f else 8.4f
        }
        score
    } ?: 56f
    return if (cell.images.isNotEmpty()) maxOf(longestLine, 96f) else longestLine
}
