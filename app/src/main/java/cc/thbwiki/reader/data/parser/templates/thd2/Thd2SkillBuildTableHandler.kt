package cc.thbwiki.reader.data.parser.templates.thd2

import cc.thbwiki.reader.data.model.Thd2SkillBuildRow
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Dedicated decoupled handler for THD2 25-level skill build progression tables (`技能加点`).
 *
 * Matches wide `wikitable` matrices (`>= 12` columns, `3..8` rows) where column 0 holds a
 * skill/attribute icon and all non-empty trailing cells are purely integer hero levels (`1..30`).
 */
object Thd2SkillBuildTableHandler : TableTemplateHandler {
    override val id: String = "thd2_skill_build"
    override val priority: Int = 85

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (!table.hasClass("wikitable") || trs.size !in 3..8) return false
        var totalNumericCells = 0
        for (tr in trs) {
            val cells = tr.select("> td, > th")
            if (cells.size < 12) return false
            if (cells[0].selectFirst("img") == null) return false
            for (i in 1 until cells.size) {
                val txt = cells[i].text().trim()
                if (txt.isNotEmpty()) {
                    val lv = txt.toIntOrNull() ?: return false
                    if (lv !in 1..30) return false
                    totalNumericCells++
                }
            }
        }
        return totalNumericCells >= 4
    }

    override fun parse(
        table: Element,
        trs: List<Element>,
        ctx: TemplateParseContext
    ): WikiBlock.Thd2SkillBuild? {
        val rows = trs.mapIndexedNotNull { idx, tr ->
            val cells = tr.select("> td, > th")
            if (cells.size < 2) return@mapIndexedNotNull null
            val img = cells[0].selectFirst("img") ?: return@mapIndexedNotNull null
            val iconUrl = ctx.extractBestImageUrl(img)?.let { ctx.deriveFullImageUrl(it) }
                ?: return@mapIndexedNotNull null
            val levels = cells.drop(1).mapNotNull { it.text().trim().toIntOrNull() }.sorted()
            val label = buildReadableSkillLabel(img.attr("alt"), idx)
            Thd2SkillBuildRow(
                iconUrl = iconUrl,
                skillLabel = label,
                levels = levels
            )
        }
        if (rows.isEmpty()) return null
        return WikiBlock.Thd2SkillBuild(rows = rows)
    }

    private fun buildReadableSkillLabel(altRaw: String, rowIndex: Int): String {
        val cleaned = altRaw
            .substringBeforeLast('.')
            .trim()
        if (cleaned.contains("黄点") || cleaned.contains("天赋")) {
            return "属性 / 天赋"
        }
        val numMatch = Regex("""(?:^|[_\s-])0?([1-9])$""").find(cleaned)
        if (numMatch != null) {
            val n = numMatch.groupValues[1].toIntOrNull()
            return when (n) {
                1 -> "1 技能"
                2 -> "2 技能"
                3 -> "3 技能"
                4 -> "终极技能"
                else -> "技能 $n"
            }
        }
        return cleaned
            .removePrefix("THD2")
            .trim()
            .ifBlank { "技能 ${rowIndex + 1}" }
    }
}
