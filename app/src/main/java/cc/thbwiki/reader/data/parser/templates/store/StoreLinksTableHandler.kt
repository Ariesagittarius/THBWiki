package cc.thbwiki.reader.data.parser.templates.store

import cc.thbwiki.reader.data.model.StoreChannel
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled table handler for THBWiki `模板:通贩列表` (26,803+ pages):
 * `<table class="wikitable doujininfo"><tr><th colspan="3">通贩信息</th></tr>...`
 */
object StoreLinksTableHandler : TableTemplateHandler {
    override val id: String = "store_links"
    override val priority: Int = 88

    private val CHANNEL_LABELS = setOf("官方通贩", "授权代理", "代购", "通贩", "数字版", "实体版", "预售", "线上通贩")

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.size < 2) return false
        val firstRowText = trs.first().text().trim()
        if (firstRowText == "通贩信息" || firstRowText == "通贩列表" || firstRowText == "购买信息") {
            return true
        }
        if (table.hasClass("doujininfo")) {
            val labelMatches = trs.drop(1).count { tr ->
                val firstCell = tr.selectFirst("> td.label, > th, > td")?.text()?.trim().orEmpty()
                firstCell in CHANNEL_LABELS
            }
            if (labelMatches >= 1 && trs.size <= 8) return true
        }
        return false
    }

    override fun parse(table: Element, trs: List<Element>, ctx: TemplateParseContext): WikiBlock? {
        val firstRow = trs.first()
        val firstCells = firstRow.select("> th, > td")
        val hasTitleRow = firstCells.size == 1 && firstCells.first().tagName().equals("th", ignoreCase = true)
        val title = if (hasTitleRow) firstCells.first().text().trim().ifBlank { "通贩信息" } else "通贩信息"
        val bodyRows = if (hasTitleRow) trs.drop(1) else trs

        val channels = mutableListOf<StoreChannel>()
        for (tr in bodyRows) {
            val cells = tr.select("> th, > td")
            if (cells.size < 2) continue
            val label = cells[0].text().trim()
            val valueSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cells[1].childNodes()))
            if (label.isNotBlank() && valueSpans.isNotEmpty()) {
                channels += StoreChannel(label = label, spans = valueSpans)
            }
        }
        if (channels.isEmpty()) return null
        return WikiBlock.StoreLinks(title = title, channels = channels)
    }
}
