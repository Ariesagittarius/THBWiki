package cc.thbwiki.reader.data.parser.templates.musicroom

import cc.thbwiki.reader.data.model.MusicRoomTrack
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Template handler for THBWiki Music Room tables (`table.tt-type-musicroom`).
 */
object MusicRoomTableHandler : TableTemplateHandler {
    override val id: String = "musicroom_table"
    override val priority: Int = 100

    override fun matches(table: Element, trs: List<Element>): Boolean =
        table.hasClass("tt-type-musicroom")

    override fun parse(
        table: Element,
        trs: List<Element>,
        ctx: TemplateParseContext
    ): WikiBlock.MusicRoomSection? {
        val tracks = mutableListOf<MusicRoomTrack>()
        var current: MusicRoomTrack? = null

        for (tr in trs) {
            when {
                tr.hasClass("tt-header") || tr.selectFirst("td.tt-titleja, td.tt-titlezh, td.tt-category") != null -> {
                    current?.let { tracks += it }
                    val catTd = tr.selectFirst("td.tt-category")
                    val catSpans = catTd?.let { td ->
                        val container = td.selectFirst(".poem") ?: td
                        ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(container.childNodes()))
                            .map { span ->
                                if (span is WikiInlineSpan.Text) {
                                    WikiInlineSpan.Text(span.text.replace('\n', ' '))
                                } else span
                            }
                    }.orEmpty()
                    val catText = catTd?.text()?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
                    val titleJaTd = tr.selectFirst("td.tt-titleja")
                    val titleZhTd = tr.selectFirst("td.tt-titlezh")
                    val collectedTitleFootnotes = mutableListOf<WikiInlineSpan.FootnoteRef>()
                    fun extractFootnotesFrom(td: Element?): String {
                        if (td == null) return ""
                        val clone = td.clone()
                        clone.select("sup.reference").forEach { sup ->
                            val a = sup.selectFirst("a[href]")
                            val href = a?.attr("href").orEmpty().removePrefix("#")
                            val label = sup.text().trim().removePrefix("[").removeSuffix("]")
                            if (href.isNotBlank() && label.isNotBlank()) {
                                collectedTitleFootnotes += WikiInlineSpan.FootnoteRef(label = label, footnoteId = href)
                            }
                            sup.remove()
                        }
                        return clone.text().trim()
                    }
                    val titleJa = extractFootnotesFrom(titleJaTd)
                    val titleZhLink = titleZhTd?.selectFirst("a[href]")
                    val titleZh = extractFootnotesFrom(titleZhTd)
                    val titleZhHref = titleZhLink?.attr("href").orEmpty()
                    val titleZhPage = titleZhLink?.let { ctx.extractWikiTarget(it) }
                    val titleZhIsRed = titleZhLink?.hasClass("new") == true || titleZhHref.contains("redlink=1")
                    val composer = tr.selectFirst("td.tt-composer")?.text()?.trim().orEmpty()

                    current = MusicRoomTrack(
                        trackNumber = tracks.size + 1,
                        categorySpans = catSpans,
                        categoryText = catText,
                        titleJa = titleJa,
                        titleZh = titleZh,
                        titleZhPage = titleZhPage,
                        titleZhIsRed = titleZhIsRed,
                        composer = composer,
                        titleFootnotes = collectedTitleFootnotes.distinctBy { it.footnoteId }
                    )
                }
                tr.hasClass("tt-audio") || tr.selectFirst("td.tt-mp3, audio") != null -> {
                    val audioEl = tr.selectFirst("audio[src], audio source[src]")
                    val src = audioEl?.attr("src")?.trim().orEmpty()
                    val fileName = tr.selectFirst("td.tt-mp3 a")?.text()?.trim().orEmpty()
                        .ifBlank { src.substringAfterLast('/').substringBefore('?') }
                    if (src.isNotBlank()) {
                        current = (current ?: MusicRoomTrack(trackNumber = tracks.size + 1)).copy(
                            audioUrl = ctx.normalizeUrl(src),
                            audioFileName = fileName
                        )
                    }
                }
                tr.hasClass("tt-source") || tr.selectFirst("td.tt-source") != null -> {
                    val srcTd = tr.selectFirst("td.tt-source")
                    val srcClone = srcTd?.clone()
                    val srcRefs = mutableListOf<WikiInlineSpan.FootnoteRef>()
                    srcClone?.select("sup.reference")?.forEach { sup ->
                        val a = sup.selectFirst("a[href]")
                        val href = a?.attr("href").orEmpty().removePrefix("#")
                        val label = sup.text().trim().removePrefix("[").removeSuffix("]")
                        if (href.isNotBlank() && label.isNotBlank()) {
                            srcRefs += WikiInlineSpan.FootnoteRef(label = label, footnoteId = href)
                        }
                        sup.remove()
                    }
                    val srcText = srcClone?.text()
                        ?.replace(Regex("\\s+"), " ")
                        ?.trim()
                        .orEmpty()
                    if (srcText.isNotBlank() || srcRefs.isNotEmpty()) {
                        current = (current ?: MusicRoomTrack(trackNumber = tracks.size + 1)).copy(
                            sourceLabel = srcText,
                            sourceFootnotes = srcRefs.distinctBy { it.footnoteId }
                        )
                    }
                }
                tr.hasClass("tt-comment") || tr.selectFirst("td.tt-ja, td.tt-zh") != null -> {
                    val jaTd = tr.selectFirst("td.tt-ja")
                    val zhTd = tr.selectFirst("td.tt-zh")
                    val ja = jaTd?.let { ctx.cleanMusicRoomComment(ctx.extractLinePreservingText(it)) }.orEmpty()
                    val zh = zhTd?.let { ctx.cleanMusicRoomComment(ctx.extractLinePreservingText(it)) }.orEmpty()
                    if (ja.isNotBlank() || zh.isNotBlank()) {
                        current = (current ?: MusicRoomTrack(trackNumber = tracks.size + 1)).copy(
                            commentJa = ja,
                            commentZh = zh
                        )
                    }
                }
            }
        }
        current?.let { tracks += it }
        return if (tracks.isNotEmpty()) WikiBlock.MusicRoomSection(tracks) else null
    }
}
