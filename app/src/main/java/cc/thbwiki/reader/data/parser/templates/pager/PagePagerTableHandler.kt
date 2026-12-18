package cc.thbwiki.reader.data.parser.templates.pager

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled table template handler for THBWiki's 1-row Prev/Next Chapter Pager
 * (`< | prev | center | next | >`).
 */
object PagePagerTableHandler : TableTemplateHandler {
    override val id: String = "page_pager"
    override val priority: Int = 95

    private val leftArrows = setOf("<", "←", "«", "‹")
    private val rightArrows = setOf(">", "→", "»", "›")
    private val allArrows = leftArrows + rightArrows

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.size != 1 || table.hasClass("infobox") || table.hasClass("tt-table")) return false
        val cells = trs.first().select("> td, > th")
        if (cells.size !in 2..5) return false
        val firstTxt = cells.firstOrNull()?.text()?.trim().orEmpty()
        val lastTxt = cells.lastOrNull()?.text()?.trim().orEmpty()
        return firstTxt in leftArrows || lastTxt in rightArrows
    }

    override fun parse(
        table: Element,
        trs: List<Element>,
        ctx: TemplateParseContext
    ): WikiBlock? {
        val cells = trs.firstOrNull()?.select("> td, > th") ?: return null
        val firstTxt = cells.firstOrNull()?.text()?.trim().orEmpty()
        val lastTxt = cells.lastOrNull()?.text()?.trim().orEmpty()
        val hasLeftArrow = firstTxt in leftArrows
        val hasRightArrow = lastTxt in rightArrows

        val contentCells = cells.filter { c ->
            val t = c.text().trim()
            t.isNotEmpty() && t !in allArrows
        }
        if (contentCells.size !in 1..3) return null

        val prevCell: Element?
        val centerCell: Element?
        val nextCell: Element?
        when {
            contentCells.size == 3 -> {
                prevCell = contentCells[0]
                centerCell = contentCells[1]
                nextCell = contentCells[2]
            }
            contentCells.size == 2 && hasLeftArrow && !hasRightArrow -> {
                prevCell = contentCells[0]
                centerCell = contentCells[1]
                nextCell = null
            }
            contentCells.size == 2 && !hasLeftArrow && hasRightArrow -> {
                prevCell = null
                centerCell = contentCells[0]
                nextCell = contentCells[1]
            }
            contentCells.size == 2 -> {
                prevCell = contentCells[0]
                centerCell = null
                nextCell = contentCells[1]
            }
            hasLeftArrow && !hasRightArrow -> {
                prevCell = contentCells[0]
                centerCell = null
                nextCell = null
            }
            else -> {
                prevCell = null
                centerCell = null
                nextCell = contentCells[0]
            }
        }

        val prevA = prevCell?.selectFirst("a[href]")
        val centerA = centerCell?.selectFirst("a[href]")
        val nextA = nextCell?.selectFirst("a[href]")
        val prevTarget = prevA?.let { ctx.extractWikiTarget(it) }
        val centerTarget = centerA?.let { ctx.extractWikiTarget(it) }
        val nextTarget = nextA?.let { ctx.extractWikiTarget(it) }

        if (prevTarget == null && nextTarget == null && centerTarget == null) return null

        return WikiBlock.PagePager(
            prevTitle = prevA?.text()?.trim(),
            prevTarget = prevTarget,
            centerTitle = centerA?.text()?.trim() ?: centerCell?.text()?.trim(),
            centerTarget = centerTarget,
            nextTitle = nextA?.text()?.trim(),
            nextTarget = nextTarget
        )
    }
}
