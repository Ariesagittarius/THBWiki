package cc.thbwiki.reader.data.parser.templates.datatable

import cc.thbwiki.reader.data.model.TableCell
import cc.thbwiki.reader.data.model.TableRowMeta
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import cc.thbwiki.reader.data.parser.templates.infobox.InfoboxCellStructureParser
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

    private val customToggleRegex = Regex("\\bmw-customtoggle-([^\\s]+)")
    private val customCollapsibleRegex = Regex("^mw-customcollapsible-(.+)$")

    private data class ActiveRowSpan(
        val cell: TableCell,
        var remainingRows: Int,
        var emitAsOriginNext: Boolean = false
    )

    fun parse(table: Element, trs: List<Element>, ctx: TemplateParseContext): WikiBlock? {
        if (trs.isEmpty()) return null

        val firstRow = trs.first()
        val firstRowThs = firstRow.select("> th")
        val firstRowTds = firstRow.select("> td")
        val firstRowHasCustomMeta = extractRowToggleTarget(firstRow) != null ||
            extractRowCollapsibleGroup(firstRow).first != null
        val hasBannerTitle = !firstRowHasCustomMeta && firstRowThs.size == 1 && firstRowTds.isEmpty() &&
            (firstRowThs.firstOrNull()?.attr("colspan")?.toIntOrNull() ?: 1) >= 2

        val isCollapsible = table.hasClass("mw-collapsible") && !firstRowHasCustomMeta
        var caption = table.selectFirst("caption")?.text()?.trim().orEmpty()

        val headers = mutableListOf<TableCell>()
        val rows = mutableListOf<List<TableCell>>()
        val rowMetas = mutableListOf<TableRowMeta>()

        // Detect responsive desktop artwork cells (e.g. `模板:店铺特典` `.bonus-image` or `.cover-artwork`)
        // so companion mobile-duplicate rows/cells (`.bonus-image-mobile`, `.cover-artwork-mobile`,
        // `.template-mobile-duplicate`) are dropped without duplicating images or corrupting rowspans.
        val hasDesktopArtwork = trs.any {
            it.selectFirst("td.bonus-image img, td.cover-artwork img, td.bonus-image, td.cover-artwork") != null
        }

        // Detect multi-row header tables where row 0 is a colspan banner (e.g. "东方红魔乡符卡列表" or "标记说明")
        // followed by the real multi-column <th> header row.
        val multiColHeaderIdx = if (hasBannerTitle) {
            trs.indexOfFirst { tr ->
                val ths = tr.select("> th")
                val tds = tr.select("> td")
                ths.size >= 2 && tds.isEmpty() && extractRowToggleTarget(tr) == null
            }
        } else -1

        // Pre-scan true data-grid column count across multi-cell rows so full-row section banners
        // (e.g. `<td colspan="3">必杀技</td>` at row 0, or `<td colspan="4">必杀技</td>` over 3-col rows)
        // are recognized accurately without inflating phantom columns.
        val estimatedBodyCols = trs.maxOfOrNull { tr ->
            if (isMobileDuplicateRow(tr, hasDesktopArtwork)) return@maxOfOrNull 0
            val cells = tr.select("> th, > td").filterNot { shouldSkipMobileDuplicateCell(it, hasDesktopArtwork) }
            if (cells.size >= 2) {
                cells.sumOf { parseSpan(it.attr("colspan"), default = 1, max = 64) }
            } else 0
        } ?: 0

        // 2D occupancy tracker for active vertical rowspans across body rows: colIdx -> ActiveRowSpan
        val activeRowSpans = HashMap<Int, ActiveRowSpan>()
        var expectedCols = estimatedBodyCols

        trs.forEachIndexed { idx, tr ->
            if (isMobileDuplicateRow(tr, hasDesktopArtwork)) {
                consumeSkippedRowSpanStep(activeRowSpans)
                return@forEachIndexed
            }

            val toggleTargetId = extractRowToggleTarget(tr)
            val (collapsibleGroupId, rowInitiallyCollapsed) = extractRowCollapsibleGroup(tr)
            val rowHasCustomMeta = toggleTargetId != null || collapsibleGroupId != null
            val rowMeta = TableRowMeta(
                toggleTargetId = toggleTargetId,
                collapsibleGroupId = collapsibleGroupId,
                initiallyCollapsed = rowInitiallyCollapsed
            )

            val ths = tr.select("> th").filterNot { shouldSkipMobileDuplicateCell(it, hasDesktopArtwork) }
            val tds = tr.select("> td").filterNot { shouldSkipMobileDuplicateCell(it, hasDesktopArtwork) }
            when {
                !rowHasCustomMeta && multiColHeaderIdx > 0 && idx < multiColHeaderIdx -> {
                    val line = tr.text().trim()
                    if (line.isNotBlank()) {
                        caption = if (caption.isBlank()) line else "$caption · $line"
                    }
                }
                !rowHasCustomMeta && multiColHeaderIdx > 0 && idx == multiColHeaderIdx -> {
                    headers += expandHeaderRow(ths, ctx)
                    expectedCols = maxOf(expectedCols, headers.size)
                }
                !rowHasCustomMeta && multiColHeaderIdx <= 0 && idx == 0 && ths.isNotEmpty() && tds.isEmpty() && !hasBannerTitle -> {
                    headers += expandHeaderRow(ths, ctx)
                    expectedCols = maxOf(expectedCols, headers.size)
                }
                !rowHasCustomMeta && multiColHeaderIdx <= 0 && idx == 0 && hasBannerTitle -> {
                    val line = tr.text().trim()
                    if (line.isNotBlank()) {
                        caption = if (caption.isBlank()) line else "$caption · $line"
                    }
                }
                else -> {
                    val rawCells = tr.select("> th, > td").filterNot { shouldSkipMobileDuplicateCell(it, hasDesktopArtwork) }
                    if (rawCells.isEmpty() && activeRowSpans.isEmpty()) return@forEachIndexed

                    // Genuine full-row banner inside tbody (e.g. `<th colspan="6">Extra Stage</th>`,
                    // `<tr style="text-align:center"><td colspan="3">怪LastWord</td></tr>`,
                    // or `<th colspan="2" class="mw-customtoggle-othervers-1">其他版本</th>`)
                    // ONLY when no active vertical rowspans from above occupy columns in this row!
                    if (rawCells.size == 1 && activeRowSpans.isEmpty()) {
                        val singleEl = rawCells.first()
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
                                rowMetas += rowMeta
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

                        val hAlign = extractHorizontalAlign(el, tr)
                        val vAlign = extractVerticalAlign(el, tr)
                        val parsedCell = parseTableCell(
                            el,
                            isHeader = el.tagName().equals("th", true),
                            ctx = ctx
                        ).copy(
                            colSpan = colSpan,
                            rowSpan = if (rowSpan == Int.MAX_VALUE) 2 else rowSpan,
                            alignCenter = hAlign == "center",
                            horizontalAlign = hAlign,
                            verticalAlign = vAlign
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
                        !rowHasCustomMeta &&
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
                            rowMetas += rowMeta
                        }
                    }
                }
            }
        }

        if (rows.isEmpty()) return null
        val hasCustomRowMeta = rowMetas.any { it.toggleTargetId != null || it.collapsibleGroupId != null }
        val dataTable = WikiBlock.DataTable(
            caption = caption,
            headers = headers,
            rows = rows,
            sortable = table.hasClass("sortable"),
            rowMetas = if (hasCustomRowMeta) rowMetas else emptyList()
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
            val parentTr = th.parent()?.takeIf { it.tagName().equals("tr", ignoreCase = true) }
            val hAlign = extractHorizontalAlign(th, parentTr)
            val vAlign = extractVerticalAlign(th, parentTr)
            out += parseTableCell(th, isHeader = true, ctx = ctx).copy(
                colSpan = colSpan,
                alignCenter = hAlign == "center",
                horizontalAlign = hAlign,
                verticalAlign = vAlign
            )
            repeat(colSpan - 1) {
                out += TableCell(isHeader = true, isColSpanContinuation = true)
            }
        }
        return out
    }

    private val textAlignRegex = Regex("text-align\\s*:\\s*(left|center|right|start|end)", RegexOption.IGNORE_CASE)
    private val verticalAlignRegex = Regex("vertical-align\\s*:\\s*(top|middle|bottom|baseline)", RegexOption.IGNORE_CASE)

    private fun extractHorizontalAlign(el: Element, parentTr: Element? = null): String? {
        parseHorizontalAlignFromElement(el)?.let { return it }
        if (parentTr != null) {
            parseHorizontalAlignFromElement(parentTr)?.let { return it }
        }
        return null
    }

    private fun parseHorizontalAlignFromElement(el: Element): String? {
        val styleMatch = textAlignRegex.find(el.attr("style"))?.groupValues?.getOrNull(1)?.lowercase()
        when (styleMatch) {
            "center" -> return "center"
            "right", "end" -> return "end"
            "left", "start" -> return "start"
        }
        when (el.attr("align").trim().lowercase()) {
            "center" -> return "center"
            "right" -> return "end"
            "left" -> return "start"
        }
        return when {
            el.hasClass("center") -> "center"
            el.hasClass("right") -> "end"
            el.hasClass("left") -> "start"
            else -> null
        }
    }

    private fun extractVerticalAlign(el: Element, parentTr: Element? = null): String? {
        parseVerticalAlignFromElement(el)?.let { return it }
        if (parentTr != null) {
            parseVerticalAlignFromElement(parentTr)?.let { return it }
        }
        return null
    }

    private fun parseVerticalAlignFromElement(el: Element): String? {
        val styleMatch = verticalAlignRegex.find(el.attr("style"))?.groupValues?.getOrNull(1)?.lowercase()
        when (styleMatch) {
            "top" -> return "top"
            "middle" -> return "middle"
            "bottom" -> return "bottom"
        }
        return when (el.attr("valign").trim().lowercase()) {
            "top" -> "top"
            "middle" -> "middle"
            "bottom" -> "bottom"
            else -> null
        }
    }

    private fun isCenteredElement(el: Element): Boolean = parseHorizontalAlignFromElement(el) == "center"

    private fun parseTableCell(cellEl: Element, isHeader: Boolean, ctx: TemplateParseContext): TableCell {
        val tone = extractCellSemanticTone(cellEl)
            ?: cellEl.parent()?.takeIf { it.tagName().equals("tr", ignoreCase = true) }?.let { extractCellSemanticTone(it) }

        // Preserve nested MediaWiki collapsible trees (e.g. `人类村落` -> `出现作品` -> `游戏作品`)
        // as structured WikiBlocks instead of flattening them into a single text paragraph.
        if (cellEl.selectFirst(".mw-collapsible") != null) {
            val blocks = ctx.parseContainerBlocks(cellEl)
            if (blocks.isNotEmpty()) {
                return TableCell(
                    blocks = blocks,
                    isHeader = isHeader,
                    semanticTone = tone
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
                isHeader = isHeader,
                semanticTone = tone
            )
        }

        val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cellEl.childNodes()))
        val inlineImageUrls = spans.filterIsInstance<WikiInlineSpan.InlineImage>().map { it.url }.toSet()
        val dedupedImages = if (inlineImageUrls.isEmpty()) images else images.filterNot { it.thumbnailUrl in inlineImageUrls }
        val inlineAudioBlocks = extractCellAudioTracks(cellEl)
        val endpointChips = if (!isHeader && dedupedImages.isEmpty() && inlineAudioBlocks.isEmpty()) {
            InfoboxCellStructureParser.parsePureEndpointCell(cellEl, ctx)
        } else {
            null
        }
        return TableCell(
            images = dedupedImages,
            spans = spans,
            blocks = inlineAudioBlocks,
            isHeader = isHeader,
            semanticTone = tone,
            endpointChips = endpointChips
        )
    }

    private fun extractRowToggleTarget(tr: Element): String? {
        customToggleRegex.find(tr.className())?.groupValues?.getOrNull(1)?.let { return it }
        tr.selectFirst("[class*=mw-customtoggle-]")?.let { el ->
            customToggleRegex.find(el.className())?.groupValues?.getOrNull(1)?.let { return it }
        }
        return null
    }

    private fun extractRowCollapsibleGroup(tr: Element): Pair<String?, Boolean> {
        val rawId = tr.id().trim()
        val groupId = customCollapsibleRegex.find(rawId)?.groupValues?.getOrNull(1)
            ?: return null to false
        val initiallyCollapsed = tr.hasClass("mw-collapsed") ||
            tr.attr("style").replace(" ", "").lowercase().contains("display:none")
        return groupId to initiallyCollapsed
    }

    private fun extractCellSemanticTone(el: Element): String? {
        // Pass 1: Explicit semantic contracts (`data-thb-media`, `.template-cell-yes/-no`, `.template-group-cell`)
        when (el.attr(TemplateContract.ATTR_MEDIA).trim().lowercase()) {
            "game", "doc", "document" -> return "danger"
            "book", "manga", "novel" -> return "success"
            "music", "cd", "audio" -> return "info"
            "other" -> return "neutral"
        }
        if (el.hasClass(TemplateContract.CLASS_CELL_YES)) return "success"
        if (el.hasClass(TemplateContract.CLASS_CELL_NO)) return "danger"
        if (el.hasClass(TemplateContract.CLASS_GROUP_CELL)) return "info"

        // Pass 2: Live THBWiki semantic cell classes (`bg-color-*-30/-10`, `table-yes`/`table-no`)
        val classes = el.classNames()
        if ("table-yes" in classes || "table-yes2" in classes || "yes" in classes) return "success"
        if ("table-no" in classes || "no" in classes) return "danger"
        for (cls in classes) {
            val lower = cls.lowercase()
            when {
                lower.startsWith("bg-color-danger") -> return "danger"
                lower.startsWith("bg-color-success") -> return "success"
                lower.startsWith("bg-color-info") -> return "info"
                lower.startsWith("bg-color-warning") -> return "warning"
                lower.startsWith("bg-color-neutral") -> return "neutral"
            }
        }
        return null
    }

    private fun shouldSkipMobileDuplicateCell(cellEl: Element, hasDesktopArtwork: Boolean): Boolean =
        cellEl.hasClass(TemplateContract.CLASS_MOBILE_DUPLICATE) ||
            (hasDesktopArtwork && TemplateContract.isMobileDuplicate(cellEl))

    private fun isMobileDuplicateRow(tr: Element, hasDesktopArtwork: Boolean): Boolean {
        if (tr.hasClass(TemplateContract.CLASS_MOBILE_DUPLICATE)) return true
        if (hasDesktopArtwork && TemplateContract.isMobileDuplicate(tr)) return true
        val directCells = tr.select("> th, > td")
        return directCells.isNotEmpty() && directCells.all { shouldSkipMobileDuplicateCell(it, hasDesktopArtwork) }
    }

    private fun consumeSkippedRowSpanStep(activeRowSpans: HashMap<Int, ActiveRowSpan>) {
        if (activeRowSpans.isEmpty()) return
        val finishedCols = mutableListOf<Int>()
        for ((col, active) in activeRowSpans) {
            if (active.remainingRows != Int.MAX_VALUE) {
                active.remainingRows -= 1
                if (active.remainingRows <= 0) {
                    finishedCols += col
                }
            }
        }
        finishedCols.forEach { activeRowSpans.remove(it) }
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
        return ThbWikiSiteConfig.uploadFileUrl(md5, encoded)
    }

    private fun hasCellContent(cell: TableCell): Boolean =
        cell.images.isNotEmpty() || cell.spans.isNotEmpty() || cell.listItems.isNotEmpty() || cell.blocks.isNotEmpty()

    private fun parseSpan(raw: String, default: Int, max: Int): Int {
        val parsed = raw.trim().toIntOrNull() ?: return default
        return parsed.coerceIn(1, max)
    }
}
