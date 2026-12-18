package cc.thbwiki.reader.data.parser.templates.booth

import cc.thbwiki.reader.data.model.BoothEntry
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled table handler for THBWiki `模板:摊位列表` (`上海THONLY/第9届摊位`, `东方华月宴` etc.):
 * `<table class="wikitable doujininfo"><tr><th>摊位编号</th><th>社团名称</th><th>官网页面</th><th>宣传页面</th><th>备注</th></tr>...`
 */
object BoothListTableHandler : TableTemplateHandler {
    override val id: String = "booth_list"
    override val priority: Int = 87

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.size < 2) return false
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

        val booths = mutableListOf<BoothEntry>()
        for (tr in trs.drop(1)) {
            val cells = tr.select("> td, > th")
            if (cells.size <= nameIdx) continue
            val code = ctx.extractLinePreservingText(cells[codeIdx]).replace("\n", " / ").trim()
            val nameCell = cells[nameIdx]
            val circleSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(nameCell.childNodes()))
            val circlePlain = nameCell.text().trim()
            if (code.isBlank() && circlePlain.isBlank()) continue

            val officialLinks = if (officialIdx in cells.indices) {
                ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cells[officialIdx].childNodes()))
            } else emptyList()
            val promoLinks = if (promoIdx in cells.indices) {
                ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cells[promoIdx].childNodes()))
            } else emptyList()
            val noteSpans = if (noteIdx in cells.indices) {
                ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cells[noteIdx].childNodes()))
            } else emptyList()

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
