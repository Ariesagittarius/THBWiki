package cc.thbwiki.reader.data.parser.templates.infobox

import cc.thbwiki.reader.data.model.InfoboxRow
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Template handler for THBWiki Key-Value Infobox tables (`infobox`, `chara`, `doujininfo`,
 * two-column key-value spec tables, and borderless 2-column book spec tables).
 */
object InfoboxTableHandler : TableTemplateHandler {
    override val id: String = "infobox"
    override val priority: Int = 50

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.isEmpty()) return false
        val cls = table.className().lowercase()
        if (cls.contains("infobox") || cls.contains("chara") || cls.contains("doujininfo")) {
            return true
        }
        // Borderless 2-column key-value spec table inside book pages (e.g. 能力 / 危险度 / 人类友好度)
        if (table.attr("border") == "0" && cls.isBlank() && trs.size >= 2 &&
            trs.all { it.select("> td, > th").size == 2 }
        ) {
            return true
        }
        val firstRowThs = trs.first()!!.select("> th")
        val firstRowTds = trs.first()!!.select("> td")
        val hasBannerTitle = firstRowThs.size == 1 && firstRowTds.isEmpty() &&
            (firstRowThs.first()!!.attr("colspan").toIntOrNull() ?: 1) >= 2
        val bodyRows = if (hasBannerTitle) trs.drop(1) else trs
        return hasBannerTitle && bodyRows.isNotEmpty() && bodyRows.all { tr ->
            val cells = tr.select("> th, > td")
            cells.size == 2 && tr.selectFirst("ul, ol, img") == null
        }
    }

    override fun parse(
        table: Element,
        trs: List<Element>,
        ctx: TemplateParseContext
    ): WikiBlock.Infobox? {
        var title = table.selectFirst("caption")?.text()?.trim().orEmpty()
        var imageUrl: String? = null
        var imageCaption = ""
        val rows = mutableListOf<InfoboxRow>()

        val hasDesktopCover = trs.any { it.selectFirst("td.cover-artwork img") != null }
        for (tr in trs) {
            val ths = tr.select("> th")
            val tds = tr.select("> td")
            // Skip duplicate mobile-only cover artwork row on THBWiki doujin album/book pages
            if (hasDesktopCover && tds.size == 1 && tds.first()!!.hasClass("cover-artwork-mobile")) {
                continue
            }
            if (ths.size == 1 && tds.isEmpty()) {
                val thText = ths.first()!!.text().trim()
                if (title.isBlank() && rows.isEmpty()) {
                    title = thText
                } else if (thText.isNotBlank()) {
                    val thSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(ths.first()!!.childNodes()))
                    rows += InfoboxRow(
                        label = thText,
                        valueSpans = if (thSpans.isNotEmpty()) thSpans else listOf(WikiInlineSpan.Text(thText)),
                        isSectionHeader = true
                    )
                }
                continue
            }
            if (imageUrl == null) {
                val img = tr.selectFirst("img")
                if (img != null && ths.isEmpty() && tds.size == 1) {
                    val src = ctx.extractBestImageUrl(img)
                    if (src != null) {
                        imageUrl = ctx.deriveFullImageUrl(src)
                        imageCaption = tr.text().trim()
                        continue
                    }
                }
            }
            if (ths.isNotEmpty() && tds.isNotEmpty()) {
                val label = ths.first()!!.text().trim()
                if (label.isNotBlank()) {
                    val hasCollapsible = tds.any { it.selectFirst(".mw-collapsible") != null }
                    if (hasCollapsible) {
                        val blocks = tds.flatMap { ctx.parseContainerBlocks(it) }
                        if (blocks.isNotEmpty()) {
                            rows += InfoboxRow(label = label, valueBlocks = blocks)
                            continue
                        }
                    }
                    val combined = mutableListOf<WikiInlineSpan>()
                    for (td in tds) {
                        val cellSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(td.childNodes()))
                        if (cellSpans.isNotEmpty()) {
                            if (combined.isNotEmpty()) combined += WikiInlineSpan.Text("  ·  ")
                            combined += cellSpans
                        }
                    }
                    if (combined.isNotEmpty()) {
                        rows += InfoboxRow(label = label, valueSpans = combined)
                    }
                }
            } else if (tds.size >= 2) {
                val label = tds[0].text().trim()
                if (label.isNotBlank()) {
                    val valueTds = tds.drop(1)
                    val hasCollapsible = valueTds.any { it.selectFirst(".mw-collapsible") != null }
                    if (hasCollapsible) {
                        val blocks = valueTds.flatMap { ctx.parseContainerBlocks(it) }
                        if (blocks.isNotEmpty()) {
                            rows += InfoboxRow(label = label, valueBlocks = blocks)
                            continue
                        }
                    }
                    val combined = mutableListOf<WikiInlineSpan>()
                    for (td in valueTds) {
                        val cellSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(td.childNodes()))
                        if (cellSpans.isNotEmpty()) {
                            if (combined.isNotEmpty()) combined += WikiInlineSpan.Text("  ·  ")
                            combined += cellSpans
                        }
                    }
                    if (combined.isNotEmpty()) {
                        rows += InfoboxRow(label = label, valueSpans = combined)
                    }
                }
            }
        }

        if (rows.isEmpty() && imageUrl == null) return null
        return WikiBlock.Infobox(
            title = title,
            imageUrl = imageUrl,
            imageCaption = imageCaption,
            rows = rows
        )
    }
}
