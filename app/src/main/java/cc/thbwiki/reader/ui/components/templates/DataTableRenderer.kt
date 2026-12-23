package cc.thbwiki.reader.ui.components.templates

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.TableCell
import cc.thbwiki.reader.data.model.TableRowMeta
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.ui.components.NestedListView
import cc.thbwiki.reader.ui.components.CompactTableAudioPlayer
import cc.thbwiki.reader.ui.components.WikiBlockView
import cc.thbwiki.reader.ui.components.WikiRichText
import coil.compose.AsyncImage

/**
 * Decoupled renderer for MediaWiki `wikitable` / `sortable` data tables.
 * Supports 2D `rowspan`/`colspan` expanded rows:
 * - In default unsorted order, `isRowSpanContinuation` cells render blank so vertically merged
 *   groups read cleanly like the web layout while staying strictly aligned to their columns.
 * - When sorted by any column, carried `isRowSpanContinuation` values are shown on every row
 *   so sorted results keep their full context (stage, character, spellcard, etc.).
 */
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
    modifier: Modifier = Modifier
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
        val colCount = remember(table) {
            maxOf(table.headers.size, table.rows.maxOfOrNull { it.size } ?: 0)
        }
        val columnWidths = remember(table, colCount) {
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

            List(colCount) { widths[it].dp }
        }
        val totalTableWidth = remember(columnWidths) {
            columnWidths.fold(16.dp) { acc, w -> acc + w }
        }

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

        val scrollState = rememberScrollState()
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scrollState)
            ) {
                if (table.headers.isNotEmpty()) {
                    Row(
                        modifier = Modifier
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
                        Row(
                            modifier = Modifier
                                .width(totalTableWidth)
                                .background(
                                    if (isGroupExpanded) {
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.52f)
                                    } else {
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.34f)
                                    }
                                )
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
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = when {
                                            isGroupExpanded -> "收起"
                                            childCount > 0 -> "展开 ($childCount)"
                                            else -> "展开"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Icon(
                                        imageVector = if (isGroupExpanded) {
                                            Icons.Rounded.KeyboardArrowUp
                                        } else {
                                            Icons.Rounded.KeyboardArrowDown
                                        },
                                        contentDescription = if (isGroupExpanded) "收起" else "展开",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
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
            val captionText = buildString { appendPlainSpans(this, cell.spans) }.trim()
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                cell.images.forEach { img ->
                    val resolved = if (img.caption.isBlank() && captionText.isNotBlank()) {
                        img.copy(caption = captionText)
                    } else img
                    AsyncImage(
                        model = resolved.thumbnailUrl,
                        contentDescription = resolved.caption,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .heightIn(min = 44.dp, max = 78.dp)
                            .widthIn(min = 44.dp, max = 92.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .clickable { onImageClick(resolved) }
                            .padding(3.dp)
                    )
                }
            }
        }
        if (cell.spans.isNotEmpty()) {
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
