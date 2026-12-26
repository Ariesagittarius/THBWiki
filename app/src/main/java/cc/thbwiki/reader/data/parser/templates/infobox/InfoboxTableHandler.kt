package cc.thbwiki.reader.data.parser.templates.infobox

import cc.thbwiki.reader.data.model.InfoboxRow
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import cc.thbwiki.reader.data.settings.ContentRatingLevel
import cc.thbwiki.reader.data.settings.ThbContentRatingHtmlPreprocessor
import org.jsoup.nodes.Element

/**
 * Dual-channel template handler for THBWiki Key-Value Infobox tables:
 * - **Pass 1 (Contract-first)**: `.template-infobox` / `.template-book-infobox` / `[data-thb-block="infobox"]`
 *   (covers all 21 official & doujin entity infoboxes once rolled out).
 * - **Pass 2 (Legacy heuristic)**: `.infobox`, `.chara`, `.doujininfo`, borderless 2-column book spec tables,
 *   and banner-header 2-column key-value tables.
 */
object InfoboxTableHandler : TableTemplateHandler {
    override val id: String = "infobox"
    override val priority: Int = 50

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.isEmpty()) return false
        // Explicitly reject non-infobox contract tables (layout split, manual specs, book TOC, appearance/bonus tables)
        if (TemplateContract.isLayoutUnwrap(table) ||
            TemplateContract.hasAnyClass(
                table,
                TemplateContract.CLASS_MANUAL_SPEC,
                TemplateContract.CLASS_BOOK_TOC,
                TemplateContract.CLASS_CHARACTER_APPEARANCES,
                TemplateContract.CLASS_STORE_BONUS
            )
        ) {
            return false
        }
        // Pass 1: Explicit semantic contract
        if (TemplateContract.hasAnyClass(table, TemplateContract.CLASS_INFOBOX, TemplateContract.CLASS_BOOK_INFOBOX) ||
            TemplateContract.blockType(table) == "infobox"
        ) {
            return true
        }
        // Pass 2: Legacy heuristics (use exact/prefix CSS tokens so `character-appearances` never matches `chara`)
        val classTokens = table.classNames().map { it.lowercase() }
        if (classTokens.any {
                it == "infobox" ||
                    it.startsWith("infobox-") ||
                    it == "chara" ||
                    (it.startsWith("chara-") && it != "chara-list") ||
                    it == "doujininfo" ||
                    it.startsWith("doujininfo-")
            }
        ) {
            return true
        }
        val cls = table.className().lowercase()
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
        var imageContentRating = ContentRatingLevel.NONE
        val rows = mutableListOf<InfoboxRow>()

        val hasDesktopCover = trs.any { it.selectFirst("td.cover-artwork img, td.bonus-image img") != null }
        for (tr in trs) {
            if (TemplateContract.isMobileDuplicate(tr)) continue
            val ths = tr.select("> th")
            val tds = tr.select("> td")
            // Skip duplicate mobile-only artwork rows on THBWiki doujin album/book/bonus pages
            if (tds.size == 1 && TemplateContract.isMobileDuplicate(tds.first()!!) &&
                (hasDesktopCover || tds.first()!!.hasClass(TemplateContract.CLASS_MOBILE_DUPLICATE))
            ) {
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
            val artworkCells = tds.filter { td ->
                td.hasClass("cover-artwork") || td.hasClass("bonus-image")
            }
            val contentTds = if (artworkCells.isNotEmpty()) {
                tds.filterNot { it in artworkCells }
            } else {
                tds
            }
            if (imageUrl == null && artworkCells.isNotEmpty()) {
                for (artTd in artworkCells) {
                    val img = artTd.selectFirst("img") ?: continue
                    val src = ctx.extractBestImageUrl(img) ?: continue
                    imageUrl = ctx.deriveFullImageUrl(src)
                    imageCaption = artTd.text().trim()
                    imageContentRating = ThbContentRatingHtmlPreprocessor.extractContentRating(img)
                    break
                }
            }
            if (imageUrl == null) {
                val img = tr.selectFirst("img")
                if (img != null && ths.isEmpty() && contentTds.size == 1) {
                    val src = ctx.extractBestImageUrl(img)
                    if (src != null) {
                        imageUrl = ctx.deriveFullImageUrl(src)
                        imageCaption = contentTds.first().text().trim()
                        imageContentRating = ThbContentRatingHtmlPreprocessor.extractContentRating(img)
                        continue
                    }
                }
            }
            if (ths.isNotEmpty() && contentTds.isNotEmpty()) {
                val label = ths.first()!!.text().trim()
                if (label.isNotBlank()) {
                    buildValueRow(label = label, valueTds = contentTds, ctx = ctx)?.let { rows += it }
                }
            } else if (contentTds.size >= 2) {
                val label = contentTds[0].text().trim()
                if (label.isNotBlank()) {
                    buildValueRow(label = label, valueTds = contentTds.drop(1), ctx = ctx)?.let { rows += it }
                }
            }
        }

        if (rows.isEmpty() && imageUrl == null) return null
        return WikiBlock.Infobox(
            title = title,
            imageUrl = imageUrl,
            imageCaption = imageCaption,
            rows = rows,
            imageContentRating = imageContentRating
        )
    }

    private fun buildValueRow(
        label: String,
        valueTds: List<Element>,
        ctx: TemplateParseContext
    ): InfoboxRow? {
        val hasCollapsible = valueTds.any { it.selectFirst(".mw-collapsible") != null }
        if (hasCollapsible) {
            val blocks = valueTds.flatMap { ctx.parseContainerBlocks(it) }
            if (blocks.isNotEmpty()) {
                return InfoboxRow(label = label, valueBlocks = blocks)
            }
        }

        if (valueTds.size == 1) {
            val parsed = InfoboxCellStructureParser.parseCell(valueTds.first(), ctx)
            val hasStructuredContent = when (val c = parsed.content) {
                is cc.thbwiki.reader.data.model.InfoboxCellContent.Rich -> c.spans.isNotEmpty()
                is cc.thbwiki.reader.data.model.InfoboxCellContent.GroupedSections -> c.groups.isNotEmpty()
                is cc.thbwiki.reader.data.model.InfoboxCellContent.EndpointChips -> c.endpoints.isNotEmpty()
                is cc.thbwiki.reader.data.model.InfoboxCellContent.NestedKeyValues -> c.entries.isNotEmpty()
            }
            if (hasStructuredContent || parsed.fallbackSpans.isNotEmpty()) {
                return InfoboxRow(
                    label = label,
                    valueSpans = parsed.fallbackSpans,
                    content = parsed.content
                )
            }
            return null
        }

        val combined = mutableListOf<WikiInlineSpan>()
        for (td in valueTds) {
            val cellSpans = InfoboxCellStructureParser.parseBlockAwareInlineSpans(td, ctx)
            if (cellSpans.isNotEmpty()) {
                if (combined.isNotEmpty()) combined += WikiInlineSpan.Text("  ·  ")
                combined += cellSpans
            }
        }
        return if (combined.isNotEmpty()) {
            InfoboxRow(label = label, valueSpans = combined)
        } else {
            null
        }
    }
}
