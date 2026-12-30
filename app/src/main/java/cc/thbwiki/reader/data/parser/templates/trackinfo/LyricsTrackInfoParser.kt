package cc.thbwiki.reader.data.parser.templates.trackinfo

import cc.thbwiki.reader.data.model.LyricsTrackEntry
import cc.thbwiki.reader.data.model.LyricsTrackField
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Decoupled parser for THBWiki `歌词:` namespace `曲目信息` tables
 * (`<table class="wikitable mw-collapsible"><tr><th colspan="2">曲目信息</th></tr>...`).
 *
 * Extracts primary track metadata (cover art, clickable title, duration `[mm:ss]`, album link,
 * release date, and structured `社团`/`编曲`/`演唱`/`作词`/`原曲` credit rows) alongside optional
 * `mw-customtoggle-othervers-*` collapsible alternate versions into a structured
 * [WikiBlock.LyricsTrackInfo] AST node.
 */
object LyricsTrackInfoTableHandler : TableTemplateHandler {
    override val id: String = "lyrics_track_info"
    override val priority: Int = 112

    private val HEADER_TITLES = setOf("曲目信息", "曲目情报", "収録曲情報", "收录曲信息")
    private val DURATION_REGEX = Regex("""\[(\d{1,2}:\d{2}(?::\d{2})?)]""")
    private val TRAILING_DATE_REGEX = Regex("""[（(]\s*(\d{4}(?:-\d{1,2}(?:-\d{1,2})?)?[^）)]{0,24}?)\s*[）)]\s*$""")
    private val FIELD_PREFIX_REGEX = Regex("""^([\u4e00-\u9fa5A-Za-z0-9/·\s]{1,10}?)[：:]\s*(.*)$""")
    private val TOGGLE_HINT_SUFFIX_REGEX = Regex("""[（(]\s*点击展开/隐藏\s*[）)]\s*$""")

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.size < 2) return false
        if (table.hasClass("musicTable") || table.hasClass("infobox")) return false

        val firstCells = trs.first().select("> th, > td")
        if (firstCells.size != 1) return false
        val headerCell = firstCells[0]
        if (!headerCell.tagName().equals("th", ignoreCase = true)) {
            return false
        }
        val title = headerCell.text().trim()
        if (title !in HEADER_TITLES) return false

        // Must contain at least one canonical <dl><dd> track metadata cell
        return trs.drop(1).any { tr ->
            tr.selectFirst("> td dl > dd") != null
        }
    }

    override fun parse(
        table: Element,
        trs: List<Element>,
        ctx: TemplateParseContext
    ): WikiBlock.LyricsTrackInfo? {
        if (!matches(table, trs)) return null

        val headerTitle = trs.first().selectFirst("> th")?.text()?.trim().orEmpty().ifBlank { "曲目信息" }
        val initiallyCollapsed = table.hasClass("mw-collapsed")

        val primaryTracks = mutableListOf<LyricsTrackEntry>()
        val otherVersions = mutableListOf<LyricsTrackEntry>()
        var otherVersionsLabel = "其他版本"
        var inOtherVersions = false

        for (tr in trs.drop(1)) {
            val cells = tr.select("> th, > td")
            if (cells.isEmpty()) continue

            val firstCell = cells[0]
            val isToggleHeader = firstCell.tagName().equals("th", ignoreCase = true) && (
                tr.className().contains("mw-customtoggle-") ||
                    firstCell.className().contains("mw-customtoggle-") ||
                    firstCell.text().trim().startsWith("其他版本")
                )
            if (isToggleHeader) {
                inOtherVersions = true
                val cleaned = firstCell.text().trim()
                    .replace(TOGGLE_HINT_SUFFIX_REGEX, "")
                    .trim()
                if (cleaned.isNotBlank()) {
                    otherVersionsLabel = cleaned
                }
                continue
            }

            val isCollapsedVariantRow = tr.id().startsWith("mw-customcollapsible-") ||
                tr.hasClass("mw-collapsed")
            val entry = parseTrackRow(cells, ctx) ?: continue
            if (inOtherVersions || isCollapsedVariantRow) {
                otherVersions += entry
            } else {
                primaryTracks += entry
            }
        }

        if (primaryTracks.isEmpty() && otherVersions.isEmpty()) return null

        return WikiBlock.LyricsTrackInfo(
            headerTitle = headerTitle,
            initiallyCollapsed = initiallyCollapsed,
            primaryTracks = primaryTracks.ifEmpty { listOf(otherVersions.first()) },
            otherVersionsLabel = otherVersionsLabel,
            otherVersions = if (primaryTracks.isEmpty()) otherVersions.drop(1) else otherVersions
        )
    }

    private fun parseTrackRow(
        cells: List<Element>,
        ctx: TemplateParseContext
    ): LyricsTrackEntry? {
        var coverImg: Element? = null
        val contentTd: Element? = when {
            cells.size >= 2 -> {
                coverImg = cells[0].selectFirst("img")
                cells[1]
            }
            else -> {
                val td = cells[0]
                coverImg = td.selectFirst("div.floatright img, div.floatleft img, div.floatnone img")
                    ?: td.selectFirst("> a.image img, > span img")
                td
            }
        }
        if (contentTd == null) return null

        val coverUrl = coverImg?.let { ctx.extractBestImageUrl(it) }
        val coverFullUrl = coverUrl?.let { ctx.deriveFullImageUrl(it) }
        val coverTitle = coverImg?.attr("alt")?.trim()
            ?.ifBlank { coverImg.parent()?.attr("title")?.trim().orEmpty() }
            .orEmpty()

        // Separate header nodes (before <dl> and excluding floated cover div) from <dl><dd> body
        val dlEl = contentTd.selectFirst("> dl")
        val headerNodes = mutableListOf<Node>()
        for (node in contentTd.childNodes()) {
            if (node === dlEl) break
            if (node is Element && isCoverContainer(node, coverImg)) continue
            headerNodes += node
        }

        // Extract bold track title & link target + duration [mm:ss]
        val titleBoldEl = headerNodes.filterIsInstance<Element>()
            .firstOrNull { it.tagName().equals("b", ignoreCase = true) || it.tagName().equals("strong", ignoreCase = true) }
        val titleAnchor = titleBoldEl?.selectFirst("a")
            ?: headerNodes.filterIsInstance<Element>().firstOrNull { it.tagName().equals("a", ignoreCase = true) }

        val rawTitleSpans = when {
            titleBoldEl != null -> ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(titleBoldEl.childNodes()))
            else -> ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(headerNodes))
        }
        val titleTarget = titleAnchor?.let { ctx.extractWikiTarget(it) }
        val titleIsRedLink = titleAnchor?.hasClass("new") == true

        val headerRawText = buildString {
            headerNodes.forEach { n ->
                when (n) {
                    is TextNode -> append(n.text())
                    is Element -> if (n !== titleBoldEl) append(n.text())
                }
            }
        }
        val duration = DURATION_REGEX.find(headerRawText)?.groupValues?.getOrNull(1).orEmpty()

        val titlePlain = buildString {
            rawTitleSpans.forEach { span ->
                when (span) {
                    is WikiInlineSpan.Text -> append(span.text)
                    is WikiInlineSpan.Link -> append(span.text)
                    is WikiInlineSpan.Heimu -> append(span.text)
                    is WikiInlineSpan.Ruby -> append(span.base)
                    else -> Unit
                }
            }
        }.replace(DURATION_REGEX, "").replace(Regex("\\s+"), " ").trim()

        // Parse <dl><dd> lines split on <br>
        var albumSpans: List<WikiInlineSpan> = emptyList()
        var releaseDate = ""
        val fields = mutableListOf<LyricsTrackField>()
        val extraLines = mutableListOf<List<WikiInlineSpan>>()

        val ddElements = dlEl?.select("> dd").orEmpty()
        var firstDdLineProcessed = false
        for (dd in ddElements) {
            val lineGroups = splitNodesByBr(dd.childNodes())
            for (lineNodes in lineGroups) {
                val plainLine = extractPlainText(lineNodes).trim()
                if (plainLine.isBlank()) continue

                val fieldMatch = FIELD_PREFIX_REGEX.matchEntire(plainLine)
                val candidateLabel = fieldMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
                val looksLikeField = fieldMatch != null &&
                    candidateLabel.isNotBlank() &&
                    !candidateLabel.contains("http", ignoreCase = true) &&
                    !plainLine.startsWith("http", ignoreCase = true)

                if (!firstDdLineProcessed && !looksLikeField) {
                    firstDdLineProcessed = true
                    val dateMatch = TRAILING_DATE_REGEX.find(plainLine)
                    if (dateMatch != null) {
                        releaseDate = dateMatch.groupValues[1].trim()
                    }
                    val cleanedNodes = if (dateMatch != null) {
                        stripTrailingDateFromNodes(lineNodes)
                    } else {
                        lineNodes
                    }
                    albumSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cleanedNodes))
                } else if (looksLikeField) {
                    firstDdLineProcessed = true
                    val valueNodes = stripLeadingFieldLabel(lineNodes)
                    val valueSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(valueNodes))
                    if (valueSpans.isNotEmpty()) {
                        fields += LyricsTrackField(label = candidateLabel, spans = valueSpans)
                    }
                } else {
                    val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(lineNodes))
                    if (spans.isNotEmpty()) {
                        extraLines += spans
                    }
                }
            }
        }

        if (titlePlain.isBlank() && albumSpans.isEmpty() && fields.isEmpty()) return null

        return LyricsTrackEntry(
            titlePlain = titlePlain,
            titleSpans = rawTitleSpans,
            titleTarget = titleTarget,
            titleIsRedLink = titleIsRedLink,
            duration = duration,
            coverUrl = coverUrl,
            coverFullUrl = coverFullUrl,
            coverTitle = coverTitle,
            albumSpans = albumSpans,
            releaseDate = releaseDate,
            fields = fields,
            extraLines = extraLines
        )
    }

    private fun isCoverContainer(el: Element, coverImg: Element?): Boolean {
        if (el.hasClass("floatright") || el.hasClass("floatleft") || el.hasClass("floatnone")) return true
        if (coverImg != null && (el === coverImg || el.select("img").any { it === coverImg })) {
            if (el.text().isBlank()) return true
        }
        return false
    }

    private fun splitNodesByBr(nodes: List<Node>): List<List<Node>> {
        val groups = mutableListOf<List<Node>>()
        var current = mutableListOf<Node>()
        for (node in nodes) {
            if (node is Element && node.tagName().equals("br", ignoreCase = true)) {
                if (current.isNotEmpty()) {
                    groups += current
                    current = mutableListOf()
                }
            } else {
                current += node
            }
        }
        if (current.isNotEmpty()) {
            groups += current
        }
        return groups
    }

    private fun extractPlainText(nodes: List<Node>): String = buildString {
        nodes.forEach { node ->
            when (node) {
                is TextNode -> append(node.text())
                is Element -> append(node.text())
            }
        }
    }

    private fun stripLeadingFieldLabel(nodes: List<Node>): List<Node> {
        val result = mutableListOf<Node>()
        var stripped = false
        for (node in nodes) {
            if (!stripped && node is TextNode) {
                val text = node.text()
                val colonIdx = text.indexOfFirst { it == '：' || it == ':' }
                if (colonIdx >= 0) {
                    stripped = true
                    val remainder = text.substring(colonIdx + 1).trimStart()
                    if (remainder.isNotEmpty()) {
                        result += TextNode(remainder)
                    }
                    continue
                }
            }
            if (stripped || node !is TextNode || node.text().isNotBlank()) {
                result += node
            }
        }
        return result
    }

    private fun stripTrailingDateFromNodes(nodes: List<Node>): List<Node> {
        if (nodes.isEmpty()) return nodes
        val mutable = nodes.toMutableList()
        for (i in mutable.indices.reversed()) {
            val node = mutable[i]
            if (node is TextNode) {
                val cleaned = node.text().replace(TRAILING_DATE_REGEX, "").trimEnd()
                if (cleaned.isEmpty()) {
                    mutable.removeAt(i)
                } else {
                    mutable[i] = TextNode(cleaned)
                }
                break
            } else if (node is Element && node.text().isNotBlank()) {
                break
            }
        }
        return mutable
    }
}
