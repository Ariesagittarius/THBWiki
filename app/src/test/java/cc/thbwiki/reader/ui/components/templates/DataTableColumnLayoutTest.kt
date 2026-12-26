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
}
