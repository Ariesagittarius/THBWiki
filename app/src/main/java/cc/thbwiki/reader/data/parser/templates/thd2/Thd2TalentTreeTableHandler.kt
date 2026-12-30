package cc.thbwiki.reader.data.parser.templates.thd2

import cc.thbwiki.reader.data.model.Thd2TalentTier
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Dedicated decoupled handler for `模板:THD2天赋` (Dota-style symmetrical talent tree).
 */
object Thd2TalentTreeTableHandler : TableTemplateHandler {
    override val id: String = "thd2_talent_tree"
    override val priority: Int = 86

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.size !in 3..8) return false
        val headerCells = trs.first().select("> td, > th")
        if (headerCells.size != 1) return false
        val headerText = headerCells[0].text().trim()
        if (!headerText.contains("天赋树")) return false

        val bodyRows = trs.drop(1)
        return bodyRows.isNotEmpty() && bodyRows.all { tr ->
            val cells = tr.select("> td, > th")
            cells.size == 3 && cells[1].text().trim().toIntOrNull() != null
        }
    }

    override fun parse(
        table: Element,
        trs: List<Element>,
        ctx: TemplateParseContext
    ): WikiBlock.Thd2TalentTree? {
        val title = trs.first().text().trim().ifBlank { "天赋树" }
        val tiers = trs.drop(1).mapNotNull { tr ->
            val cells = tr.select("> td, > th")
            if (cells.size != 3) return@mapNotNull null
            val level = cells[1].text().trim()
            val leftSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cells[0].childNodes()))
            val rightSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cells[2].childNodes()))
            if (level.isBlank() || (leftSpans.isEmpty() && rightSpans.isEmpty())) null
            else Thd2TalentTier(
                level = level,
                leftSpans = leftSpans,
                rightSpans = rightSpans
            )
        }
        if (tiers.isEmpty()) return null
        return WikiBlock.Thd2TalentTree(title = title, tiers = tiers)
    }
}
