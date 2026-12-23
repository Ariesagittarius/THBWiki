package cc.thbwiki.reader.data.parser.templates.musicroom

import cc.thbwiki.reader.data.model.MusicRoomTrack
import cc.thbwiki.reader.data.model.NavboxGroup
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import cc.thbwiki.reader.data.parser.templates.TemplateParserRegistry
import cc.thbwiki.reader.data.parser.templates.navbox.NavboxParser
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Decoupled parser for unexpanded THBWiki MusicRoom DSL sections
 * (`category` / `titleJA=` / `titleZH=` / `composer=` / `mp3=` / `source=` / `ja` / `zh`).
 */
object MusicRoomDslParser {

    fun matches(root: Element): Boolean {
        val raw = root.text()
        if (!raw.contains("titleJA") && !raw.contains("titleZH")) return false
        return Regex("""(?m)^\s*title(?:JA|ZH)\s*=""").containsMatchIn(root.wholeText()) ||
            (raw.contains("titleJA") && (raw.contains("composer") || raw.contains("mp3") || raw.contains("category")))
    }

    fun parse(
        root: Element,
        navboxesOut: MutableList<NavboxGroup>,
        ctx: TemplateParseContext
    ): List<WikiBlock> {
        val out = mutableListOf<WikiBlock>()
        val tracks = mutableListOf<MusicRoomTrack>()

        var activeField = ""
        var hasTrack = false
        val catSpans = mutableListOf<WikiInlineSpan>()
        val catText = StringBuilder()
        val titleJa = StringBuilder()
        val titleZh = StringBuilder()
        var titleZhPage: String? = null
        var titleZhIsRed = false
        val composer = StringBuilder()
        var audioUrl: String? = null
        var audioFileName = ""
        val sourceLabel = StringBuilder()
        val titleFootnotes = mutableListOf<WikiInlineSpan.FootnoteRef>()
        val sourceFootnotes = mutableListOf<WikiInlineSpan.FootnoteRef>()
        val commentJa = StringBuilder()
        val commentZh = StringBuilder()

        fun flushTrack() {
            if (!hasTrack) return
            val cleanedJa = ctx.cleanMusicRoomComment(commentJa.toString())
            val cleanedZh = ctx.cleanMusicRoomComment(commentZh.toString())
            val cleanedCat = catText.toString().replace(Regex("\\s+"), " ").trim()
            val cleanedTitleJa = titleJa.toString().trim()
            val cleanedTitleZh = titleZh.toString().trim()
            val cleanedComposer = composer.toString().trim()
            val cleanedSource = sourceLabel.toString().replace(Regex("\\s+"), " ").trim()
            if (cleanedTitleJa.isNotBlank() || cleanedTitleZh.isNotBlank() || !audioUrl.isNullOrBlank()) {
                tracks += MusicRoomTrack(
                    trackNumber = tracks.size + 1,
                    categorySpans = ctx.trimLeadingTrailingBlankLines(catSpans.toList()),
                    categoryText = cleanedCat,
                    titleJa = cleanedTitleJa,
                    titleZh = cleanedTitleZh,
                    titleZhPage = titleZhPage,
                    titleZhIsRed = titleZhIsRed,
                    composer = cleanedComposer,
                    audioUrl = audioUrl,
                    audioFileName = audioFileName,
                    sourceLabel = cleanedSource,
                    titleFootnotes = titleFootnotes.distinctBy { it.footnoteId },
                    sourceFootnotes = sourceFootnotes.distinctBy { it.footnoteId },
                    commentJa = cleanedJa,
                    commentZh = cleanedZh
                )
            }
            hasTrack = false
            activeField = ""
            catSpans.clear()
            catText.setLength(0)
            titleJa.setLength(0)
            titleZh.setLength(0)
            titleZhPage = null
            titleZhIsRed = false
            composer.setLength(0)
            audioUrl = null
            audioFileName = ""
            sourceLabel.setLength(0)
            titleFootnotes.clear()
            sourceFootnotes.clear()
            commentJa.setLength(0)
            commentZh.setLength(0)
        }

        fun appendLineToActive(rawLine: String, isFirstSegmentOnLine: Boolean) {
            val trimmed = rawLine.trim()
            if (isFirstSegmentOnLine) {
                when {
                    trimmed.equals("category", ignoreCase = true) -> {
                        flushTrack()
                        hasTrack = true
                        activeField = "category"
                        return
                    }
                    trimmed.startsWith("titleJA", ignoreCase = true) && trimmed.contains('=') -> {
                        if (!hasTrack) hasTrack = true
                        activeField = "titleJA"
                        val v = trimmed.substringAfter('=').trim()
                        if (v.isNotEmpty()) titleJa.append(v)
                        return
                    }
                    trimmed.startsWith("titleZH", ignoreCase = true) && trimmed.contains('=') -> {
                        if (!hasTrack) hasTrack = true
                        activeField = "titleZH"
                        val v = trimmed.substringAfter('=').trim()
                        if (v.isNotEmpty()) titleZh.append(v)
                        return
                    }
                    trimmed.startsWith("composer", ignoreCase = true) && trimmed.contains('=') -> {
                        if (!hasTrack) hasTrack = true
                        activeField = "composer"
                        val v = trimmed.substringAfter('=').trim()
                        if (v.isNotEmpty()) composer.append(v)
                        return
                    }
                    trimmed.startsWith("mp3", ignoreCase = true) && trimmed.contains('=') -> {
                        if (!hasTrack) hasTrack = true
                        activeField = "mp3"
                        val v = trimmed.substringAfter('=').trim()
                        if (v.isNotEmpty() && audioFileName.isBlank()) audioFileName = v
                        return
                    }
                    trimmed.startsWith("source", ignoreCase = true) && trimmed.contains('=') -> {
                        if (!hasTrack) hasTrack = true
                        activeField = "source"
                        val v = trimmed.substringAfter('=').trim()
                        if (v.isNotEmpty()) {
                            if (sourceLabel.isNotEmpty()) sourceLabel.append(' ')
                            sourceLabel.append(v)
                        }
                        return
                    }
                    trimmed.equals("ja", ignoreCase = true) -> {
                        activeField = "ja"
                        return
                    }
                    trimmed.equals("zh", ignoreCase = true) -> {
                        activeField = "zh"
                        return
                    }
                }
            }

            when (activeField) {
                "category" -> {
                    if (trimmed.isNotEmpty()) {
                        if (catSpans.isNotEmpty()) {
                            catSpans += WikiInlineSpan.Text(" · ")
                            catText.append(" · ")
                        }
                        catSpans += WikiInlineSpan.Text(trimmed)
                        catText.append(trimmed)
                    }
                }
                "titleJA" -> if (trimmed.isNotEmpty()) {
                    if (titleJa.isNotEmpty()) titleJa.append(' ')
                    titleJa.append(trimmed)
                }
                "titleZH" -> if (trimmed.isNotEmpty()) {
                    if (titleZh.isNotEmpty()) titleZh.append(' ')
                    titleZh.append(trimmed)
                }
                "composer" -> if (trimmed.isNotEmpty()) {
                    if (composer.isNotEmpty()) composer.append(' ')
                    composer.append(trimmed)
                }
                "source" -> if (trimmed.isNotEmpty()) {
                    if (sourceLabel.isNotEmpty()) sourceLabel.append(' ')
                    sourceLabel.append(trimmed)
                }
                "ja" -> {
                    if (commentJa.isNotEmpty() && isFirstSegmentOnLine) commentJa.append('\n')
                    commentJa.append(rawLine)
                }
                "zh" -> {
                    if (commentZh.isNotEmpty() && isFirstSegmentOnLine) commentZh.append('\n')
                    commentZh.append(rawLine)
                }
            }
        }

        fun consumeMusicRoomNodes(nodes: List<Node>) {
            var atLineStart = true
            for (node in nodes) {
                when (node) {
                    is TextNode -> {
                        val parts = node.wholeText.split('\n')
                        parts.forEachIndexed { idx, part ->
                            if (idx > 0) atLineStart = true
                            if (part.isNotEmpty() || idx > 0) {
                                appendLineToActive(part, atLineStart)
                                if (part.trim().isNotEmpty()) atLineStart = false
                            }
                        }
                    }
                    is Element -> {
                        val elTag = node.tagName().lowercase()
                        when (elTag) {
                            "br" -> {
                                if (activeField == "ja" && commentJa.isNotEmpty()) commentJa.append('\n')
                                if (activeField == "zh" && commentZh.isNotEmpty()) commentZh.append('\n')
                                atLineStart = true
                            }
                            "audio" -> {
                                val src = node.attr("src").trim().ifBlank {
                                    node.selectFirst("source")?.attr("src")?.trim().orEmpty()
                                }
                                if (src.isNotBlank()) {
                                    val normalized = ctx.normalizeUrl(src).ifBlank { null }
                                    audioUrl = normalized
                                    if (audioFileName.isBlank() && normalized != null) {
                                        audioFileName = normalized.substringAfterLast('/').substringBefore('?')
                                    }
                                }
                                atLineStart = false
                            }
                            "sup" -> {
                                if (node.hasClass("reference")) {
                                    val a = node.selectFirst("a[href]")
                                    val href = a?.attr("href").orEmpty().removePrefix("#")
                                    val label = node.text().trim().removePrefix("[").removeSuffix("]")
                                    if (href.isNotBlank() && label.isNotBlank()) {
                                        val ref = WikiInlineSpan.FootnoteRef(label = label, footnoteId = href)
                                        when (activeField) {
                                            "category" -> catSpans += ref
                                            "titleJA", "titleZH" -> titleFootnotes += ref
                                            "source" -> sourceFootnotes += ref
                                            "ja" -> commentJa.append("[$label]")
                                            "zh" -> commentZh.append("[$label]")
                                            else -> titleFootnotes += ref
                                        }
                                    }
                                } else {
                                    consumeMusicRoomNodes(node.childNodes())
                                }
                                atLineStart = false
                            }
                            "a" -> {
                                val linkText = node.text().trim()
                                val href = node.attr("href").trim()
                                val target = ctx.extractWikiTarget(node)
                                val isRed = node.hasClass("new") || href.contains("redlink=1")
                                when (activeField) {
                                    "category" -> {
                                        if (linkText.isNotEmpty()) {
                                            if (catSpans.isNotEmpty() && atLineStart) {
                                                catSpans += WikiInlineSpan.Text(" · ")
                                                catText.append(" · ")
                                            }
                                            if (target != null) {
                                                catSpans += WikiInlineSpan.Link(
                                                    text = linkText,
                                                    targetPage = target,
                                                    isExternal = false,
                                                    isRedLink = isRed
                                                )
                                            } else {
                                                catSpans += WikiInlineSpan.Text(linkText)
                                            }
                                            catText.append(linkText)
                                        }
                                    }
                                    "titleZH" -> {
                                        if (linkText.isNotEmpty()) {
                                            if (titleZh.isNotEmpty()) titleZh.append(' ')
                                            titleZh.append(linkText)
                                            if (target != null && titleZhPage == null) {
                                                titleZhPage = target
                                                titleZhIsRed = isRed
                                            }
                                        }
                                    }
                                    "mp3" -> if (linkText.isNotEmpty()) audioFileName = linkText
                                    "composer" -> if (linkText.isNotEmpty()) {
                                        if (composer.isNotEmpty()) composer.append(' ')
                                        composer.append(linkText)
                                    }
                                    "source" -> if (linkText.isNotEmpty()) {
                                        if (sourceLabel.isNotEmpty()) sourceLabel.append(' ')
                                        sourceLabel.append(linkText)
                                    }
                                    "ja" -> commentJa.append(linkText)
                                    "zh" -> commentZh.append(linkText)
                                }
                                atLineStart = false
                            }
                            else -> {
                                val nestedAudio = node.selectFirst("audio[src], audio source[src]")
                                if (nestedAudio != null) {
                                    val src = nestedAudio.attr("src").trim()
                                    if (src.isNotBlank()) {
                                        val normalized = ctx.normalizeUrl(src).ifBlank { null }
                                        audioUrl = normalized
                                        if (audioFileName.isBlank() && normalized != null) {
                                            audioFileName = normalized.substringAfterLast('/').substringBefore('?')
                                        }
                                    }
                                } else {
                                    consumeMusicRoomNodes(node.childNodes())
                                }
                            }
                        }
                    }
                }
            }
        }

        for (child in root.children()) {
            val tag = child.tagName().lowercase()
            when {
                tag in setOf("h1", "h2", "h3", "h4", "h5", "h6") ||
                    (tag == "div" && child.hasClass("mw-heading") && child.selectFirst("> h1, > h2, > h3, > h4, > h5, > h6") != null) -> {
                    flushTrack()
                    if (tracks.isNotEmpty()) {
                        out += WikiBlock.MusicRoomSection(tracks.toList())
                        tracks.clear()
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
                    flushTrack()
                    if (tracks.isNotEmpty()) {
                        out += WikiBlock.MusicRoomSection(tracks.toList())
                        tracks.clear()
                    }
                    NavboxParser.parse(child, ctx)?.let { g ->
                        navboxesOut += g
                        out += WikiBlock.NavboxCard(g)
                    }
                }
                tag == "table" && child.hasClass("tt-type-musicroom") -> {
                    flushTrack()
                    if (tracks.isNotEmpty()) {
                        out += WikiBlock.MusicRoomSection(tracks.toList())
                        tracks.clear()
                    }
                    val trs = child.select("> tbody > tr, > tr")
                    (TemplateParserRegistry.dispatchTable(child, trs, ctx) as? WikiBlock.MusicRoomSection)?.let { out += it }
                }
                tag == "pre" && hasTrack -> {
                    val rawPre = child.wholeText().replace("\r\n", "\n").trim('\n')
                    if (rawPre.isNotBlank()) {
                        when (activeField) {
                            "zh" -> {
                                if (commentZh.isNotEmpty()) commentZh.append('\n')
                                commentZh.append(rawPre)
                            }
                            "source" -> {
                                if (sourceLabel.isNotEmpty()) sourceLabel.append(' ')
                                sourceLabel.append(rawPre.trim())
                            }
                            else -> {
                                if (commentJa.isNotEmpty()) commentJa.append('\n')
                                commentJa.append(rawPre)
                            }
                        }
                    }
                }
                tag == "p" && (
                    hasTrack ||
                        Regex("""(?m)^\s*(?:category|titleJA\s*=|titleZH\s*=)""", RegexOption.IGNORE_CASE)
                            .containsMatchIn(child.wholeText())
                    ) -> {
                    consumeMusicRoomNodes(child.childNodes())
                }
                else -> {
                    flushTrack()
                    if (tracks.isNotEmpty()) {
                        out += WikiBlock.MusicRoomSection(tracks.toList())
                        tracks.clear()
                    }
                    out += ctx.parseContainerBlocks(Element("div").apply { appendChild(child.clone()) })
                }
            }
        }
        flushTrack()
        if (tracks.isNotEmpty()) {
            out += WikiBlock.MusicRoomSection(tracks.toList())
        }
        return out
    }
}
