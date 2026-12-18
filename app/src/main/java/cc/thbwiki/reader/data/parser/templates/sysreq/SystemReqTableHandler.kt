package cc.thbwiki.reader.data.parser.templates.sysreq

import cc.thbwiki.reader.data.model.SystemReqSpec
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled table handler for THBWiki `模板:软件配置需求` (944+ pages, e.g. `东方绯想天`, `东方萃梦想`):
 * `<table class="wikitable"><tr><th colspan="2">配置需求</th></tr><tr><td><b>CPU</b></td><td>...</td></tr>...`
 */
object SystemReqTableHandler : TableTemplateHandler {
    override val id: String = "system_requirements"
    override val priority: Int = 86

    private val HEADER_KEYWORDS = listOf("配置需求", "环境需求", "游戏环境", "软件配置", "运行环境", "系统需求", "配置要求", "推荐配置", "最低配置")
    private val SPEC_KEYWORDS = listOf("操作系统", "系统", "OS", "CPU", "处理器", "内存", "显卡", "显示卡", "硬盘", "声卡", "DirectX", "分辨率", "控制器")

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.size < 2) return false
        val firstCells = trs.first().select("> th, > td")
        if (firstCells.size != 1 || !firstCells.first().tagName().equals("th", ignoreCase = true)) return false
        val headerText = firstCells.first().text().trim()
        if (HEADER_KEYWORDS.none { headerText.contains(it) }) return false

        val specRowCount = trs.drop(1).count { tr ->
            val cells = tr.select("> th, > td")
            cells.size == 2 && SPEC_KEYWORDS.any { kw ->
                cells[0].text().trim().contains(kw, ignoreCase = true)
            }
        }
        return specRowCount >= 2
    }

    override fun parse(table: Element, trs: List<Element>, ctx: TemplateParseContext): WikiBlock? {
        val title = trs.first().text().trim().ifBlank { "配置需求" }
        var subtitle = ""
        val specs = mutableListOf<SystemReqSpec>()
        val notes = mutableListOf<List<WikiInlineSpan>>()

        for (tr in trs.drop(1)) {
            val cells = tr.select("> th, > td")
            when (cells.size) {
                1 -> {
                    val cell = cells.first()
                    if (cell.tagName().equals("th", ignoreCase = true) && specs.isEmpty() && subtitle.isBlank()) {
                        subtitle = cell.text().trim()
                    } else {
                        val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cell.childNodes()))
                        if (spans.isNotEmpty()) notes += spans
                    }
                }
                2 -> {
                    val label = cells[0].text().trim()
                    val valueSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cells[1].childNodes()))
                    if (label.isNotBlank() && valueSpans.isNotEmpty()) {
                        specs += SystemReqSpec(label = label, valueSpans = valueSpans)
                    }
                }
            }
        }
        if (specs.isEmpty()) return null
        return WikiBlock.SystemRequirements(
            title = title,
            subtitle = subtitle,
            specs = specs,
            notes = notes
        )
    }
}
