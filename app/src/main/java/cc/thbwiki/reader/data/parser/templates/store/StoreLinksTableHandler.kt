package cc.thbwiki.reader.data.parser.templates.store

import cc.thbwiki.reader.data.model.StoreChannel
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled dual-channel table handler for THBWiki `模板:通贩列表` (26,853+ pages):
 * - **Pass 1 (Contract-first)**: `.template-store-links` or `[data-thb-block="kv-card"][data-thb-variant="store-links"]`.
 * - **Pass 2 (Legacy heuristic)**: `<table class="wikitable doujininfo">` with Chinese store headers/channel labels.
 */
object StoreLinksTableHandler : TableTemplateHandler {
    override val id: String = "store_links"
    override val priority: Int = 88

    private val CHANNEL_LABELS = setOf("官方通贩", "授权代理", "代购", "通贩", "数字版", "实体版", "预售", "线上通贩")

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.isEmpty()) return false
        // Pass 1: Explicit semantic contract
        if (table.hasClass(TemplateContract.CLASS_STORE_LINKS) ||
            (TemplateContract.blockType(table) == "kv-card" && TemplateContract.variant(table) == "store-links")
        ) {
            return true
        }
        // Pass 2: Legacy heuristic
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
        val firstCell = firstCells.firstOrNull()
        val hasTitleRow = firstCells.size == 1 && firstCell != null && firstCell.tagName().equals("th", ignoreCase = true)
        val title = if (hasTitleRow) firstCell?.text()?.trim().orEmpty().ifBlank { "通贩信息" } else "通贩信息"
        val bodyRows = if (hasTitleRow) trs.drop(1) else trs

        val channels = mutableListOf<StoreChannel>()
        for (tr in bodyRows) {
            val labelSlot = TemplateContract.findSlot(tr, "label")
            val valueSlot = TemplateContract.findSlot(tr, "value")
            if (labelSlot != null && valueSlot != null) {
                val label = labelSlot.text().trim()
                val valueSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(valueSlot.childNodes()))
                if (label.isNotBlank() && valueSpans.isNotEmpty()) {
                    channels += StoreChannel(label = label, spans = valueSpans)
                }
                continue
            }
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
