package cc.thbwiki.reader.data.parser.templates.omikuji

import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Decoupled parser for THBWiki `模板:幻存神签展示` (`.omikuji-container`).
 *
 * Verified against live THBWiki MediaWiki API HTML (`八云紫` -> `东方幻存神签`):
 * - `.omikuji-pic` (`.pic-content img` + `.pic-actor`)
 * - `.omikuji-paper` -> `.omikuji-content`:
 *   - `.omikuji-head` (`.omikuji-no`, `.omikuji-status` / `.status-sp`)
 *   - `.omikuji-intro` (称号, 角色名 including `<a class="mw-selflink">`, 能力)
 *   - `.omikuji-remark` (vertical-rl shrine verse separated by `<br>`)
 *   - `.omikuji-note` (1..N fortune note groups separated by crimson dividers)
 * - `.omikuji-comment` (`.tt-zhh`/`.tt-jah` commentary header + `.tt-zh`/`.tt-ja` paragraphs)
 */
object OmikujiParser {

    fun parse(container: Element, ctx: TemplateParseContext): WikiBlock.Omikuji? {
        // 1. Illustration & Artist (.omikuji-pic)
        val picEl = container.selectFirst(".omikuji-pic")
        val imgEl = picEl?.selectFirst(".pic-content img") ?: picEl?.selectFirst("img")
        val image = imgEl?.let { img ->
            val src = ctx.extractBestImageUrl(img) ?: return@let null
            GalleryImage(
                thumbnailUrl = src,
                fullUrl = ctx.deriveFullImageUrl(src),
                caption = img.attr("alt").trim()
            )
        }
        val artistSpans = picEl?.selectFirst(".pic-actor")?.let { actor ->
            ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(actor.childNodes()))
        }.orEmpty()

        // 2. Paper header (.omikuji-head)
        val paperEl = container.selectFirst(".omikuji-paper")
        val noText = paperEl?.selectFirst(".omikuji-no")?.text()
            ?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val statusEl = paperEl?.selectFirst(".omikuji-status")
        val statusText = statusEl?.text()?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val isSpecialStatus = statusEl?.hasClass("status-sp") == true

        // 3. Character nameplate (.omikuji-intro)
        var characterTitle = ""
        var characterName = ""
        var characterTargetPage: String? = null
        var characterAbility = ""

        val introEl = paperEl?.selectFirst(".omikuji-intro")
        if (introEl != null) {
            val introItems = mutableListOf<Pair<String, String?>>()
            for (child in introEl.children()) {
                val text = child.text().replace(Regex("\\s+"), " ").trim()
                if (text.isBlank()) continue
                val href = if (child.tagName().equals("a", true)) {
                    child.attr("href").trim()
                } else {
                    child.selectFirst("a[href]")?.attr("href")?.trim().orEmpty()
                }
                val targetPage = extractWikiTargetPage(href)
                introItems += text to targetPage
            }
            when (introItems.size) {
                1 -> {
                    characterName = introItems[0].first
                    characterTargetPage = introItems[0].second
                }
                2 -> {
                    characterTitle = introItems[0].first
                    characterName = introItems[1].first
                    characterTargetPage = introItems[1].second
                }
                else -> if (introItems.size >= 3) {
                    characterTitle = introItems[0].first
                    characterName = introItems[1].first
                    characterTargetPage = introItems[1].second
                    characterAbility = introItems.drop(2).joinToString(" / ") { it.first }
                }
            }
        }

        // 4. Vertical shrine verse (.omikuji-remark)
        val remarkLines = paperEl?.selectFirst(".omikuji-remark")?.let { extractLines(it) }.orEmpty()

        // 5. Fortune note groups (.omikuji-note)
        val noteGroups = paperEl?.select(".omikuji-note")?.mapNotNull { noteEl ->
            val items = extractNoteItems(noteEl, ctx)
            items.takeIf { it.isNotEmpty() }
        }.orEmpty()

        // 6. Commentary card (.omikuji-comment)
        var commentHeaderSpans: List<WikiInlineSpan> = emptyList()
        val commentParagraphs = mutableListOf<List<WikiInlineSpan>>()
        val commentEl = container.selectFirst(".omikuji-comment")
        if (commentEl != null) {
            val children = commentEl.children()
            for (child in children) {
                val isHeader = child.hasClass("tt-zhh") || child.hasClass("tt-jah")
                val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(child.childNodes()))
                if (spans.isEmpty()) continue
                if (isHeader && commentHeaderSpans.isEmpty()) {
                    commentHeaderSpans = spans
                } else {
                    commentParagraphs += spans
                }
            }
            if (commentHeaderSpans.isEmpty() && commentParagraphs.isEmpty()) {
                val fallback = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(commentEl.childNodes()))
                if (fallback.isNotEmpty()) commentParagraphs += fallback
            }
        }

        val hasAnyContent = image != null || noText.isNotBlank() || statusText.isNotBlank() ||
            characterName.isNotBlank() || remarkLines.isNotEmpty() || noteGroups.isNotEmpty() ||
            commentParagraphs.isNotEmpty()
        if (!hasAnyContent) return null

        return WikiBlock.Omikuji(
            image = image,
            artistSpans = artistSpans,
            numberText = noText,
            statusText = statusText,
            isSpecialStatus = isSpecialStatus,
            characterTitle = characterTitle,
            characterName = characterName,
            characterTargetPage = characterTargetPage,
            characterAbility = characterAbility,
            remarkLines = remarkLines,
            noteGroups = noteGroups,
            commentHeaderSpans = commentHeaderSpans,
            commentParagraphs = commentParagraphs
        )
    }

    private fun extractNoteItems(noteEl: Element, ctx: TemplateParseContext): List<List<WikiInlineSpan>> {
        val out = mutableListOf<List<WikiInlineSpan>>()
        val directChildren = noteEl.children()
        if (directChildren.isNotEmpty()) {
            for (child in directChildren) {
                val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(child.childNodes()))
                if (spans.isNotEmpty()) out += spans
            }
        }
        if (out.isEmpty()) {
            val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(noteEl.childNodes()))
            if (spans.isNotEmpty()) out += spans
        }
        return out
    }

    private fun extractLines(el: Element): List<String> {
        val sb = StringBuilder()
        fun walk(node: Node) {
            when (node) {
                is TextNode -> sb.append(node.wholeText)
                is Element -> {
                    val tag = node.tagName().lowercase()
                    if (tag == "br") {
                        sb.append('\n')
                    } else if (tag == "p" || tag == "div") {
                        if (sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
                        node.childNodes().forEach(::walk)
                        if (sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
                    } else {
                        node.childNodes().forEach(::walk)
                    }
                }
            }
        }
        walk(el)
        return sb.toString()
            .lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }
    }

    private fun extractWikiTargetPage(href: String): String? {
        if (href.isBlank() || href.startsWith("#") || href.startsWith("http")) return null
        val path = href.substringBefore('#').substringBefore('?')
        val cleaned = when {
            path.startsWith("/wiki/") -> path.removePrefix("/wiki/")
            path.startsWith("/") -> path.removePrefix("/")
            else -> return null
        }
        return runCatching { java.net.URLDecoder.decode(cleaned, "UTF-8") }
            .getOrDefault(cleaned)
            .replace('_', ' ')
            .trim()
            .takeIf { it.isNotBlank() }
    }
}
