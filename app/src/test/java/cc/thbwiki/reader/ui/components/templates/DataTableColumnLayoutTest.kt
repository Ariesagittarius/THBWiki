package cc.thbwiki.reader.ui.components.templates

import cc.thbwiki.reader.data.model.TableCell
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DataTableColumnLayoutTest {

    @Test
    fun singleColumnTableExpandsToFullContainerWidthWithoutHorizontalScroll() {
        // Reproduces single-column tables like `沙盒/网页游戏` bottom `游戏玩法` box
        val table = WikiBlock.DataTable(
            headers = listOf(
                TableCell(
                    spans = listOf(WikiInlineSpan.Text("游戏玩法")),
                    isHeader = true
                )
            ),
            rows = listOf(
                listOf(
                    TableCell(
                        spans = listOf(WikiInlineSpan.Text("点击方向链接即可控制角色移动，到达终点通关。"))
                    )
                )
            )
        )

        val estimated = DataTableColumnLayoutCalculator.estimateNaturalColumnWidthsDp(table)
        assertEquals(1, estimated.size)
        assertTrue("Natural single column width is capped at 224dp", estimated[0] <= 224f)

        val availableCardWidth = 360f
        val layout = DataTableColumnLayoutCalculator.resolveColumnLayout(
            estimatedColumnWidthsDp = estimated,
            availableWidthDp = availableCardWidth
        )
        assertFalse("Single-column table must disable unnecessary horizontal scroll", layout.needsHorizontalScroll)
        assertEquals(availableCardWidth, layout.totalTableWidthDp, 0.001f)
        assertEquals(
            availableCardWidth - DataTableColumnLayoutCalculator.ROW_HORIZONTAL_PADDING_DP,
            layout.columnWidthsDp.single(),
            0.001f
        )
    }

    @Test
    fun narrowMultiColumnTableProportionallyScalesToFillContainerAndKeepsColSpanAligned() {
        val estimated = listOf(80f, 160f) // sum = 240dp + 16dp = 256dp < 360dp
        val availableWidth = 360f
        val expectedColumnsSum = availableWidth - DataTableColumnLayoutCalculator.ROW_HORIZONTAL_PADDING_DP

        val layout = DataTableColumnLayoutCalculator.resolveColumnLayout(
            estimatedColumnWidthsDp = estimated,
            availableWidthDp = availableWidth
        )

        assertFalse(layout.needsHorizontalScroll)
        assertEquals(availableWidth, layout.totalTableWidthDp, 0.001f)
        assertEquals(2, layout.columnWidthsDp.size)
        // Exact sum guarantees zero right-side whitespace and exact colSpan=2 alignment
        val spannedWidth = layout.columnWidthsDp[0] + layout.columnWidthsDp[1]
        assertEquals(expectedColumnsSum, spannedWidth, 0.001f)
        // Proportional 1:2 ratio preserved
        val ratio = layout.columnWidthsDp[1] / layout.columnWidthsDp[0]
        assertTrue("Expected ~2.0 ratio, got $ratio", ratio in 1.95f..2.05f)
    }

    @Test
    fun wideMultiColumnTableKeepsExactWidthsAndEnablesHorizontalScroll() {
        val estimated = listOf(96f, 224f, 180f, 160f) // sum = 660dp + 16dp = 676dp > 360dp
        val availableWidth = 360f

        val layout = DataTableColumnLayoutCalculator.resolveColumnLayout(
            estimatedColumnWidthsDp = estimated,
            availableWidthDp = availableWidth
        )

        assertTrue(layout.needsHorizontalScroll)
        assertEquals(estimated, layout.columnWidthsDp)
        assertEquals(660f + DataTableColumnLayoutCalculator.ROW_HORIZONTAL_PADDING_DP, layout.totalTableWidthDp, 0.001f)
    }

    @Test
    fun colSpanTableStretchesNarrowColumnsWhilePreservingExactColumnSum() {
        val table = WikiBlock.DataTable(
            headers = listOf(
                TableCell(spans = listOf(WikiInlineSpan.Text("键位")), isHeader = true),
                TableCell(spans = listOf(WikiInlineSpan.Text("操作")), isHeader = true)
            ),
            rows = listOf(
                listOf(
                    TableCell(spans = listOf(WikiInlineSpan.Text("基本控制")), colSpan = 2, isHeader = true),
                    TableCell(isColSpanContinuation = true)
                ),
                listOf(
                    TableCell(spans = listOf(WikiInlineSpan.Text("Z"))),
                    TableCell(spans = listOf(WikiInlineSpan.Text("射击")))
                )
            )
        )

        val estimated = DataTableColumnLayoutCalculator.estimateNaturalColumnWidthsDp(table)
        val layout = DataTableColumnLayoutCalculator.resolveColumnLayout(
            estimatedColumnWidthsDp = estimated,
            availableWidthDp = 412f
        )
        assertFalse(layout.needsHorizontalScroll)
        assertEquals(412f, layout.totalTableWidthDp, 0.001f)
        assertEquals(
            412f - DataTableColumnLayoutCalculator.ROW_HORIZONTAL_PADDING_DP,
            layout.columnWidthsDp.sum(),
            0.001f
        )
    }

    @Test
    fun gridCalculatorSpansRowSpanCellsFullBleedAndVerticallyCentersContent() {
        val colWidthsPx = intArrayOf(80, 70, 120, 80, 150)
        // Row 0: col 0 spans 2 rows (cover image, 100px tall); col 1..4 spans 4 cols (40px tall)
        // Row 1: col 1..4 single-row cells (40px tall)
        // Sum of row0 + row1 = 80px < 100px => +10px each => row0 = 50px, row1 = 50px
        val specs = listOf(
            GridCellSpec(rowIndex = 0, colIndex = 0, rowSpan = 2, colSpan = 1, measuredHeightPx = 100),
            GridCellSpec(rowIndex = 0, colIndex = 1, rowSpan = 1, colSpan = 4, measuredHeightPx = 40),
            GridCellSpec(rowIndex = 1, colIndex = 1, rowSpan = 1, colSpan = 1, measuredHeightPx = 40),
            GridCellSpec(rowIndex = 1, colIndex = 2, rowSpan = 1, colSpan = 1, measuredHeightPx = 40),
            GridCellSpec(rowIndex = 1, colIndex = 3, rowSpan = 1, colSpan = 1, measuredHeightPx = 40),
            GridCellSpec(rowIndex = 1, colIndex = 4, rowSpan = 1, colSpan = 1, measuredHeightPx = 40)
        )

        val result = DataTableGridLayoutCalculator.compute(
            rowCount = 2,
            colWidthsPx = colWidthsPx,
            specs = specs
        )

        assertEquals(100, result.totalHeightPx)
        assertEquals(50, result.rowHeightsPx[0])
        assertEquals(50, result.rowHeightsPx[1])

        // Cover cell spans full height (0..100) with zero gap
        val cover = result.placements[0]
        assertEquals(0, cover.x)
        assertEquals(0, cover.y)
        assertEquals(80, cover.width)
        assertEquals(100, cover.height)
        assertEquals(0, cover.contentOffsetY)

        // Title cell spans col 1..4 full-bleed (x=80, w=420, h=50) and vertically centers 40px text (+5px)
        val title = result.placements[1]
        assertEquals(80, title.x)
        assertEquals(0, title.y)
        assertEquals(420, title.width)
        assertEquals(50, title.height)
        assertEquals(5, title.contentOffsetY)

        // Row 1 cells start flush at y=50
        assertEquals(50, result.placements[2].y)
        assertEquals(50, result.placements[2].height)
    }

    @Test
    fun gridCalculatorHonorsExplicitTopAndBottomVerticalAlignment() {
        val colWidthsPx = intArrayOf(100, 100, 100)
        val specs = listOf(
            GridCellSpec(rowIndex = 0, colIndex = 0, rowSpan = 1, colSpan = 1, measuredHeightPx = 100),
            GridCellSpec(rowIndex = 0, colIndex = 1, rowSpan = 1, colSpan = 1, measuredHeightPx = 40, verticalAlign = "top"),
            GridCellSpec(rowIndex = 0, colIndex = 2, rowSpan = 1, colSpan = 1, measuredHeightPx = 40, verticalAlign = "bottom")
        )

        val result = DataTableGridLayoutCalculator.compute(1, colWidthsPx, specs)
        assertEquals(0, result.placements[1].contentOffsetY)
        assertEquals(60, result.placements[2].contentOffsetY)
    }

    @Test
    fun computeEffectiveRowSpanCountsContiguousContinuationsSafely() {
        val rows = listOf(
            listOf(TableCell(rowSpan = 5), TableCell()),
            listOf(TableCell(isRowSpanContinuation = true), TableCell()),
            listOf(TableCell(isRowSpanContinuation = true), TableCell()),
            listOf(TableCell(), TableCell())
        )
        assertEquals(3, DataTableGridLayoutCalculator.computeEffectiveRowSpan(rows, startRow = 0, colIndex = 0))
        assertEquals(1, DataTableGridLayoutCalculator.computeEffectiveRowSpan(rows, startRow = 3, colIndex = 0))
    }
}
