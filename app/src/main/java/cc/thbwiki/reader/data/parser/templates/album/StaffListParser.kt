package cc.thbwiki.reader.data.parser.templates.album

import cc.thbwiki.reader.data.model.StaffCreditEntry
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled parser for THBWiki doujin album staff rosters (`<div class="stafflist-wrapper">`
 * / `<table class="stafflist">`), eliminating sparse 3-column filler cells and rendering clean
 * artist + track-range credit pills.
 */
object StaffListParser {

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock.StaffList? {
        val table = if (el.tagName().equals("table", true)) el else el.selectFirst("table.stafflist") ?: return null
        val trs = table.select("> tbody > tr, > tr")
        val entries = mutableListOf<StaffCreditEntry>()
        for (tr in trs) {
            val cells = tr.select("> td, > th")
            if (cells.isEmpty()) continue
            val nameSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cells[0].childNodes()))
            val roleText = cells.drop(1)
                .map { it.text().trim() }
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            if (nameSpans.isNotEmpty()) {
                entries += StaffCreditEntry(
                    nameSpans = nameSpans,
                    roleOrTracks = roleText
                )
            }
        }
        return if (entries.isNotEmpty()) WikiBlock.StaffList(entries) else null
    }
}
