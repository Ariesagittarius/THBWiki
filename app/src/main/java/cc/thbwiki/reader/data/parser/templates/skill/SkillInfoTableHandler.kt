package cc.thbwiki.reader.data.parser.templates.skill

import cc.thbwiki.reader.data.model.InfoboxRow
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled dual-channel table handler for fighting-game skill cards (`模板:技能信息框架` /
 * `模块:技能信息` -> `<table class="wikitable skillinfo">`, Pass 1 `.template-skill-info`).
 *
 * - Single-skill key-value + preview-image cards convert cleanly into the vertical mobile-friendly
 *   [WikiBlock.Infobox] primitive (avoiding horizontal scrolling on compact screens).
 * - Wide multi-column comparison matrices (`>= 3` header `<th>` cells in row 0) return `null`
 *   so they fall through cleanly to [cc.thbwiki.reader.data.parser.templates.datatable.DataTableParser].
 */
object SkillInfoTableHandler : TableTemplateHandler {
    override val id: String = "skill_info"
    override val priority: Int = 82

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.size < 2) return false
        val isSkillTable = table.hasClass(TemplateContract.CLASS_SKILL_INFO) ||
            TemplateContract.blockType(table) == "skill-info" ||
            table.hasClass("skillinfo")
        if (!isSkillTable) return false

        // Multi-skill 3-column summary tables (e.g. `八云紫` -> `东方凭依华` `table.skillinfo`
        // with `必杀技`/`符卡`/`怪LastWord` colspan=3 banners and rowspan icons) MUST stay in
        // DataTableParser where 2D rowspan/colspan expansion preserves exact grid alignment.
        val firstRow = trs.first()
        val firstRowThs = firstRow.select("> th")
        val firstRowTds = firstRow.select("> td")
        if (firstRowThs.size != 1 || firstRowTds.isNotEmpty()) return false
        if (trs.any { tr ->
                val cells = tr.select("> th, > td")
                val totalCols = cells.sumOf { it.attr("colspan").trim().toIntOrNull()?.coerceAtLeast(1) ?: 1 }
                totalCols >= 3
            }
        ) {
            return false
        }
        return true
    }

    override fun parse(table: Element, trs: List<Element>, ctx: TemplateParseContext): WikiBlock? {
        var title = table.selectFirst("caption")?.text()?.trim().orEmpty()
        var previewImageUrl: String? = null
        var previewCaption = ""
        val rows = mutableListOf<InfoboxRow>()

        for (tr in trs) {
            if (TemplateContract.isMobileDuplicate(tr)) continue
            val ths = tr.select("> th")
            val tds = tr.select("> td")

            // Full-width title or sub-section banner row
            val singleTh = ths.firstOrNull()
            if (ths.size == 1 && tds.isEmpty() && singleTh != null) {
                val text = singleTh.text().trim()
                if (title.isBlank() && rows.isEmpty()) {
                    title = text
                } else if (text.isNotBlank()) {
                    val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(singleTh.childNodes()))
                    rows += InfoboxRow(
                        label = text,
                        valueSpans = spans.ifEmpty { listOf(WikiInlineSpan.Text(text)) },
                        isSectionHeader = true
                    )
                }
                continue
            }

            // Extract leading/rowspan skill preview screenshot if present
            val nonImageTds = mutableListOf<Element>()
            for (td in tds) {
                val img = td.selectFirst("img")
                val hasSubstantialText = td.text().trim().length > 16
                val isPreviewCell = img != null &&
                    !hasSubstantialText &&
                    previewImageUrl == null &&
                    !isTinyIcon(img)
                if (isPreviewCell) {
                    val src = ctx.extractBestImageUrl(img)
                    if (src != null) {
                        previewImageUrl = ctx.deriveFullImageUrl(src)
                        previewCaption = td.text().trim().ifBlank { img.attr("alt").trim() }
                        continue
                    }
                }
                nonImageTds += td
            }

            val firstTh = ths.firstOrNull()
            if (firstTh != null && nonImageTds.isNotEmpty()) {
                val label = firstTh.text().trim()
                val combined = mutableListOf<WikiInlineSpan>()
                for (td in nonImageTds) {
                    val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(td.childNodes()))
                    if (spans.isNotEmpty()) {
                        if (combined.isNotEmpty()) combined += WikiInlineSpan.Text("  ·  ")
                        combined += spans
                    }
                }
                if (label.isNotBlank() && combined.isNotEmpty()) {
                    rows += InfoboxRow(label = label, valueSpans = combined)
                }
            } else if (ths.isEmpty() && nonImageTds.size == 1) {
                val td = nonImageTds.first()
                val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(td.childNodes()))
                if (spans.isNotEmpty()) {
                    rows += InfoboxRow(label = "说明", valueSpans = spans)
                }
            } else if (ths.isEmpty() && nonImageTds.size >= 2) {
                val label = nonImageTds.first().text().trim()
                val combined = mutableListOf<WikiInlineSpan>()
                for (td in nonImageTds.drop(1)) {
                    val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(td.childNodes()))
                    if (spans.isNotEmpty()) {
                        if (combined.isNotEmpty()) combined += WikiInlineSpan.Text("  ·  ")
                        combined += spans
                    }
                }
                if (label.isNotBlank() && combined.isNotEmpty()) {
                    rows += InfoboxRow(label = label, valueSpans = combined)
                }
            }
        }

        if (rows.isEmpty() && previewImageUrl == null) return null
        return WikiBlock.Infobox(
            title = title.ifBlank { "技能信息" },
            imageUrl = previewImageUrl,
            imageCaption = previewCaption,
            rows = rows
        )
    }

    private fun isTinyIcon(img: Element): Boolean {
        val w = img.attr("width").toIntOrNull()
        val h = img.attr("height").toIntOrNull()
        return (w != null && w <= 36) && (h != null && h <= 36)
    }
}
