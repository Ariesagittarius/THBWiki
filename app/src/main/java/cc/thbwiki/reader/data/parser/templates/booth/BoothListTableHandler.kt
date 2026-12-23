package cc.thbwiki.reader.data.parser.templates.booth

import cc.thbwiki.reader.data.model.BoothEntry
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled dual-channel table handler for THBWiki `模板:摊位列表` (768+ pages):
 * - **Pass 1 (Contract-first)**: `.template-booth-list` / `[data-thb-block="booth-list"]` with
 *   optional cell slot classes `.template-booth-code/-circle/-official/-promo/-note`.
 * - **Pass 2 (Legacy heuristic)**: header text matching `"摊位编号"` + `"社团"`.
 */
object BoothListTableHandler : TableTemplateHandler {
    override val id: String = "booth_list"
    override val priority: Int = 87

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.size < 2) return false
        if (table.hasClass(TemplateContract.CLASS_BOOTH_LIST) ||
            TemplateContract.blockType(table) == "booth-list"
        ) {
            return true
        }
        val headers = trs.first().select("> th").map { it.text().trim() }
        if (headers.size < 2) return false
        return headers.any { it.contains("摊位编号") || it == "摊位号" || it == "摊位" } &&
            headers.any { it.contains("社团") || it.contains("名称") }
    }

    override fun parse(table: Element, trs: List<Element>, ctx: TemplateParseContext): WikiBlock? {
        val headers = trs.first().select("> th").map { it.text().trim() }
        val codeIdx = headers.indexOfFirst { it.contains("摊位") }.coerceAtLeast(0)
        val nameIdx = headers.indexOfFirst { it.contains("社团") || it.contains("名称") }
            .let { if (it < 0) 1 else it }
        val officialIdx = headers.indexOfFirst { it.contains("官网") || it.contains("主页") }
        val promoIdx = headers.indexOfFirst { it.contains("宣传") || it.contains("情报") }
        val noteIdx = headers.indexOfFirst { it.contains("备注") || it.contains("说明") }

        val dataRows = if (headers.isNotEmpty()) trs.drop(1) else trs
        val booths = mutableListOf<BoothEntry>()
        for (tr in dataRows) {
            val cells = tr.select("> td, > th")
            val codeCell = tr.selectFirst("> .${TemplateContract.CLASS_BOOTH_CODE}") ?: cells.getOrNull(codeIdx)
            val nameCell = tr.selectFirst("> .${TemplateContract.CLASS_BOOTH_CIRCLE}") ?: cells.getOrNull(nameIdx)
            if (codeCell == null || nameCell == null) continue

            val code = ctx.extractLinePreservingText(codeCell).replace("\n", " / ").trim()
            val circleSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(nameCell.childNodes()))
            val circlePlain = nameCell.text().trim()
            if (code.isBlank() && circlePlain.isBlank()) continue

            val officialCell = tr.selectFirst("> .${TemplateContract.CLASS_BOOTH_OFFICIAL}")
                ?: officialIdx.takeIf { it in cells.indices }?.let { cells[it] }
            val promoCell = tr.selectFirst("> .${TemplateContract.CLASS_BOOTH_PROMO}")
                ?: promoIdx.takeIf { it in cells.indices }?.let { cells[it] }
            val noteCell = tr.selectFirst("> .${TemplateContract.CLASS_BOOTH_NOTE}")
                ?: noteIdx.takeIf { it in cells.indices }?.let { cells[it] }

            val officialLinks = officialCell?.let {
                ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(it.childNodes()))
            }.orEmpty()
            val promoLinks = promoCell?.let {
                ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(it.childNodes()))
            }.orEmpty()
            val noteSpans = noteCell?.let {
                ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(it.childNodes()))
            }.orEmpty()

            booths += BoothEntry(
                code = code,
                circleSpans = circleSpans,
                circlePlainName = circlePlain,
                officialLinks = officialLinks,
                promoLinks = promoLinks,
                noteSpans = noteSpans
            )
        }
        if (booths.isEmpty()) return null
        return WikiBlock.BoothDirectory(
            title = "摊位信息",
            booths = booths
        )
    }
}
