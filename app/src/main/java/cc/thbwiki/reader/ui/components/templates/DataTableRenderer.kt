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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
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
import kotlin.math.roundToInt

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
    const val ROW_HORIZONTAL_PADDING_DP: Float = 0f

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
 * Hoisted sort state for virtualized (chunk-split) [WikiBlock.DataTable] feeds so tapping a
 * sortable header in chunk 0 sorts the entire multi-thousand-row table globally.
 */
@Immutable
data class DataTableSortState(
    val sortCol: Int = -1,
    val sortAsc: Boolean = true
) {
    val isSorted: Boolean get() = sortCol >= 0
}

/**
 * Pure, JVM-testable Decorate-Sort-Undecorate (DSU) row sorter for [WikiBlock.DataTable].
 * Pre-extracts cell plain text and numeric sort keys in O(N) before sorting so 5,000+ row tables
 * avoid O(N log N) repeated span traversal during comparison.
 */
internal object DataTableRowSorter {
    private class DecoratedRow(
        val row: List<TableCell>,
        val meta: TableRowMeta?,
        val originalIndex: Int,
        val text: String,
        val isBlank: Boolean,
        val numericValue: Double?
    )

    fun sortRows(
        rows: List<List<TableCell>>,
        rowMetas: List<TableRowMeta>,
        sortCol: Int,
        sortAsc: Boolean
    ): Pair<List<List<TableCell>>, List<TableRowMeta>> {
        if (sortCol < 0 || rows.size < 2) {
            return rows to rowMetas
        }
        val decorated = ArrayList<DecoratedRow>(rows.size)
        for (idx in rows.indices) {
            val row = rows[idx]
            val text = row.getOrNull(sortCol)?.let { extractCellPlainText(it) }.orEmpty()
            val blank = text.isBlank()
            val num = if (!blank) text.replace(",", "").toDoubleOrNull() else null
            decorated.add(
                DecoratedRow(
                    row = row,
                    meta = rowMetas.getOrNull(idx),
                    originalIndex = idx,
                    text = text,
                    isBlank = blank,
                    numericValue = num
                )
            )
        }
        val collator = java.text.Collator.getInstance(java.util.Locale.CHINA)
        decorated.sortWith { a, b ->
            if (a.isBlank && b.isBlank) return@sortWith a.originalIndex.compareTo(b.originalIndex)
            if (a.isBlank) return@sortWith 1
            if (b.isBlank) return@sortWith -1
            val cmp = if (a.numericValue != null && b.numericValue != null) {
                a.numericValue.compareTo(b.numericValue)
            } else {
                collator.compare(a.text, b.text)
            }
            if (cmp != 0) {
                if (sortAsc) cmp else -cmp
            } else {
                a.originalIndex.compareTo(b.originalIndex)
            }
        }
        val sortedRows = ArrayList<List<TableCell>>(decorated.size)
        val sortedMetas = if (rowMetas.isNotEmpty()) ArrayList<TableRowMeta>(decorated.size) else emptyList()
        for (item in decorated) {
            sortedRows.add(item.row)
            if (sortedMetas is MutableList) {
                sortedMetas.add(item.meta ?: TableRowMeta())
            }
        }
        return sortedRows to sortedMetas
    }
}

/**
 * Splits large non-collapsible [WikiBlock.DataTable] blocks (both plain and sortable) into
 * rowSpan-safe logical chunks so `LazyColumn` can virtualize and recycle long wiki tables
 * (e.g. `同人社团列表` with 5,000–6,500+ rows or `官方作品`) instead of composing hundreds or
 * thousands of rows synchronously in a single frame.
 */
internal object DataTableChunkSplitter {
    const val CHUNK_THRESHOLD_ROWS = 12
    const val TARGET_ROWS_PER_CHUNK = 8

    fun shouldSplit(table: WikiBlock.DataTable): Boolean {
        if (table.rows.size <= CHUNK_THRESHOLD_ROWS) return false
        if (table.rowMetas.any { it.toggleTargetId != null || it.collapsibleGroupId != null }) return false
        return true
    }

    fun splitForLazyFeed(
        table: WikiBlock.DataTable,
        sortState: DataTableSortState = DataTableSortState()
    ): List<WikiBlock.DataTable> {
        if (!shouldSplit(table)) return listOf(table)
        val colCount = maxOf(table.headers.size, table.rows.maxOfOrNull { it.size } ?: 0)
        val isSorted = sortState.isSorted && table.headers.isNotEmpty()
        val (effectiveRows, effectiveMetas) = if (isSorted) {
            DataTableRowSorter.sortRows(
                rows = table.rows,
                rowMetas = table.rowMetas,
                sortCol = sortState.sortCol,
                sortAsc = sortState.sortAsc
            )
        } else {
            table.rows to table.rowMetas
        }
        val chunks = mutableListOf<WikiBlock.DataTable>()
        val curRows = mutableListOf<List<TableCell>>()
        val curMetas = mutableListOf<TableRowMeta>()

        fun flushChunk(isFirst: Boolean) {
            if (curRows.isEmpty()) return
            chunks += WikiBlock.DataTable(
                headers = if (isFirst) table.headers else emptyList(),
                rows = curRows.toList(),
                caption = if (isFirst) table.caption else "",
                sortable = if (isFirst) table.sortable else false,
                rowMetas = if (effectiveMetas.isNotEmpty()) curMetas.toList() else emptyList()
            )
            curRows.clear()
            curMetas.clear()
        }

        for (idx in effectiveRows.indices) {
            val row = effectiveRows[idx]
            val meta = effectiveMetas.getOrNull(idx)
            val isBannerRow = row.size == 1 && colCount >= 2
            val isRowSpanContinuation = !isSorted && !isBannerRow && row.firstOrNull()?.isRowSpanContinuation == true

            val shouldBreakBefore = curRows.isNotEmpty() && !isRowSpanContinuation && (
                (isBannerRow && curRows.size >= 2) ||
                    curRows.size >= TARGET_ROWS_PER_CHUNK
                )
            if (shouldBreakBefore) {
                flushChunk(isFirst = chunks.isEmpty())
            }
            curRows += row
            if (meta != null) curMetas += meta
        }
        flushChunk(isFirst = chunks.isEmpty())
        return chunks
    }
}

/**
 * Pure JVM-testable 2D HTML table grid geometry calculator supporting arbitrary `colspan`
 * and `rowspan` without Compose `IntrinsicSize` (keeping nested `SubcomposeLayout` crash-free).
 */
internal data class GridCellSpec(
    val rowIndex: Int,
    val colIndex: Int,
    val rowSpan: Int,
    val colSpan: Int,
    val measuredHeightPx: Int,
    val verticalAlign: String? = null
)

internal data class GridCellPlacement(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val contentOffsetY: Int
)

internal data class GridLayoutResult(
    val rowHeightsPx: IntArray,
    val rowOffsetsPx: IntArray,
    val totalHeightPx: Int,
    val placements: List<GridCellPlacement>
)

internal object DataTableGridLayoutCalculator {
    fun computeEffectiveRowSpan(
        rows: List<List<TableCell>>,
        startRow: Int,
        colIndex: Int
    ): Int {
        var span = 1
        var r = startRow + 1
        while (r < rows.size) {
            val nextCell = rows[r].getOrNull(colIndex) ?: break
            if (!nextCell.isRowSpanContinuation) break
            span++
            r++
        }
        return span
    }

    fun compute(
        rowCount: Int,
        colWidthsPx: IntArray,
        specs: List<GridCellSpec>
    ): GridLayoutResult {
        if (rowCount <= 0 || colWidthsPx.isEmpty()) {
            return GridLayoutResult(
                rowHeightsPx = IntArray(0),
                rowOffsetsPx = IntArray(0),
                totalHeightPx = 0,
                placements = emptyList()
            )
        }

        val colOffsetsPx = IntArray(colWidthsPx.size)
        var accX = 0
        for (c in colWidthsPx.indices) {
            colOffsetsPx[c] = accX
            accX += colWidthsPx[c]
        }

        val rowHeightsPx = IntArray(rowCount)
        // Pass 1: Single-row cells establish baseline row heights
        for (spec in specs) {
            if (spec.rowSpan <= 1 && spec.rowIndex in 0 until rowCount) {
                if (spec.measuredHeightPx > rowHeightsPx[spec.rowIndex]) {
                    rowHeightsPx[spec.rowIndex] = spec.measuredHeightPx
                }
            }
        }
        // Pass 2: Multi-row spanned cells expand spanned rows evenly when taller than their sum
        val multiRowSpecs = specs.filter { it.rowSpan > 1 }.sortedBy { it.rowSpan }
        for (spec in multiRowSpecs) {
            if (spec.rowIndex !in 0 until rowCount) continue
            val endRow = (spec.rowIndex + spec.rowSpan - 1).coerceAtMost(rowCount - 1)
            var currentSpanSum = 0
            for (r in spec.rowIndex..endRow) currentSpanSum += rowHeightsPx[r]
            if (spec.measuredHeightPx > currentSpanSum) {
                val deficit = spec.measuredHeightPx - currentSpanSum
                val spanLen = endRow - spec.rowIndex + 1
                val base = deficit / spanLen
                val rem = deficit % spanLen
                for (offset in 0 until spanLen) {
                    rowHeightsPx[spec.rowIndex + offset] += base + if (offset < rem) 1 else 0
                }
            }
        }

        val rowOffsetsPx = IntArray(rowCount)
        var accY = 0
        for (r in 0 until rowCount) {
            rowOffsetsPx[r] = accY
            accY += rowHeightsPx[r]
        }

        val placements = specs.map { spec ->
            val safeCol = spec.colIndex.coerceIn(0, colWidthsPx.lastIndex)
            val endCol = (safeCol + spec.colSpan.coerceAtLeast(1) - 1).coerceAtMost(colWidthsPx.lastIndex)
            var cellW = 0
            for (c in safeCol..endCol) cellW += colWidthsPx[c]

            val safeRow = spec.rowIndex.coerceIn(0, rowCount - 1)
            val endRow = (safeRow + spec.rowSpan.coerceAtLeast(1) - 1).coerceAtMost(rowCount - 1)
            var cellH = 0
            for (r in safeRow..endRow) cellH += rowHeightsPx[r]

            val contentOffsetY = when (spec.verticalAlign) {
                "top" -> 0
                "bottom" -> (cellH - spec.measuredHeightPx).coerceAtLeast(0)
                else -> ((cellH - spec.measuredHeightPx) / 2).coerceAtLeast(0)
            }
            GridCellPlacement(
                x = colOffsetsPx[safeCol],
                y = rowOffsetsPx[safeRow],
                width = cellW,
                height = cellH,
                contentOffsetY = contentOffsetY
            )
        }

        return GridLayoutResult(
            rowHeightsPx = rowHeightsPx,
            rowOffsetsPx = rowOffsetsPx,
            totalHeightPx = accY,
            placements = placements
        )
    }
}

private sealed interface TableBodySegment {
    data class ToggleRow(val row: List<TableCell>, val toggleGroupId: String) : TableBodySegment
    data class BannerRow(val row: List<TableCell>) : TableBodySegment
    data class GridBlock(val rows: List<List<TableCell>>, val logicalGroupIndices: List<Int>) : TableBodySegment
}

private data class GridCellEntry(
    val rowIndex: Int,
    val colIndex: Int,
    val rowSpan: Int,
    val colSpan: Int,
    val cell: TableCell,
    val bgColor: Color
)

private class GridDrawState {
    var placements: List<GridCellPlacement> = emptyList()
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
    sharedScrollState: ScrollState? = null,
    externalSortState: DataTableSortState? = null,
    onExternalSortChange: ((DataTableSortState) -> Unit)? = null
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
        val groupRowCounts = remember(table, hasCustomRowFolding) {
            if (!hasCustomRowFolding) emptyMap()
            else table.rowMetas.mapNotNull { it.collapsibleGroupId }.groupingBy { it }.eachCount()
        }
        var expandedGroups by remember(table, hasCustomRowFolding) {
            mutableStateOf(
                if (!hasCustomRowFolding) emptySet()
                else table.rowMetas
                    .filter { it.collapsibleGroupId != null && !it.initiallyCollapsed }
                    .mapNotNull { it.collapsibleGroupId }
                    .toSet()
            )
        }

        val useExternalSort = externalSortState != null
        val canSort = table.headers.isNotEmpty() &&
            !hasCustomRowFolding &&
            (onExternalSortChange != null || table.rows.size >= 2)
        var localSortCol by remember(table) { mutableIntStateOf(-1) }
        var localSortAsc by remember(table) { mutableStateOf(true) }
        val sortCol = externalSortState?.sortCol ?: localSortCol
        val sortAsc = externalSortState?.sortAsc ?: localSortAsc
        val isSorted = sortCol >= 0

        val displayRows = remember(table, sortCol, sortAsc, expandedGroups, useExternalSort) {
            val baseRows = if (useExternalSort) table.rows else table.rows.take(400)
            val indexed = baseRows.mapIndexed { idx, row ->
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
            if (useExternalSort || sortCol < 0) return@remember visible
            val (sortedRows, sortedMetas) = DataTableRowSorter.sortRows(
                rows = visible.map { it.first },
                rowMetas = visible.map { it.second ?: TableRowMeta() },
                sortCol = sortCol,
                sortAsc = sortAsc
            )
            sortedRows.mapIndexed { idx, row -> row to sortedMetas.getOrNull(idx) }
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
                        val headerBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.36f)
                        Row(
                            modifier = Modifier
                                .width(totalTableWidth)
                                .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                        for (colIdx in 0 until colCount) {
                            val cell = table.headers.getOrNull(colIdx) ?: TableCell(isHeader = true)
                            if (cell.isColSpanContinuation) continue
                            val isActiveSort = sortCol == colIdx
                            val spanCount = cell.colSpan.coerceIn(1, colCount - colIdx)
                            val colW = (0 until spanCount).fold(0.dp) { acc, off -> acc + columnWidths[colIdx + off] }
                            val headerToneBg = resolveCellSemanticToneBackground(cell.semanticTone)
                            Row(
                                modifier = Modifier
                                    .width(colW)
                                    .then(if (headerToneBg != null) Modifier.background(headerToneBg) else Modifier)
                                    .drawBehind {
                                        if (colIdx > 0) {
                                            drawLine(
                                                color = headerBorderColor,
                                                start = Offset(0f, 0f),
                                                end = Offset(0f, size.height),
                                                strokeWidth = 0.5.dp.toPx()
                                            )
                                        }
                                    }
                                    .then(
                                        if (canSort && spanCount == 1) {
                                            Modifier.clickable {
                                                val nextState = when {
                                                    sortCol != colIdx -> DataTableSortState(colIdx, true)
                                                    sortAsc -> DataTableSortState(colIdx, false)
                                                    else -> DataTableSortState(-1, true)
                                                }
                                                if (onExternalSortChange != null) {
                                                    onExternalSortChange(nextState)
                                                } else {
                                                    localSortCol = nextState.sortCol
                                                    localSortAsc = nextState.sortAsc
                                                }
                                            }
                                        } else Modifier
                                    )
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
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
                val bodySegments = remember(displayRows, colCount, isSorted) {
                    val segments = mutableListOf<TableBodySegment>()
                    val pendingRows = mutableListOf<List<TableCell>>()
                    val pendingGroups = mutableListOf<Int>()
                    var logicalGroupIdx = -1

                    fun flushGrid() {
                        if (pendingRows.isNotEmpty()) {
                            segments += TableBodySegment.GridBlock(
                                rows = pendingRows.toList(),
                                logicalGroupIndices = pendingGroups.toList()
                            )
                            pendingRows.clear()
                            pendingGroups.clear()
                        }
                    }

                    displayRows.forEach { (row, rowMeta) ->
                        val isBannerRow = row.size == 1 && colCount >= 2
                        val toggleGroupId = rowMeta?.toggleTargetId
                        val isRowSpanGroupContinuation = !isSorted && !isBannerRow &&
                            row.firstOrNull()?.isRowSpanContinuation == true
                        if (!isRowSpanGroupContinuation) {
                            logicalGroupIdx++
                        }
                        when {
                            toggleGroupId != null -> {
                                flushGrid()
                                segments += TableBodySegment.ToggleRow(row, toggleGroupId)
                            }
                            isBannerRow -> {
                                flushGrid()
                                segments += TableBodySegment.BannerRow(row)
                            }
                            else -> {
                                pendingRows += row
                                pendingGroups += logicalGroupIdx
                            }
                        }
                    }
                    flushGrid()
                    segments
                }

                bodySegments.forEachIndexed { segIdx, segment ->
                    if (segIdx > 0 || table.headers.isNotEmpty()) {
                        HorizontalDivider(
                            modifier = Modifier.width(totalTableWidth),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            thickness = 0.5.dp
                        )
                    }
                    when (segment) {
                        is TableBodySegment.ToggleRow -> {
                            val toggleGroupId = segment.toggleGroupId
                            val isGroupExpanded = toggleGroupId in expandedGroups
                            val childCount = groupRowCounts[toggleGroupId] ?: 0
                            val toggleCell = segment.row.firstOrNull { !it.isColSpanContinuation } ?: TableCell(isHeader = true)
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
                        }
                        is TableBodySegment.BannerRow -> {
                            val bannerCell = segment.row.first()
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
                        }
                        is TableBodySegment.GridBlock -> {
                            DataTableGridSection(
                                rows = segment.rows,
                                logicalGroupIndices = segment.logicalGroupIndices,
                                colCount = colCount,
                                columnWidths = columnWidths,
                                totalTableWidth = totalTableWidth,
                                isSorted = isSorted,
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
}
}

@Composable
private fun DataTableGridSection(
    rows: List<List<TableCell>>,
    logicalGroupIndices: List<Int>,
    colCount: Int,
    columnWidths: List<Dp>,
    totalTableWidth: Dp,
    isSorted: Boolean,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit
) {
    if (rows.isEmpty() || colCount <= 0) return

    val headerTint = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.38f)
    val zebraTint = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.45f)
    val gridLineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.36f)
    val isDark = cc.thbwiki.reader.ui.theme.LocalThbDarkTheme.current
    val errorContainer = MaterialTheme.colorScheme.errorContainer
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val surfaceContainerHighest = MaterialTheme.colorScheme.surfaceContainerHighest

    fun resolveToneColor(tone: String?): Color? {
        if (tone.isNullOrBlank()) return null
        return when (tone.lowercase()) {
            "danger" -> errorContainer.copy(alpha = if (isDark) 0.46f else 0.55f)
            "success" -> if (isDark) Color(0xFF1E4A35).copy(alpha = 0.58f) else Color(0xFFD6F3E1)
            "info" -> primaryContainer.copy(alpha = if (isDark) 0.44f else 0.55f)
            "warning" -> if (isDark) Color(0xFF564015).copy(alpha = 0.58f) else Color(0xFFFFECC2)
            "neutral" -> surfaceContainerHighest.copy(alpha = 0.80f)
            else -> null
        }
    }

    val entries = remember(
        rows,
        logicalGroupIndices,
        colCount,
        isSorted,
        isDark,
        headerTint,
        zebraTint,
        errorContainer,
        primaryContainer,
        surfaceContainerHighest
    ) {
        val list = mutableListOf<GridCellEntry>()
        for (r in rows.indices) {
            val row = rows[r]
            val groupIdx = logicalGroupIndices.getOrElse(r) { r }
            for (c in 0 until colCount) {
                val cell = row.getOrNull(c) ?: TableCell()
                if (cell.isColSpanContinuation) continue
                if (!isSorted && cell.isRowSpanContinuation) continue
                val spanCols = cell.colSpan.coerceIn(1, colCount - c)
                val spanRows = if (isSorted) {
                    1
                } else {
                    DataTableGridLayoutCalculator.computeEffectiveRowSpan(rows, r, c)
                }
                val bgColor = resolveToneColor(cell.semanticTone)
                    ?: if (cell.isHeader) {
                        headerTint
                    } else if (groupIdx % 2 == 1) {
                        zebraTint
                    } else {
                        Color.Transparent
                    }
                list += GridCellEntry(
                    rowIndex = r,
                    colIndex = c,
                    rowSpan = spanRows,
                    colSpan = spanCols,
                    cell = cell,
                    bgColor = bgColor
                )
            }
        }
        list
    }

    val drawState = remember { GridDrawState() }

    Layout(
        content = {
            entries.forEach { entry ->
                TableCellView(
                    cell = entry.cell,
                    isHeaderRow = entry.cell.isHeader,
                    fontScale = fontScale,
                    revealedHeimuIds = revealedHeimuIds,
                    onToggleHeimu = onToggleHeimu,
                    onWikiLinkClick = onWikiLinkClick,
                    onRedLinkClick = onRedLinkClick,
                    onExternalLinkClick = onExternalLinkClick,
                    onFootnoteClick = onFootnoteClick,
                    onImageClick = onImageClick,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        },
        modifier = Modifier
            .width(totalTableWidth)
            .drawBehind {
                val placements = drawState.placements
                if (placements.size != entries.size) return@drawBehind
                val strokePx = 0.5.dp.toPx()
                for (i in entries.indices) {
                    val entry = entries[i]
                    val p = placements[i]
                    if (p.width <= 0 || p.height <= 0) continue
                    if (entry.bgColor != Color.Transparent) {
                        drawRect(
                            color = entry.bgColor,
                            topLeft = Offset(p.x.toFloat(), p.y.toFloat()),
                            size = Size(p.width.toFloat(), p.height.toFloat())
                        )
                    }
                }
                for (i in placements.indices) {
                    val p = placements[i]
                    if (p.width <= 0 || p.height <= 0) continue
                    val left = p.x.toFloat()
                    val top = p.y.toFloat()
                    val right = (p.x + p.width).toFloat()
                    val bottom = (p.y + p.height).toFloat()
                    if (p.y > 0) {
                        drawLine(
                            color = gridLineColor,
                            start = Offset(left, top),
                            end = Offset(right, top),
                            strokeWidth = strokePx
                        )
                    }
                    if (p.x > 0) {
                        drawLine(
                            color = gridLineColor,
                            start = Offset(left, top),
                            end = Offset(left, bottom),
                            strokeWidth = strokePx
                        )
                    }
                }
            }
    ) { measurables, constraints ->
        val totalW = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            totalTableWidth.roundToPx()
        }
        val colWidthsPx = IntArray(colCount)
        var allocated = 0
        for (c in 0 until colCount) {
            val px = if (c == colCount - 1) {
                (totalW - allocated).coerceAtLeast(1)
            } else {
                columnWidths[c].toPx().roundToInt().coerceAtLeast(1)
            }
            colWidthsPx[c] = px
            allocated += px
        }

        val placeables = ArrayList<androidx.compose.ui.layout.Placeable>(measurables.size)
        val specs = ArrayList<GridCellSpec>(measurables.size)
        for (i in measurables.indices) {
            val entry = entries[i]
            val endCol = (entry.colIndex + entry.colSpan - 1).coerceAtMost(colCount - 1)
            var cellW = 0
            for (c in entry.colIndex..endCol) cellW += colWidthsPx[c]
            val safeW = cellW.coerceAtLeast(1)
            val placeable = measurables[i].measure(
                Constraints(
                    minWidth = safeW,
                    maxWidth = safeW,
                    minHeight = 0,
                    maxHeight = Constraints.Infinity
                )
            )
            placeables += placeable
            specs += GridCellSpec(
                rowIndex = entry.rowIndex,
                colIndex = entry.colIndex,
                rowSpan = entry.rowSpan,
                colSpan = entry.colSpan,
                measuredHeightPx = placeable.height,
                verticalAlign = entry.cell.verticalAlign
            )
        }

        val gridResult = DataTableGridLayoutCalculator.compute(
            rowCount = rows.size,
            colWidthsPx = colWidthsPx,
            specs = specs
        )
        drawState.placements = gridResult.placements

        layout(totalW, gridResult.totalHeightPx.coerceAtLeast(0)) {
            for (i in placeables.indices) {
                val p = gridResult.placements[i]
                placeables[i].placeRelative(x = p.x, y = p.y + p.contentOffsetY)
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
    val isImageOnlyCell = cell.images.isNotEmpty() &&
        cell.spans.isEmpty() &&
        cell.listItems.isEmpty() &&
        cell.blocks.isEmpty() &&
        cell.endpointChips == null
    val columnHorizontalAlign = when (cell.horizontalAlign) {
        "center" -> Alignment.CenterHorizontally
        "end" -> Alignment.End
        "start" -> Alignment.Start
        else -> if (cell.alignCenter || isImageOnlyCell) Alignment.CenterHorizontally else Alignment.Start
    }
    val imageRowArrangement = when (columnHorizontalAlign) {
        Alignment.CenterHorizontally -> Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
        Alignment.End -> Arrangement.spacedBy(6.dp, Alignment.End)
        else -> Arrangement.spacedBy(6.dp, Alignment.Start)
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = columnHorizontalAlign
    ) {
        if (cell.images.isNotEmpty()) {
            val context = LocalContext.current
            val captionText = remember(cell.spans) {
                buildString { appendPlainSpans(this, cell.spans) }.trim()
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = imageRowArrangement,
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
                            .size(224)
                            .crossfade(false)
                            .build()
                    }
                    RatedImageGate(
                        imageKey = resolved.fullUrl.ifBlank { resolved.thumbnailUrl },
                        rating = resolved.contentRating,
                        shape = RoundedCornerShape(6.dp),
                        minHeight = 0.dp,
                        compact = true
                    ) {
                        AsyncImage(
                            model = imageRequest,
                            contentDescription = resolved.caption,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .height(76.dp)
                                .widthIn(min = 44.dp, max = 96.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onImageClick(resolved) }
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
