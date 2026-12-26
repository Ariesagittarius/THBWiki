package cc.thbwiki.reader.data.parser.templates.bilingual

import cc.thbwiki.reader.data.model.BilingualEntry
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.NavboxGroup
import cc.thbwiki.reader.data.model.VideoLink
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import cc.thbwiki.reader.data.parser.templates.media.MediaEmbedParser
import cc.thbwiki.reader.data.parser.templates.navbox.NavboxParser
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

/**
 * Decoupled parser for THBWiki bilingual manga / interview / story DSL sections
 * (`jah`, `zhh`, `ja`, `zh`, `text`, `status`, `char=...`).
 */
object BilingualDslParser {

    fun matches(root: Element): Boolean {
        if (root.selectFirst("table.tt-table") != null) return false
        val raw = root.text()
        val hasPairs = (raw.contains("jah ") || raw.contains("zhh ") || raw.contains("char=")) &&
            (raw.contains(" ja ") || raw.contains(" zh ") || raw.contains("\nja\n") || raw.contains("\nzh\n"))
        if (hasPairs) return true
        val pText = root.select("> p").joinToString("\n") { it.wholeText() }
        val markerHits = Regex("""(?m)^\s*(jah|zhh|ja|zh|text|status|char=.+)\s*$""").findAll(pText).count()
        return markerHits >= 3
    }

    fun parse(
        root: Element,
        navboxesOut: MutableList<NavboxGroup>,
        ctx: TemplateParseContext
    ): List<WikiBlock> {
        val out = mutableListOf<WikiBlock>()
        val entries = mutableListOf<BilingualEntry>()
        val pendingVideoLinks = mutableListOf<VideoLink>()
        var pendingVideoThumb: String? = null

        var activeMarker = ""
        var activeSpeaker: String? = null
        var pendingStatusText: String? = null
        var pendingJaHeading: String? = null
        var pendingJaText: String? = null
        var pendingZhText: String? = null
        var pendingJaCaption = false
        var pendingJaBox: String? = null
        var pendingImage: GalleryImage? = null

        fun flushVideos() {
            if (pendingVideoLinks.isNotEmpty()) {
                val sorted = pendingVideoLinks
                    .distinctBy { it.watchUrl }
                    .sortedBy { if (it.platform == "哔哩哔哩") 0 else 1 }
                out += WikiBlock.VideoCard(
                    title = "附带视频",
                    thumbnailUrl = pendingVideoThumb,
                    links = sorted
                )
                pendingVideoLinks.clear()
                pendingVideoThumb = null
            }
        }

        fun flushPending() {
            pendingStatusText?.let {
                entries += BilingualEntry.StageDirection(text = it)
                pendingStatusText = null
            }
            pendingJaHeading?.let {
                entries += BilingualEntry.Heading(ja = it, zh = "")
                pendingJaHeading = null
            }
            pendingJaBox?.let {
                entries += BilingualEntry.BoxedNote(ja = it, zh = "")
                pendingJaBox = null
            }
            pendingImage?.let { img ->
                entries += BilingualEntry.Media(
                    image = img,
                    captionJa = pendingJaText.orEmpty(),
                    captionZh = ""
                )
                pendingImage = null
                pendingJaText = null
                pendingJaCaption = false
            }
            val spk = activeSpeaker
            if (spk != null) {
                if (!pendingJaText.isNullOrBlank() || !pendingZhText.isNullOrBlank()) {
                    entries += BilingualEntry.Dialogue(
                        speaker = spk,
                        ja = pendingJaText.orEmpty(),
                        zh = pendingZhText.orEmpty()
                    )
                }
                pendingJaText = null
                pendingZhText = null
                pendingJaCaption = false
            } else {
                pendingJaText?.let {
                    entries += BilingualEntry.Paragraph(ja = it, zh = pendingZhText.orEmpty(), isCaption = pendingJaCaption)
                    pendingJaText = null
                    pendingZhText = null
                    pendingJaCaption = false
                }
                pendingZhText?.let {
                    entries += BilingualEntry.Paragraph(ja = "", zh = it, isCaption = pendingJaCaption)
                    pendingZhText = null
                    pendingJaCaption = false
                }
            }
        }

        fun feedTaggedText(marker: String, text: String, isCaptionHint: Boolean, isBox: Boolean) {
            val clean = text.trim()
            if (clean.isBlank()) return
            when (marker) {
                "status" -> {
                    pendingStatusText = if (pendingStatusText.isNullOrBlank()) clean else "$pendingStatusText\n$clean"
                }
                "jah" -> {
                    flushPending()
                    activeSpeaker = null
                    pendingJaHeading = clean
                }
                "zhh" -> {
                    val ja = pendingJaHeading.orEmpty()
                    pendingJaHeading = null
                    entries += BilingualEntry.Heading(ja = ja, zh = clean)
                }
                "ja" -> {
                    if (isBox) {
                        if (pendingJaBox != null) flushPending()
                        pendingJaBox = clean
                    } else if (activeSpeaker != null) {
                        if (pendingZhText != null) flushPending()
                        pendingJaText = if (pendingJaText.isNullOrBlank()) clean else "$pendingJaText\n$clean"
                    } else {
                        if (pendingJaText != null && pendingImage == null) flushPending()
                        pendingJaText = if (pendingJaText.isNullOrBlank()) clean else "$pendingJaText\n$clean"
                        pendingJaCaption = pendingJaCaption || isCaptionHint
                    }
                }
                "zh" -> {
                    when {
                        isBox || pendingJaBox != null -> {
                            val ja = pendingJaBox.orEmpty()
                            pendingJaBox = null
                            entries += BilingualEntry.BoxedNote(ja = ja, zh = clean)
                        }
                        pendingImage != null -> {
                            val img = pendingImage!!
                            val capJa = pendingJaText.orEmpty()
                            pendingImage = null
                            pendingJaText = null
                            pendingJaCaption = false
                            entries += BilingualEntry.Media(image = img, captionJa = capJa, captionZh = clean)
                        }
                        activeSpeaker != null -> {
                            pendingZhText = if (pendingZhText.isNullOrBlank()) clean else "$pendingZhText\n$clean"
                        }
                        else -> {
                            val ja = pendingJaText.orEmpty()
                            val cap = pendingJaCaption || isCaptionHint
                            pendingJaText = null
                            pendingJaCaption = false
                            entries += BilingualEntry.Paragraph(ja = ja, zh = clean, isCaption = cap)
                        }
                    }
                }
                "text" -> {
                    flushPending()
                    activeSpeaker = null
                    entries += BilingualEntry.Paragraph(ja = "", zh = clean)
                }
            }
        }

        for (child in root.children()) {
            val tag = child.tagName().lowercase()
            when {
                tag in setOf("h1", "h2", "h3", "h4", "h5", "h6") ||
                    (tag == "div" && child.hasClass("mw-heading") && child.selectFirst("> h1, > h2, > h3, > h4, > h5, > h6") != null) -> {
                    flushPending()
                    if (entries.isNotEmpty()) {
                        out += WikiBlock.BilingualSection(entries.toList())
                        entries.clear()
                    }
                    val headingEl = if (tag == "div") {
                        child.selectFirst("> h1, > h2, > h3, > h4, > h5, > h6")!!
                    } else {
                        child
                    }
                    val level = headingEl.tagName().substring(1).toIntOrNull() ?: 2
                    val headline = headingEl.selectFirst(".mw-headline")
                    val text = (headline ?: headingEl).text().trim()
                    val anchor = headline?.id()?.takeIf { it.isNotBlank() } ?: headingEl.id().orEmpty()
                    if (text.isNotBlank()) {
                        out += WikiBlock.Heading(level = level, text = text, anchor = anchor)
                    }
                }
                child.hasClass("navbox") -> {
                    flushPending()
                    if (entries.isNotEmpty()) {
                        out += WikiBlock.BilingualSection(entries.toList())
                        entries.clear()
                    }
                    NavboxParser.parse(child, ctx)?.let { g ->
                        navboxesOut += g
                        out += WikiBlock.NavboxCard(g)
                    }
                }
                tag == "pre" -> {
                    val txt = child.text().trim()
                    if (txt.isNotBlank()) {
                        feedTaggedText(activeMarker.ifBlank { "zh" }, txt, isCaptionHint = false, isBox = true)
                    }
                }
                tag == "p" -> {
                    val buf = StringBuilder()
                    var bufIsCaption = false
                    fun commitBuf() {
                        val s = buf.toString().trim()
                        if (s.isNotBlank()) {
                            feedTaggedText(activeMarker.ifBlank { "zh" }, s, isCaptionHint = bufIsCaption, isBox = false)
                        }
                        buf.clear()
                        bufIsCaption = false
                    }

                    for (node in child.childNodes()) {
                        when (node) {
                            is TextNode -> {
                                val lines = node.wholeText.split("\n")
                                lines.forEachIndexed { lineIdx, rawLine ->
                                    val trimmed = rawLine.trim()
                                    when {
                                        trimmed.startsWith("char=", ignoreCase = true) -> {
                                            commitBuf()
                                            flushPending()
                                            activeSpeaker = trimmed.substringAfter("=").trim().ifBlank { null }
                                            activeMarker = ""
                                        }
                                        trimmed.equals("status", ignoreCase = true) -> {
                                            commitBuf()
                                            flushPending()
                                            activeSpeaker = null
                                            activeMarker = "status"
                                        }
                                        trimmed in setOf("jah", "zhh", "ja", "zh", "text") -> {
                                            commitBuf()
                                            if (trimmed == "ja" && pendingZhText != null) {
                                                flushPending()
                                            }
                                            activeMarker = trimmed
                                        }
                                        trimmed.equals("XX", ignoreCase = true) || trimmed == "end" -> {
                                            commitBuf()
                                            flushPending()
                                            activeSpeaker = null
                                            activeMarker = ""
                                        }
                                        trimmed.isNotBlank() -> {
                                            if (buf.isNotEmpty() && lineIdx > 0) buf.append('\n')
                                            buf.append(trimmed)
                                        }
                                    }
                                }
                            }
                            is Element -> {
                                val img = if (node.tagName().equals("img", true)) node else node.selectFirst("img")
                                if (img != null && node.text().isBlank()) {
                                    commitBuf()
                                    ctx.extractBestImageUrl(img)?.let { url ->
                                        flushPending()
                                        pendingImage = GalleryImage(
                                            thumbnailUrl = url,
                                            fullUrl = ctx.deriveFullImageUrl(url),
                                            caption = img.attr("alt")
                                        )
                                    }
                                } else {
                                    val t = node.text().trim()
                                    if (t.isNotBlank()) {
                                        if (node.tagName().equals("small", true) || node.selectFirst("small") != null) {
                                            bufIsCaption = true
                                        }
                                        buf.append(t)
                                    }
                                }
                            }
                        }
                    }
                    commitBuf()
                }
                else -> {
                    val (vLinks, vThumb) = MediaEmbedParser.extractVideoLinks(child)
                    if (vLinks.isNotEmpty()) {
                        flushPending()
                        if (entries.isNotEmpty()) {
                            out += WikiBlock.BilingualSection(entries.toList())
                            entries.clear()
                        }
                        pendingVideoLinks += vLinks
                        if (pendingVideoThumb == null && vThumb != null) pendingVideoThumb = vThumb
                    } else {
                        flushPending()
                        if (entries.isNotEmpty()) {
                            out += WikiBlock.BilingualSection(entries.toList())
                            entries.clear()
                        }
                        flushVideos()
                        out += ctx.parseContainerBlocks(Element("div").apply { appendChild(child.clone()) })
                    }
                }
            }
        }
        flushPending()
        if (entries.isNotEmpty()) {
            out += WikiBlock.BilingualSection(entries.toList())
        }
        flushVideos()
        return out
    }
}
