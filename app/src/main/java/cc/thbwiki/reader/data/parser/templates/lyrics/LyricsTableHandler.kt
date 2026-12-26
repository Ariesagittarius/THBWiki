package cc.thbwiki.reader.data.parser.templates.lyrics

import cc.thbwiki.reader.data.model.LyricsLine
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled table handler for THBWiki `模板:歌词信息` (`table.tt-type-lyrics`),
 * covering 18,400+ pages in the `歌词:` namespace with synchronized timestamps,
 * Japanese/English original lines, Chinese translations, and stanza separators.
 */
object LyricsTableHandler : TableTemplateHandler {
    override val id: String = "lyrics_table"
    override val priority: Int = 92

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.isEmpty()) return false
        return table.hasClass("tt-type-lyrics") ||
            table.selectFirst("tr.tt-lyrics-header, td.tt-lyrics") != null
    }

    override fun parse(
        table: Element,
        trs: List<Element>,
        ctx: TemplateParseContext
    ): WikiBlock.LyricsSheet? {
        val lines = mutableListOf<LyricsLine>()
        var sheetTitle = table.selectFirst("caption")?.text()?.trim().orEmpty()
        var hasTime = false
        var hasTranslation = false

        for (tr in trs) {
            if (tr.hasClass("tt-lyrics-sep") || tr.selectFirst("> td.tt-sep") != null) {
                val sepTextTd = tr.selectFirst("> td.tt-text")
                val sepSpans = sepTextTd?.let {
                    ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(it.childNodes()))
                }.orEmpty()
                if (sepSpans.isNotEmpty()) {
                    lines += LyricsLine(originalSpans = sepSpans, isSectionHeader = true)
                } else if (lines.isNotEmpty() && !lines.last().isSeparator) {
                    lines += LyricsLine(isSeparator = true)
                }
                continue
            }

            if (tr.hasClass("tt-lyrics-header")) {
                val mainH = tr.selectFirst("> td.tt-mainh")?.text()?.trim().orEmpty()
                val tranH = tr.selectFirst("> td.tt-tranh")?.text()?.trim().orEmpty()
                val combined = listOf(mainH, tranH).filter { it.isNotBlank() }.joinToString(" · ")
                if (combined.isNotBlank() && sheetTitle.isBlank()) {
                    sheetTitle = combined
                }
                continue
            }

            val timeTd = tr.selectFirst("> td.tt-time")
            val timeCode = timeTd?.text()?.trim().orEmpty()
            if (timeCode.isNotBlank()) hasTime = true

            val origTd = tr.selectFirst(
                "> td.tt-ja, > td.tt-en, > td.tt-main, > td.tt-ko, > td.tt-fr, > td.tt-de, > td.tt-la, > td.tt-ru, > td.tt-es, > td.tt-it"
            )
            val tranTd = tr.selectFirst("> td.tt-zh, > td.tt-tran")
            val textTd = tr.selectFirst("> td.tt-text")

            if (origTd == null && tranTd == null && textTd != null) {
                val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(textTd.childNodes()))
                if (spans.isNotEmpty()) {
                    lines += LyricsLine(
                        timeCode = timeCode,
                        originalSpans = spans,
                        isSectionHeader = true
                    )
                }
                continue
            }

            val origSpans = origTd?.let {
                ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(it.childNodes()))
            }.orEmpty()
            val tranSpans = tranTd?.let {
                ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(it.childNodes()))
            }.orEmpty()

            if (tranSpans.isNotEmpty()) hasTranslation = true
            if (origSpans.isNotEmpty() || tranSpans.isNotEmpty()) {
                lines += LyricsLine(
                    timeCode = timeCode,
                    originalSpans = origSpans,
                    translationSpans = tranSpans
                )
            }
        }

        while (lines.isNotEmpty() && lines.last().isSeparator) {
            lines.removeAt(lines.lastIndex)
        }
        if (lines.isEmpty()) return null

        return WikiBlock.LyricsSheet(
            title = sheetTitle,
            lines = lines,
            hasTimeCodes = hasTime,
            hasTranslation = hasTranslation
        )
    }
}
