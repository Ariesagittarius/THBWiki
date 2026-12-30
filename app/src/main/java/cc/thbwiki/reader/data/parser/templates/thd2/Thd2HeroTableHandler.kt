package cc.thbwiki.reader.data.parser.templates.thd2

import cc.thbwiki.reader.data.model.Thd2HeroAttribute
import cc.thbwiki.reader.data.model.Thd2HeroBaseStat
import cc.thbwiki.reader.data.model.Thd2HeroScalingRow
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Dedicated decoupled handler for `模板:THD2英雄` (东方DOTS / THD2 / 桃花岛 hero infobox).
 *
 * Matches `<table class="infobox ...">` structurally by its nested 3-attribute strip and/or
 * level-scaling stat table (`等级` / `生命值` / `魔法值` / `攻击力`), without page-title hardcoding.
 */
object Thd2HeroTableHandler : TableTemplateHandler {
    override val id: String = "thd2_hero"
    override val priority: Int = 88

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.size < 3 || !table.hasClass("infobox")) return false
        val nestedTables = table.select("> tbody > tr > td > table, > tr > td > table")
        if (nestedTables.isEmpty()) return false
        val hasScalingTable = nestedTables.any { isScalingTable(it) }
        val hasAttributeTable = nestedTables.any { isAttributeTable(it) }
        return hasScalingTable || hasAttributeTable
    }

    override fun parse(
        table: Element,
        trs: List<Element>,
        ctx: TemplateParseContext
    ): WikiBlock.Thd2HeroCard? {
        var heroName = ""
        var portraitUrl: String? = null
        var portraitW: Int? = null
        var portraitH: Int? = null
        val attributes = mutableListOf<Thd2HeroAttribute>()
        var scalingHeaders: List<String> = emptyList()
        val scalingRows = mutableListOf<Thd2HeroScalingRow>()
        val baseStats = mutableListOf<Thd2HeroBaseStat>()

        for (tr in trs) {
            val directTds = tr.select("> td, > th")
            if (directTds.isEmpty()) continue

            val nestedTable = directTds.firstOrNull()?.selectFirst("> table")
            if (nestedTable != null) {
                when {
                    isAttributeTable(nestedTable) && attributes.isEmpty() -> {
                        attributes += parseAttributes(nestedTable, ctx)
                    }
                    isScalingTable(nestedTable) && scalingRows.isEmpty() -> {
                        val (headers, rows) = parseScalingTable(nestedTable)
                        scalingHeaders = headers
                        scalingRows += rows
                    }
                    else -> {
                        baseStats += parseBaseStats(nestedTable)
                    }
                }
                continue
            }

            if (directTds.size == 1) {
                val cell = directTds[0]
                val img = cell.selectFirst("img")
                if (img != null && portraitUrl == null) {
                    val src = ctx.extractBestImageUrl(img)
                    if (src != null) {
                        portraitUrl = ctx.deriveFullImageUrl(src)
                        portraitW = img.attr("data-file-width").toIntOrNull()
                            ?: img.attr("width").toIntOrNull()
                        portraitH = img.attr("data-file-height").toIntOrNull()
                            ?: img.attr("height").toIntOrNull()
                    }
                    continue
                }
                val text = cell.text().trim()
                if (heroName.isBlank() && text.isNotBlank()) {
                    heroName = text
                }
            }
        }

        if (heroName.isBlank() && portraitUrl == null && attributes.isEmpty() && scalingRows.isEmpty()) {
            return null
        }

        return WikiBlock.Thd2HeroCard(
            name = heroName.ifBlank { "英雄属性" },
            portraitUrl = portraitUrl,
            portraitWidthPx = portraitW,
            portraitHeightPx = portraitH,
            attributes = attributes,
            scalingHeaders = scalingHeaders,
            scalingRows = scalingRows,
            baseStats = baseStats
        )
    }

    private fun isAttributeTable(nested: Element): Boolean {
        val rows = nested.select("> tbody > tr, > tr")
        if (rows.size < 2) return false
        val iconCells = rows[0].select("> td, > th")
        val valueCells = rows[1].select("> td, > th")
        if (iconCells.size != 3 || valueCells.size != 3) return false
        val hasAttrKeywords = iconCells.any { cell ->
            val alt = cell.selectFirst("img")?.attr("alt").orEmpty()
            alt.contains("力量") || alt.contains("敏捷") || alt.contains("智力")
        }
        val hasPlusValues = valueCells.count { it.text().contains('+') } >= 2
        return hasAttrKeywords || hasPlusValues
    }

    private fun isScalingTable(nested: Element): Boolean {
        val text = nested.text()
        return text.contains("生命值") && text.contains("魔法值") && text.contains("攻击力")
    }

    private fun parseAttributes(nested: Element, ctx: TemplateParseContext): List<Thd2HeroAttribute> {
        val rows = nested.select("> tbody > tr, > tr")
        if (rows.size < 2) return emptyList()
        val iconCells = rows[0].select("> td, > th")
        val valueCells = rows[1].select("> td, > th")
        val fallbackLabels = listOf("力量", "敏捷", "智力")

        return (0 until minOf(iconCells.size, valueCells.size)).map { idx ->
            val img = iconCells[idx].selectFirst("img")
            val alt = img?.attr("alt").orEmpty()
            val rawSrc = img?.let { ctx.extractBestImageUrl(it) }
            val label = when {
                alt.contains("力量") -> "力量"
                alt.contains("敏捷") -> "敏捷"
                alt.contains("智力") -> "智力"
                else -> fallbackLabels.getOrElse(idx) { "属性${idx + 1}" }
            }
            val isPrimary = alt.contains("主属性") ||
                rawSrc.orEmpty().contains("主属性") ||
                rawSrc.orEmpty().contains("%E4%B8%BB%E5%B1%9E%E6%80%A7", ignoreCase = true)

            val rawVal = valueCells[idx].text().trim().replace(" ", "")
            val plusIdx = rawVal.indexOf('+')
            val baseVal = if (plusIdx >= 0) rawVal.substring(0, plusIdx) else rawVal
            val growthVal = if (plusIdx >= 0) rawVal.substring(plusIdx) else ""

            Thd2HeroAttribute(
                label = label,
                iconUrl = rawSrc,
                baseValue = baseVal,
                growthValue = growthVal,
                isPrimary = isPrimary
            )
        }
    }

    private fun parseScalingTable(nested: Element): Pair<List<String>, List<Thd2HeroScalingRow>> {
        val rows = nested.select("> tbody > tr, > tr")
        if (rows.isEmpty()) return emptyList<String>() to emptyList()
        val headers = rows[0].select("> td, > th").map { it.text().trim() }
        val dataRows = rows.drop(1).mapNotNull { tr ->
            val cells = tr.select("> td, > th").map { it.text().trim() }
            if (cells.size < 2 || cells.first().isBlank()) null
            else Thd2HeroScalingRow(
                label = cells.first(),
                values = cells.drop(1)
            )
        }
        return headers to dataRows
    }

    private fun parseBaseStats(nested: Element): List<Thd2HeroBaseStat> {
        val rows = nested.select("> tbody > tr, > tr")
        return rows.mapNotNull { tr ->
            val cells = tr.select("> td, > th").map { it.text().trim() }
            if (cells.size < 2) return@mapNotNull null
            val label = cells[0]
            val value = cells.drop(1).filter { it.isNotBlank() }.joinToString(" · ")
            if (label.isBlank() || value.isBlank()) null
            else Thd2HeroBaseStat(label = label, value = value)
        }
    }
}
