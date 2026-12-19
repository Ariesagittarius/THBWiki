package cc.thbwiki.reader.data.parser.templates.datatable

import cc.thbwiki.reader.data.model.TableCell
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import cc.thbwiki.reader.data.parser.templates.media.MediaEmbedParser
import org.jsoup.nodes.Element
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Decoupled lossless MediaWiki `wikitable` / `sortable` data-table parser with full 2D
 * `rowspan` and `colspan` occupancy-matrix expansion.
 *
 * Verified against real THBWiki MediaWiki API HTML (e.g. `符卡列表` / `东方红魔乡` where
 * rows with `rowspan="10"` / `rowspan="4"` leave subsequent `<tr>` elements with only 1 `<td>`
 * such as `<td>Lunatic</td>`). Expanding into a true 2D grid preserves column alignment while
 * marking carried cells with `isRowSpanContinuation = true` so the renderer can keep unsorted
 * views visually merged yet still sort accurately across all rows.
 */
object DataTableParser {

    private data class ActiveRowSpan(
        val cell: TableCell,
        var remainingRows: Int,
        var emitAsOriginNext: Boolean = false
    )

    fun parse(table: Element, trs: List<Element>, ctx: TemplateParseContext): WikiBlock? {
        if (trs.isEmpty()) return null

        val firstRowThs = trs.first().select("> th")
        val firstRowTds = trs.first().select("> td")
        val hasBannerTitle = firstRowThs.size == 1 && firstRowTds.isEmpty() &&
            (firstRowThs.first()!!.attr("colspan").toIntOrNull() ?: 1) >= 2

        val isCollapsible = table.hasClass("mw-collapsible")
        var caption = table.selectFirst("caption")?.text()?.trim().orEmpty()

        val headers = mutableListOf<TableCell>()
        val rows = mutableListOf<List<TableCell>>()

        // Detect multi-row header tables where row 0 is a colspan banner (e.g. "东方红魔乡符卡列表" or "标记说明")
        // followed by the real multi-column <th> header row.
        val multiColHeaderIdx = if (hasBannerTitle) {
            trs.indexOfFirst { tr ->
                val ths = tr.select("> th")
                val tds = tr.select("> td")
                ths.size >= 2 && tds.isEmpty()
            }
        } else -1

        // Pre-scan true data-grid column count across multi-cell rows so full-row section banners
        // (e.g. `<td colspan="3">必杀技</td>` at row 0, or `<td colspan="4">必杀技</td>` over 3-col rows)
        // are recognized accurately without inflating phantom columns.
        val estimatedBodyCols = trs.maxOfOrNull { tr ->
            val cells = tr.select("> th, > td")
            if (cells.size >= 2) {
                cells.sumOf { parseSpan(it.attr("colspan"), default = 1, max = 64) }
            } else 0
        } ?: 0

        // 2D occupancy tracker for active vertical rowspans across body rows: colIdx -> ActiveRowSpan
        val activeRowSpans = HashMap<Int, ActiveRowSpan>()
        var expectedCols = estimatedBodyCols

        trs.forEachIndexed { idx, tr ->
            val ths = tr.select("> th")
            val tds = tr.select("> td")
            when {
                multiColHeaderIdx > 0 && idx < multiColHeaderIdx -> {
                    val line = tr.text().trim()
                    if (line.isNotBlank()) {
                        caption = if (caption.isBlank()) line else "$caption · $line"
                    }
                }
                multiColHeaderIdx > 0 && idx == multiColHeaderIdx -> {
                    headers += expandHeaderRow(ths, ctx)
                    expectedCols = maxOf(expectedCols, headers.size)
                }
                multiColHeaderIdx <= 0 && idx == 0 && ths.isNotEmpty() && tds.isEmpty() && !hasBannerTitle -> {
                    headers += expandHeaderRow(ths, ctx)
                    expectedCols = maxOf(expectedCols, headers.size)
                }
                multiColHeaderIdx <= 0 && idx == 0 && hasBannerTitle -> {
                    val line = tr.text().trim()
                    if (line.isNotBlank()) {
                        caption = if (caption.isBlank()) line else "$caption · $line"
                    }
                }
                else -> {
                    val rawCells = tr.select("> th, > td")
                    if (rawCells.isEmpty() && activeRowSpans.isEmpty()) return@forEachIndexed

                    // Genuine full-row banner inside tbody (e.g. `<th colspan="6">Extra Stage</th>`
                    // or `<tr style="text-align:center"><td colspan="3">怪LastWord</td></tr>`)
                    // ONLY when no active vertical rowspans from above occupy columns in this row!
                    if (rawCells.size == 1 && activeRowSpans.isEmpty()) {
                        val singleEl = rawCells.first()!!
                        val singleColSpan = parseSpan(singleEl.attr("colspan"), default = 1, max = 64)
                        val gridCols = maxOf(expectedCols, estimatedBodyCols)
                        val isRealBanner = gridCols >= 2 &&
                            (singleColSpan >= gridCols || (singleEl.tagName().equals("th", true) && singleColSpan >= 2))
                        if (isRealBanner) {
                            val centered = isCenteredElement(tr) || isCenteredElement(singleEl) ||
                                singleEl.tagName().equals("th", true)
                            val bannerCell = parseTableCell(
                                singleEl,
                                isHeader = singleEl.tagName().equals("th", true),
                                ctx = ctx
                            ).copy(colSpan = gridCols, alignCenter = centered)
                            if (hasCellContent(bannerCell)) {
                                rows += listOf(bannerCell)
                            }
                            return@forEachIndexed
                        }
                    }

                    val rowCells = HashMap<Int, TableCell>()
                    val hadActiveRowSpansBeforeRow = activeRowSpans.isNotEmpty()
                    var colIdx = 0

                    // 1. Place any cells carried over from active vertical rowspans
                    val finishedCols = mutableListOf<Int>()
                    for ((col, active) in activeRowSpans) {
                        val isCont = !active.emitAsOriginNext
                        active.emitAsOriginNext = false
                        rowCells[col] = active.cell.copy(isRowSpanContinuation = isCont)
                        if (active.remainingRows != Int.MAX_VALUE) {
                            active.remainingRows -= 1
                            if (active.remainingRows <= 0) {
                                finishedCols += col
                            }
                        }
                    }
                    finishedCols.forEach { activeRowSpans.remove(it) }

                    // 2. Place explicit DOM cells into the next unoccupied column slots
                    var allExplicitAreMultiRowSpan = rawCells.isNotEmpty()
                    val newlyAddedSpanCols = mutableListOf<Int>()
                    for (el in rawCells) {
                        while (rowCells.containsKey(colIdx)) {
                            colIdx++
                        }
                        val colSpan = parseSpan(el.attr("colspan"), default = 1, max = 64)
                        val rawRowSpan = el.attr("rowspan").trim().toIntOrNull()
                        val rowSpan = when {
                            rawRowSpan == null -> 1
                            rawRowSpan == 0 -> Int.MAX_VALUE // HTML5: span remaining rows in section
                            else -> rawRowSpan.coerceIn(1, 500)
                        }
                        if (rowSpan < 2) allExplicitAreMultiRowSpan = false

                        val parsedCell = parseTableCell(
                            el,
                            isHeader = el.tagName().equals("th", true),
                            ctx = ctx
                        ).copy(
                            colSpan = colSpan,
                            rowSpan = if (rowSpan == Int.MAX_VALUE) 2 else rowSpan,
                            alignCenter = isCenteredElement(el)
                        )

                        for (c in 0 until colSpan) {
                            val targetCol = colIdx + c
                            val slotCell = if (c == 0) {
                                parsedCell
                            } else {
                                TableCell(
                                    isHeader = parsedCell.isHeader,
                                    isColSpanContinuation = true
                                )
                            }
                            rowCells[targetCol] = slotCell
                            if (rowSpan > 1) {
                                val remaining = if (rowSpan == Int.MAX_VALUE) Int.MAX_VALUE else rowSpan - 1
                                activeRowSpans[targetCol] = ActiveRowSpan(
                                    cell = slotCell,
                                    remainingRows = remaining
                                )
                                newlyAddedSpanCols += targetCol
                            }
                        }
                        colIdx += colSpan
                    }

                    // MediaWiki quirk (e.g. `人类村落` 基本信息 -> <tr><td rowspan="3"><b>出现作品</b></td></tr>`):
                    // A row that contains ONLY rowspan>=2 header/label cells and leaves remaining columns empty
                    // collapses visually in HTML browsers so the label starts alongside the next row's content.
                    if (!hadActiveRowSpansBeforeRow &&
                        allExplicitAreMultiRowSpan &&
                        expectedCols >= 2 &&
                        colIdx < expectedCols
                    ) {
                        newlyAddedSpanCols.forEach { col ->
                            activeRowSpans[col]?.emitAsOriginNext = true
                        }
                        return@forEachIndexed
                    }

                    val maxColInRow = (rowCells.keys.maxOrNull() ?: -1) + 1
                    val finalWidth = maxOf(expectedCols, maxColInRow)
                    if (finalWidth > expectedCols) expectedCols = finalWidth

                    if (finalWidth > 0) {
                        val denseRow = List(finalWidth) { c -> rowCells[c] ?: TableCell() }
                        if (denseRow.any { hasCellContent(it) }) {
                            rows += denseRow
                        }
                    }
                }
            }
        }

        if (rows.isEmpty()) return null
        val dataTable = WikiBlock.DataTable(
            caption = caption,
            headers = headers,
            rows = rows,
            sortable = table.hasClass("sortable")
        )
        return if (isCollapsible) {
            val fallbackTitle = headers.firstOrNull()?.spans
                ?.filterIsInstance<WikiInlineSpan.Text>()
                ?.joinToString("") { it.text }
                .orEmpty()
            WikiBlock.Collapsible(
                title = caption.ifBlank { fallbackTitle.ifBlank { "展开表格" } },
                initiallyCollapsed = table.hasClass("mw-collapsed"),
                blocks = listOf(dataTable)
            )
        } else {
            dataTable
        }
    }

    private fun expandHeaderRow(ths: List<Element>, ctx: TemplateParseContext): List<TableCell> {
        val out = mutableListOf<TableCell>()
        for (th in ths) {
            val colSpan = parseSpan(th.attr("colspan"), default = 1, max = 64)
            out += parseTableCell(th, isHeader = true, ctx = ctx).copy(
                colSpan = colSpan,
                alignCenter = isCenteredElement(th)
            )
            repeat(colSpan - 1) {
                out += TableCell(isHeader = true, isColSpanContinuation = true)
            }
        }
        return out
    }

    private fun isCenteredElement(el: Element): Boolean {
        val style = el.attr("style").lowercase()
        if (style.contains("text-align") && style.contains("center")) return true
        if (el.attr("align").equals("center", ignoreCase = true)) return true
        return el.hasClass("center")
    }

    private fun parseTableCell(cellEl: Element, isHeader: Boolean, ctx: TemplateParseContext): TableCell {
        // Preserve nested MediaWiki collapsible trees (e.g. `人类村落` -> `出现作品` -> `游戏作品`)
        // as structured WikiBlocks instead of flattening them into a single text paragraph.
        if (cellEl.selectFirst(".mw-collapsible") != null) {
            val blocks = ctx.parseContainerBlocks(cellEl)
            if (blocks.isNotEmpty()) {
                return TableCell(
                    blocks = blocks,
                    isHeader = isHeader
                )
            }
        }

        val images = ctx.parseAllContentImagesIn(cellEl)

        val nestedLists = cellEl.select("> ul, > ol, > div > ul, > div > ol")
        if (nestedLists.isNotEmpty()) {
            val items = nestedLists.flatMap { ctx.parseListElement(it) }
            return TableCell(
                images = images,
                listItems = items,
                isHeader = isHeader
            )
        }

        val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cellEl.childNodes()))
        val inlineAudioBlocks = extractCellAudioTracks(cellEl)
        return TableCell(
            images = images,
            spans = spans,
            blocks = inlineAudioBlocks,
            isHeader = isHeader
        )
    }

    /**
     * Extracts inline `<audio>` elements (e.g. THBWiki music entry `MP3格式` rows) and
     * direct `.mid`/`.midi` `文件:` links (e.g. `官方MIDI` rows) as playable `WikiBlock.AudioTrack`s.
     */
    private fun extractCellAudioTracks(cellEl: Element): List<WikiBlock> {
        val out = mutableListOf<WikiBlock>()
        val seenUrls = hashSetOf<String>()

        cellEl.select("audio").forEach { audioEl ->
            val track = MediaEmbedParser.extractAudioTrack(audioEl, cellEl)
            if (track != null && seenUrls.add(track.audioUrl)) {
                out += track
            }
        }

        if (out.isEmpty()) {
            cellEl.select("a[href]").forEach { link ->
                val titleAttr = link.attr("title").trim()
                val text = link.text().trim()
                val rawFile = when {
                    titleAttr.startsWith("文件:") -> titleAttr.removePrefix("文件:")
                    titleAttr.startsWith("File:", ignoreCase = true) -> titleAttr.substring(5)
                    text.lowercase().endsWith(".mid") || text.lowercase().endsWith(".midi") -> text
                    else -> ""
                }.trim()
                val lower = rawFile.lowercase()
                if (rawFile.isNotBlank() && (lower.endsWith(".mid") || lower.endsWith(".midi"))) {
                    val uploadUrl = buildMediaWikiUploadUrl(rawFile)
                    if (seenUrls.add(uploadUrl)) {
                        out += WikiBlock.AudioTrack(
                            title = rawFile,
                            subtitle = "MIDI 合成音源",
                            fileName = rawFile,
                            audioUrl = uploadUrl
                        )
                    }
                }
            }
        }
        return out
    }

    /**
     * Derives THBWiki's standard MediaWiki MD5-bucketed upload URL (`upload.thbwiki.cc/a/ab/<Name>`).
     * MediaWiki normalizes spaces to underscores and capitalizes the first ASCII character if applicable.
     */
    private fun buildMediaWikiUploadUrl(rawFileName: String): String {
        val normalized = rawFileName.trim().replace(' ', '_')
        val md5 = MessageDigest.getInstance("MD5")
            .digest(normalized.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val encoded = URLEncoder.encode(normalized, "UTF-8").replace("+", "%20")
        return "https://upload.thbwiki.cc/${md5[0]}/${md5.substring(0, 2)}/$encoded"
    }

    private fun hasCellContent(cell: TableCell): Boolean =
        cell.images.isNotEmpty() || cell.spans.isNotEmpty() || cell.listItems.isNotEmpty() || cell.blocks.isNotEmpty()

    private fun parseSpan(raw: String, default: Int, max: Int): Int {
        val parsed = raw.trim().toIntOrNull() ?: return default
        return parsed.coerceIn(1, max)
    }
}
