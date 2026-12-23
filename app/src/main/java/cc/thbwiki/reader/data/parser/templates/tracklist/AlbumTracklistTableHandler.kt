package cc.thbwiki.reader.data.parser.templates.tracklist

import cc.thbwiki.reader.data.model.AlbumTrackField
import cc.thbwiki.reader.data.model.AlbumTrackItem
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node

/**
 * Decoupled dual-channel table handler for THBWiki `table.musicTable` tracklists
 * (`模板:专辑曲目列表` 24,997+ pages, `模板:官方CD曲目列表`, and isomorphic `模板:视频节目列表`):
 * - **Pass 1 (Contract-first)**: `.template-tracklist`, `.template-video-program-list`,
 *   or `[data-thb-block="tracklist"]`.
 * - **Pass 2 (Live DOM)**: `table.musicTable` containing track header rows (`td.title`) and
 *   metadata rows (`td.label` + `td.text` with optional `.ogmusic` / `.source` blocks).
 */
object AlbumTracklistTableHandler : TableTemplateHandler {
    override val id: String = "album_tracklist"
    override val priority: Int = 92

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.isEmpty()) return false
        if (TemplateContract.hasAnyClass(
                table,
                TemplateContract.CLASS_TRACKLIST,
                TemplateContract.CLASS_VIDEO_PROGRAM_LIST
            ) || TemplateContract.blockType(table) == "tracklist"
        ) {
            return true
        }
        return table.hasClass("musicTable") && trs.any { it.selectFirst("> td.title") != null }
    }

    override fun parse(
        table: Element,
        trs: List<Element>,
        ctx: TemplateParseContext
    ): WikiBlock? {
        var title = table.selectFirst("caption")?.text()?.trim().orEmpty()
        val tracks = mutableListOf<AlbumTrackItem>()

        var currentNumber = ""
        var currentKind = ""
        var currentTitleSpans: List<WikiInlineSpan> = emptyList()
        var currentTitlePlain = ""
        var currentDuration = ""
        var currentFields = mutableListOf<AlbumTrackField>()
        var hasCurrent = false

        fun flushCurrent() {
            if (!hasCurrent) return
            if (currentTitlePlain.isNotBlank() || currentTitleSpans.isNotEmpty()) {
                tracks += AlbumTrackItem(
                    trackNumber = currentNumber,
                    trackKind = currentKind,
                    titleSpans = currentTitleSpans,
                    titlePlain = currentTitlePlain,
                    duration = currentDuration,
                    fields = currentFields.toList()
                )
            }
            currentNumber = ""
            currentKind = ""
            currentTitleSpans = emptyList()
            currentTitlePlain = ""
            currentDuration = ""
            currentFields = mutableListOf()
            hasCurrent = false
        }

        for (tr in trs) {
            val titleTd = tr.selectFirst("> td.title")
            if (titleTd != null) {
                flushCurrent()
                val directTds = tr.select("> td, > th")
                val numTd = directTds.firstOrNull { td ->
                    td !== titleTd && (
                        td.classNames().any { it.startsWith("info") } ||
                            td.hasAttr("data-thb-track-no") ||
                            td === directTds.firstOrNull()
                        )
                }
                val timeTd = tr.selectFirst("> td.time")

                currentNumber = tr.attr("data-thb-track-no").trim()
                    .ifBlank { numTd?.attr("data-thb-track-no")?.trim().orEmpty() }
                    .ifBlank { numTd?.text()?.trim().orEmpty() }
                currentKind = classifyTrackKind(numTd)
                currentTitleSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(titleTd.childNodes()))
                currentTitlePlain = titleTd.text().trim()
                val rawDur = timeTd?.text()?.trim().orEmpty()
                currentDuration = if (rawDur == "-" || rawDur == "--:--" || rawDur == "00:00") "" else rawDur
                hasCurrent = true
                continue
            }

            val labelTd = tr.selectFirst("> td.label")
            val textTd = tr.selectFirst("> td.text")
            if (hasCurrent && labelTd != null && textTd != null) {
                val label = labelTd.text().trim()
                if (label.isNotBlank()) {
                    parseTrackField(label, textTd, ctx)?.let { currentFields += it }
                }
                continue
            }

            // Optional disc/section banner header row before tracks (e.g. `<tr><th colspan="4">Disc 1</th></tr>`)
            if (!hasCurrent && title.isBlank()) {
                val ths = tr.select("> th")
                val tds = tr.select("> td")
                if (ths.size == 1 && tds.isEmpty()) {
                    val headerTxt = ths.firstOrNull()?.text()?.trim().orEmpty()
                    if (headerTxt.isNotBlank()) title = headerTxt
                }
            }
        }
        flushCurrent()

        if (tracks.isEmpty()) return null
        return WikiBlock.AlbumTracklist(
            title = title,
            tracks = tracks
        )
    }

    private fun parseTrackField(
        label: String,
        textTd: Element,
        ctx: TemplateParseContext
    ): AlbumTrackField? {
        val ogEls = textTd.select(".ogmusic")
        val srcEls = textTd.select(".source")

        if (ogEls.isEmpty() && srcEls.isEmpty()) {
            val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(textTd.childNodes()))
            if (spans.isEmpty()) return null
            return AlbumTrackField(label = label, spans = spans)
        }

        val ogTracks = ogEls.mapNotNull { el ->
            val s = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(el.childNodes()))
            s.takeIf { it.isNotEmpty() }
        }
        val sources = srcEls.mapNotNull { el ->
            val s = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(el.childNodes()))
            s.takeIf { it.isNotEmpty() }
        }

        // Preserve any non-`.ogmusic`/`.source` nodes (e.g. `span.thcsearchlinks` or primary track link)
        val remainingNodes = mutableListOf<Node>()
        for (node in textTd.childNodes()) {
            if (node is Element && (node.hasClass("ogmusic") || node.hasClass("source"))) continue
            remainingNodes += node
        }
        val remainingSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(remainingNodes))

        if (remainingSpans.isEmpty() && ogTracks.isEmpty() && sources.isEmpty()) return null
        return AlbumTrackField(
            label = label,
            spans = remainingSpans,
            ogTracks = ogTracks,
            sources = sources
        )
    }

    private fun classifyTrackKind(numTd: Element?): String {
        if (numTd == null) return ""
        return when {
            numTd.hasClass("infoRD") -> "vocal"
            numTd.hasClass("infoYD") -> "arrange"
            numTd.hasClass("infoRL") -> "original_vocal"
            numTd.hasClass("infoYL") -> "original_arrange"
            numTd.hasClass("infoO") -> "rearrange"
            numTd.hasClass("infoP") -> "cover"
            numTd.hasClass("infoG") -> "voice"
            else -> ""
        }
    }
}
