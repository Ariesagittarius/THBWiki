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
        var currentTitleSearchActions: List<WikiInlineSpan.SearchAction> = emptyList()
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
                    fields = currentFields.toList(),
                    searchActions = currentTitleSearchActions
                )
            }
            currentNumber = ""
            currentKind = ""
            currentTitleSpans = emptyList()
            currentTitlePlain = ""
            currentDuration = ""
            currentTitleSearchActions = emptyList()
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
                val rawTitleSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(titleTd.childNodes()))
                val (cleanTitleSpans, extractedTitleActions) = extractSearchActions(rawTitleSpans, ctx)
                currentTitleSpans = cleanTitleSpans
                currentTitleSearchActions = extractedTitleActions.map { it.copy(isSimilarTrack = true) }
                val titleClone = titleTd.clone()
                titleClone.select(".thcsearchlinks, .${TemplateContract.CLASS_SEARCH_LINK}").remove()
                currentTitlePlain = titleClone.text().trim()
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
            val rawSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(textTd.childNodes()))
            val (cleanSpans, actions) = extractSearchActions(rawSpans, ctx)
            if (cleanSpans.isEmpty() && actions.isEmpty()) return null
            return AlbumTrackField(
                label = label,
                spans = cleanSpans,
                searchActions = actions
            )
        }

        val collectedActions = mutableListOf<WikiInlineSpan.SearchAction>()
        val ogTracks = ogEls.mapNotNull { el ->
            val raw = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(el.childNodes()))
            val (clean, actions) = extractSearchActions(raw, ctx)
            collectedActions += actions
            clean.takeIf { it.isNotEmpty() }
        }
        val sources = srcEls.mapNotNull { el ->
            val raw = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(el.childNodes()))
            val (clean, actions) = extractSearchActions(raw, ctx)
            collectedActions += actions
            clean.takeIf { it.isNotEmpty() }
        }

        // Preserve any non-`.ogmusic`/`.source` nodes and lift `SearchAction` icons to field tail
        val remainingNodes = mutableListOf<Node>()
        for (node in textTd.childNodes()) {
            if (node is Element && (node.hasClass("ogmusic") || node.hasClass("source"))) continue
            remainingNodes += node
        }
        val rawRemaining = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(remainingNodes))
        val (remainingSpans, remainingActions) = extractSearchActions(rawRemaining, ctx)
        val allActions = (remainingActions + collectedActions).distinctBy { it.url }

        if (remainingSpans.isEmpty() && ogTracks.isEmpty() && sources.isEmpty() && allActions.isEmpty()) return null
        return AlbumTrackField(
            label = label,
            spans = remainingSpans,
            ogTracks = ogTracks,
            sources = sources,
            searchActions = allActions
        )
    }

    private fun extractSearchActions(
        spans: List<WikiInlineSpan>,
        ctx: TemplateParseContext
    ): Pair<List<WikiInlineSpan>, List<WikiInlineSpan.SearchAction>> {
        if (spans.none { it is WikiInlineSpan.SearchAction }) {
            return spans to emptyList()
        }
        val clean = mutableListOf<WikiInlineSpan>()
        val actions = mutableListOf<WikiInlineSpan.SearchAction>()
        for (span in spans) {
            if (span is WikiInlineSpan.SearchAction) {
                actions += span
            } else {
                clean += span
            }
        }
        val trimmed = ctx.trimLeadingTrailingBlankLines(clean).toMutableList()
        // Trim trailing whitespace on the last text span left behind after lifting SearchAction
        if (trimmed.isNotEmpty()) {
            val last = trimmed.last()
            if (last is WikiInlineSpan.Text) {
                val stripped = last.text.trimEnd()
                if (stripped.isEmpty()) {
                    trimmed.removeAt(trimmed.lastIndex)
                } else if (stripped != last.text) {
                    trimmed[trimmed.lastIndex] = last.copy(text = stripped)
                }
            }
        }
        return trimmed to actions.distinctBy { it.url }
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
