package cc.thbwiki.reader.data.parser.templates.thd2

import cc.thbwiki.reader.data.model.Thd2SkillMeta
import cc.thbwiki.reader.data.model.Thd2SkillMetric
import cc.thbwiki.reader.data.model.Thd2SkillParameter
import cc.thbwiki.reader.data.model.Thd2SkillType
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Dedicated decoupled handler for `模板:THD2技能` (`<table class="skillsinfowrapper">`).
 *
 * Extracts header/hotkey/skill-type, icon, meta tags (`技能`/`影响`/`伤害类型`),
 * rich description, numeric parameters, cooldown/cast-range/mana metrics, flavor text,
 * and optional side-column `备注` / upgrade notes.
 */
object Thd2SkillTableHandler : TableTemplateHandler {
    override val id: String = "thd2_skill"
    override val priority: Int = 87

    override fun matches(table: Element, trs: List<Element>): Boolean {
        return table.hasClass("skillsinfowrapper") &&
            table.selectFirst("table.infobox") != null
    }

    override fun parse(
        table: Element,
        trs: List<Element>,
        ctx: TemplateParseContext
    ): WikiBlock.Thd2SkillCard? {
        val innerTable = table.selectFirst("table.infobox") ?: return null
        val innerTrs = innerTable.select("> tbody > tr, > tr")
        if (innerTrs.isEmpty()) return null

        var name = ""
        var hotkey = ""
        var skillType = Thd2SkillType.NORMAL
        var iconUrl: String? = null
        val meta = mutableListOf<Thd2SkillMeta>()
        var descriptionSpans: List<WikiInlineSpan> = emptyList()
        val parameters = mutableListOf<Thd2SkillParameter>()
        val metrics = mutableListOf<Thd2SkillMetric>()
        var flavorText = ""
        val notesSpans = mutableListOf<WikiInlineSpan>()

        // Row 0: Skill title + hotkey badge
        val headerThs = innerTrs[0].select("th")
        if (headerThs.isNotEmpty()) {
            name = headerThs[0].text().trim()
            if (headerThs.size >= 2) {
                hotkey = headerThs[1].text().trim()
            }
            val headerStyle = headerThs[0].attr("style").lowercase()
            skillType = when {
                hotkey == "天生" || headerStyle.contains("#32a6a6") -> Thd2SkillType.INNATE
                headerStyle.contains("#4c32a6") ||
                    headerStyle.contains("#6a32a6") ||
                    headerStyle.contains("#5c32a6") ||
                    headerStyle.contains("#3232a6") ||
                    headerStyle.contains("purple") ||
                    hotkey.equals("R", ignoreCase = true) ||
                    hotkey.equals("W", ignoreCase = true) && name.contains("终极") -> Thd2SkillType.ULTIMATE
                else -> Thd2SkillType.NORMAL
            }
        }

        // Row 1: Icon + Meta table (技能 / 影响 / 伤害类型) + Description
        if (innerTrs.size > 1) {
            val row1 = innerTrs[1]
            val img = row1.selectFirst("img")
            if (img != null) {
                iconUrl = ctx.extractBestImageUrl(img)?.let { ctx.deriveFullImageUrl(it) }
            }
            val detailTable = row1.select("table").lastOrNull()
            if (detailTable != null) {
                val detailRows = detailTable.select("> tbody > tr, > tr")
                if (detailRows.size >= 2) {
                    val labelCells = detailRows[0].select("> td, > th").map { it.text().trim() }
                    val valueCells = detailRows[1].select("> td, > th").map { it.text().trim() }
                    for (i in 0 until minOf(labelCells.size, valueCells.size)) {
                        if (labelCells[i].isNotBlank() && valueCells[i].isNotBlank()) {
                            meta += Thd2SkillMeta(label = labelCells[i], value = valueCells[i])
                        }
                    }
                }
                if (detailRows.size >= 3) {
                    val descCell = detailRows[2].selectFirst("> td, > th")
                    if (descCell != null) {
                        descriptionSpans = ctx.trimLeadingTrailingBlankLines(
                            ctx.parseInlineNodes(descCell.childNodes())
                        )
                    }
                }
            }
        }

        // Remaining rows (parameters, optional upgrade notes, metrics bar, italic flavor quote)
        for (row in innerTrs.drop(2)) {
            val nestedTables = row.select("table")
            if (nestedTables.isEmpty()) {
                val txt = row.text().trim()
                if (txt.isNotBlank() && flavorText.isBlank()) {
                    flavorText = txt
                }
                continue
            }

            // Metrics bar: a single-row nested table with >= 4 cells arranged as [iconTd, valueTd] pairs
            val metricRow = nestedTables.firstNotNullOfOrNull { tbl ->
                val subRows = tbl.select("> tbody > tr, > tr")
                subRows.firstOrNull { subTr ->
                    val tds = subTr.select("> td, > th")
                    tds.size >= 4 && tds.size % 2 == 0
                }
            }
            if (metricRow != null) {
                val metricTds = metricRow.select("> td, > th")
                val fallbackLabels = listOf("冷却", "施法距离", "法力消耗", "充能")
                var pairIdx = 0
                while (pairIdx * 2 + 1 < metricTds.size) {
                    val iconTd = metricTds[pairIdx * 2]
                    val valTd = metricTds[pairIdx * 2 + 1]
                    val value = valTd.text().trim()
                    if (value.isNotBlank()) {
                        val img = iconTd.selectFirst("img")
                        val anchorTitle = iconTd.selectFirst("a")?.attr("title")?.trim().orEmpty()
                        val rawLabel = anchorTitle.ifBlank { img?.attr("alt")?.trim().orEmpty() }
                            .ifBlank { fallbackLabels.getOrElse(pairIdx) { "数值" } }
                        val cleanLabel = rawLabel
                            .replace("（秒）", "")
                            .replace("(秒)", "")
                            .trim()
                        metrics += Thd2SkillMetric(
                            label = cleanLabel,
                            iconUrl = img?.let { ctx.extractBestImageUrl(it) },
                            value = value
                        )
                    }
                    pairIdx++
                }
                continue
            }

            // Parameters or extra notes rows inside nested table
            val paramCells = row.select("table td")
            for (cell in paramCells) {
                val rawText = cell.text().trim()
                if (rawText.isBlank()) continue
                val boldLabel = cell.selectFirst("b, strong")?.text()?.trim().orEmpty()
                val colonIdx = rawText.indexOfFirst { it == ':' || it == '：' }
                if (boldLabel.isNotBlank() && colonIdx >= 0) {
                    val valuePart = rawText.substring(colonIdx + 1).trim()
                    if (valuePart.isNotBlank()) {
                        parameters += Thd2SkillParameter(
                            label = boldLabel.trimEnd(':', '：').trim(),
                            valueSpans = listOf(WikiInlineSpan.Text(valuePart))
                        )
                    }
                } else if (colonIdx > 0 && colonIdx <= 18) {
                    val label = rawText.substring(0, colonIdx).trim()
                    val valuePart = rawText.substring(colonIdx + 1).trim()
                    if (label.isNotBlank() && valuePart.isNotBlank()) {
                        parameters += Thd2SkillParameter(
                            label = label,
                            valueSpans = listOf(WikiInlineSpan.Text(valuePart))
                        )
                    }
                } else {
                    val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cell.childNodes()))
                    if (spans.isNotEmpty()) {
                        if (notesSpans.isNotEmpty()) notesSpans += WikiInlineSpan.Text("\n")
                        notesSpans += spans
                    }
                }
            }
        }

        // Outer right-side `备注` cell (e.g. `东方DOTS·续·桃花岛` pages)
        val outerTds = trs.firstOrNull()?.select("> td").orEmpty()
        if (outerTds.size >= 2) {
            val rightTd = outerTds[1]
            if (rightTd.text().trim().isNotBlank()) {
                val rightSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(rightTd.childNodes()))
                if (rightSpans.isNotEmpty()) {
                    if (notesSpans.isNotEmpty()) notesSpans += WikiInlineSpan.Text("\n")
                    notesSpans += rightSpans
                }
            }
        }

        if (name.isBlank() && descriptionSpans.isEmpty()) return null

        return WikiBlock.Thd2SkillCard(
            name = name.ifBlank { "技能" },
            hotkey = hotkey,
            skillType = skillType,
            iconUrl = iconUrl,
            meta = meta,
            descriptionSpans = descriptionSpans,
            parameters = parameters,
            metrics = metrics,
            flavorText = flavorText,
            notesSpans = notesSpans
        )
    }
}
