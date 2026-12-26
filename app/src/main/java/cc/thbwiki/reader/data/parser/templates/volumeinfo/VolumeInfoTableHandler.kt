package cc.thbwiki.reader.data.parser.templates.volumeinfo

import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.VolumeInfoEntry
import cc.thbwiki.reader.data.model.VolumePubRow
import cc.thbwiki.reader.data.model.VolumeSpecItem
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import cc.thbwiki.reader.data.settings.ThbContentRatingHtmlPreprocessor
import org.jsoup.nodes.Element

/**
 * Template handler for THBWiki official book / manga tankobon publication tables
 * (`table.infobox.infobox2.volume-info`, e.g., 东方醉蝶华, 东方茨歌仙, 东方铃奈庵, 东方求闻史纪).
 */
object VolumeInfoTableHandler : TableTemplateHandler {
    override val id: String = "volume_info"
    override val priority: Int = 90

    override fun matches(table: Element, trs: List<Element>): Boolean =
        table.className().lowercase().contains("volume-info")

    override fun parse(
        table: Element,
        trs: List<Element>,
        ctx: TemplateParseContext
    ): WikiBlock.VolumeInfoCatalog? {
        val volumes = mutableListOf<VolumeInfoEntry>()
        var currentTitle = ""
        var currentCover: GalleryImage? = null
        val currentSpecs = mutableListOf<VolumeSpecItem>()
        val currentRows = mutableListOf<VolumePubRow>()

        fun extractShortTabLabel(title: String, index: Int): String {
            val volMatch = Regex("第[一二三四五六七八九十百千\\d]+[卷册话部]").find(title)
            if (volMatch != null) return volMatch.value
            val enMatch = Regex("Vol\\.?\\s*\\d+", RegexOption.IGNORE_CASE).find(title)
            if (enMatch != null) return enMatch.value
            val tail = title.trim()
            return if (tail.length in 1..8) tail else "第${index + 1}卷"
        }

        fun flushVolume() {
            if (currentTitle.isBlank() && currentCover == null && currentSpecs.isEmpty() && currentRows.isEmpty()) {
                return
            }
            val title = currentTitle
            val baseTab = extractShortTabLabel(title, volumes.size)
            val existingCount = volumes.count { it.shortTabLabel == baseTab || it.shortTabLabel.startsWith("$baseTab ") }
            val tabLabel = if (existingCount == 0) baseTab else "$baseTab (${existingCount + 1})"
            volumes += VolumeInfoEntry(
                title = title,
                shortTabLabel = tabLabel,
                coverImage = currentCover,
                specs = currentSpecs.toList(),
                rows = currentRows.toList()
            )
            currentTitle = ""
            currentCover = null
            currentSpecs.clear()
            currentRows.clear()
        }

        for (tr in trs) {
            val ths = tr.select("> th")
            val tds = tr.select("> td")

            // 1. Cover + 规格信息 nested table row marks the start of a volume
            val nestedTable = if (ths.isEmpty() && tds.size == 1) tds.first()!!.selectFirst("table") else null
            if (nestedTable != null) {
                if (currentTitle.isNotBlank() || currentRows.isNotEmpty() || currentCover != null) {
                    flushVolume()
                }
                val img = nestedTable.selectFirst("img")
                if (img != null) {
                    val thumb = ctx.extractBestImageUrl(img)
                    if (thumb != null) {
                        currentCover = GalleryImage(
                            thumbnailUrl = thumb,
                            fullUrl = ctx.deriveFullImageUrl(thumb),
                            caption = img.attr("alt").trim(),
                            contentRating = ThbContentRatingHtmlPreprocessor.extractContentRating(img)
                        )
                    }
                }
                val innerTrs = nestedTable.select("> tbody > tr, > tr")
                var pendingSpecLabel: String? = null
                for (itr in innerTrs) {
                    val iThs = itr.select("> th")
                    val iTds = itr.select("> td").filter { it.selectFirst("img") == null }
                    if (iThs.isNotEmpty() && iTds.isNotEmpty()) {
                        val k = iThs.first()!!.text().trim()
                        val v = iTds.first()!!.text().trim()
                        if (k.isNotBlank() && k != "规格信息" && v.isNotBlank()) {
                            currentSpecs += VolumeSpecItem(label = k, value = v)
                        }
                        pendingSpecLabel = null
                    } else if (iThs.isNotEmpty()) {
                        val k = iThs.first()!!.text().trim()
                        if (k.isNotBlank() && k != "规格信息") {
                            pendingSpecLabel = k
                        }
                    } else if (iTds.isNotEmpty() && pendingSpecLabel != null) {
                        val v = iTds.first()!!.text().trim()
                        if (v.isNotBlank()) {
                            currentSpecs += VolumeSpecItem(label = pendingSpecLabel, value = v)
                        }
                        pendingSpecLabel = null
                    }
                }
                continue
            }

            // 2. Full-width banner <th> (volume title or sub-section like "其他语言版")
            if (ths.size == 1 && tds.isEmpty()) {
                val th = ths.first()!!
                val text = th.text().trim()
                if (text.isBlank()) continue
                if (currentTitle.isBlank()) {
                    currentTitle = text
                } else {
                    val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(th.childNodes()))
                    currentRows += VolumePubRow(
                        label = text,
                        primarySpans = emptyList(),
                        isSubHeader = true,
                        subHeaderSpans = if (spans.isNotEmpty()) spans else listOf(WikiInlineSpan.Text(text))
                    )
                }
                continue
            }

            // 3. Publication data row: <th>label</th> + 1..3+ <td> cells (publisher | date | price)
            if (ths.isNotEmpty() && tds.isNotEmpty()) {
                val label = ths.first()!!.text().trim()
                if (label.isBlank()) continue
                when (tds.size) {
                    1 -> {
                        val primary = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(tds[0].childNodes()))
                        if (primary.isNotEmpty()) {
                            currentRows += VolumePubRow(label = label, primarySpans = primary)
                        }
                    }
                    2 -> {
                        val primary = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(tds[0].childNodes()))
                        val second = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(tds[1].childNodes()))
                        if (primary.isNotEmpty() || second.isNotEmpty()) {
                            currentRows += VolumePubRow(
                                label = label,
                                primarySpans = primary,
                                priceSpans = second
                            )
                        }
                    }
                    else -> {
                        val primary = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(tds[0].childNodes()))
                        val dateText = tds[1].text().trim()
                        val priceCombined = mutableListOf<WikiInlineSpan>()
                        for (i in 2 until tds.size) {
                            val cellSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(tds[i].childNodes()))
                            if (cellSpans.isNotEmpty()) {
                                if (priceCombined.isNotEmpty()) priceCombined += WikiInlineSpan.Text(" ")
                                priceCombined += cellSpans
                            }
                        }
                        if (primary.isNotEmpty() || dateText.isNotBlank() || priceCombined.isNotEmpty()) {
                            currentRows += VolumePubRow(
                                label = label,
                                primarySpans = primary,
                                dateText = dateText,
                                priceSpans = priceCombined
                            )
                        }
                    }
                }
            }
        }

        flushVolume()
        if (volumes.isEmpty()) return null
        return WikiBlock.VolumeInfoCatalog(volumes = volumes)
    }
}
