package cc.thbwiki.reader.data.parser.templates.pager

import cc.thbwiki.reader.data.model.PagerLink
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled dual-channel table template handler for THBWiki `模板:子页导航` (2,256+ pages):
 * - **Pass 1 (Contract-first)**: `.template-subpage-nav` / `[data-thb-block="pager"]` with
 *   explicit slots `.template-subpage-nav-prev`, `-center`, `-next` (or `data-thb-slot`).
 * - **Pass 2 (Legacy heuristic)**: 1-row 2..5-cell `< | prev | center | next | >` table.
 *
 * Preserves ALL branching links in `prev` and `next` cells (e.g. `东方永夜抄/Stage 5` linking
 * to both `Stage 4A` / `Stage 4B` and `Stage 6A` / `Stage 6B`).
 */
object PagePagerTableHandler : TableTemplateHandler {
    override val id: String = "page_pager"
    override val priority: Int = 95

    private val leftArrows = setOf("<", "←", "«", "‹")
    private val rightArrows = setOf(">", "→", "»", "›")
    private val allArrows = leftArrows + rightArrows

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (table.hasClass(TemplateContract.CLASS_SUBPAGE_NAV) ||
            TemplateContract.blockType(table) == "pager"
        ) {
            return trs.isNotEmpty()
        }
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
        // Pass 1: Explicit slot extraction when template classes or data-thb-slot are present
        val slotPrev = TemplateContract.findSlot(table, "prev", TemplateContract.CLASS_SUBPAGE_NAV_PREV)
        val slotCenter = TemplateContract.findSlot(table, "center", TemplateContract.CLASS_SUBPAGE_NAV_CENTER)
        val slotNext = TemplateContract.findSlot(table, "next", TemplateContract.CLASS_SUBPAGE_NAV_NEXT)

        val prevCell: Element?
        val centerCell: Element?
        val nextCell: Element?

        if (slotPrev != null || slotCenter != null || slotNext != null) {
            prevCell = slotPrev
            centerCell = slotCenter
            nextCell = slotNext
        } else {
            val cells = trs.firstOrNull()?.select("> td, > th") ?: return null
            val firstTxt = cells.firstOrNull()?.text()?.trim().orEmpty()
            val lastTxt = cells.lastOrNull()?.text()?.trim().orEmpty()
            val hasLeftArrow = firstTxt in leftArrows ||
                cells.firstOrNull()?.hasClass(TemplateContract.CLASS_SUBPAGE_NAV_ARROW_PREV) == true
            val hasRightArrow = lastTxt in rightArrows ||
                cells.lastOrNull()?.hasClass(TemplateContract.CLASS_SUBPAGE_NAV_ARROW_NEXT) == true

            val contentCells = cells.filter { c ->
                val t = c.text().trim()
                t.isNotEmpty() &&
                    t !in allArrows &&
                    !c.hasClass(TemplateContract.CLASS_SUBPAGE_NAV_ARROW_PREV) &&
                    !c.hasClass(TemplateContract.CLASS_SUBPAGE_NAV_ARROW_NEXT)
            }
            if (contentCells.size !in 1..3) return null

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
        }

        val prevLinks = extractPagerLinks(prevCell, ctx)
        val nextLinks = extractPagerLinks(nextCell, ctx)
        val centerA = centerCell?.selectFirst("a[href]")
        val centerTarget = centerA?.let { ctx.extractWikiTarget(it) }
        val centerTitle = centerA?.text()?.trim()?.takeIf { it.isNotBlank() }
            ?: centerCell?.text()?.trim()?.takeIf { it.isNotBlank() }

        if (prevLinks.isEmpty() && nextLinks.isEmpty() && centerTarget == null) return null

        val firstPrev = prevLinks.firstOrNull()
        val firstNext = nextLinks.firstOrNull()
        return WikiBlock.PagePager(
            prevTitle = firstPrev?.title,
            prevTarget = firstPrev?.targetPage,
            centerTitle = centerTitle,
            centerTarget = centerTarget,
            nextTitle = firstNext?.title,
            nextTarget = firstNext?.targetPage,
            prevLinks = prevLinks,
            nextLinks = nextLinks
        )
    }

    private fun extractPagerLinks(cell: Element?, ctx: TemplateParseContext): List<PagerLink> {
        if (cell == null) return emptyList()
        val seen = HashSet<String>()
        val links = mutableListOf<PagerLink>()
        for (a in cell.select("a[href]")) {
            val target = ctx.extractWikiTarget(a) ?: continue
            val title = a.text().trim().ifBlank { target }
            if (seen.add("$title|$target")) {
                links += PagerLink(title = title, targetPage = target)
            }
        }
        return links
    }
}
