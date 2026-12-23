package cc.thbwiki.reader.data.parser.templates.sysreq

import cc.thbwiki.reader.data.model.SystemReqSpec
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled dual-channel table handler for THBWiki `模板:软件配置需求` / `官方游戏配置需求` (944+ pages):
 * - **Pass 1 (Contract-first)**: `.template-sysreq` or `[data-thb-block="kv-card"][data-thb-variant="sysreq"]`.
 * - **Pass 2 (Legacy heuristic)**: Chinese header & hardware spec keywords.
 */
object SystemReqTableHandler : TableTemplateHandler {
    override val id: String = "system_requirements"
    override val priority: Int = 86

    private val HEADER_KEYWORDS = listOf("配置需求", "环境需求", "游戏环境", "软件配置", "运行环境", "系统需求", "配置要求", "推荐配置", "最低配置")
    private val SPEC_KEYWORDS = listOf("操作系统", "系统", "OS", "CPU", "处理器", "内存", "显卡", "显示卡", "硬盘", "声卡", "DirectX", "分辨率", "控制器")

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.size < 2) return false
        // Pass 1: Explicit semantic contract
        if (table.hasClass(TemplateContract.CLASS_SYSREQ) ||
            (TemplateContract.blockType(table) == "kv-card" && TemplateContract.variant(table) == "sysreq")
        ) {
            return true
        }
        // Pass 2: Legacy Chinese keyword heuristic
        val firstCells = trs.first().select("> th, > td")
        val firstCell = firstCells.firstOrNull() ?: return false
        if (firstCells.size != 1 || !firstCell.tagName().equals("th", ignoreCase = true)) return false
        val headerText = firstCell.text().trim()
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
        val firstCells = trs.first().select("> th, > td")
        val firstCell = firstCells.firstOrNull()
        val hasTitleRow = firstCells.size == 1 && firstCell != null && firstCell.tagName().equals("th", ignoreCase = true)
        val title = if (hasTitleRow) trs.first().text().trim().ifBlank { "配置需求" } else "配置需求"
        var subtitle = ""
        val specs = mutableListOf<SystemReqSpec>()
        val notes = mutableListOf<List<WikiInlineSpan>>()

        val bodyRows = if (hasTitleRow) trs.drop(1) else trs
        for (tr in bodyRows) {
            val cells = tr.select("> th, > td")
            when (cells.size) {
                1 -> {
                    val cell = cells.firstOrNull() ?: continue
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
