package cc.thbwiki.reader.data.parser.templates.disambiguation

import cc.thbwiki.reader.data.model.DisambiguationEntry
import cc.thbwiki.reader.data.model.WikiBlock
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import java.net.URLDecoder

/**
 * Decoupled parser for THBWiki's Collision / Disambiguation extension (`模板:消歧义页`).
 *
 * THBWiki's `api.php?action=parse&prop=text` only returns `.mw-parser-output` (which on
 * disambiguation pages contains only hidden `.disambig-description` divs). The actual
 * disambiguation list (including dynamically reverse-linked entries) and `.disambig-box`
 * are injected server-side into `#mw-content-text` immediately before `.mw-parser-output`.
 */
object DisambiguationParser {

    fun isDisambiguationPage(categories: List<String>, leadHtml: String): Boolean {
        if (categories.any { it.contains("消歧义") }) return true
        return leadHtml.contains("disambig-description")
    }

    fun parseRenderedHtml(fullPageHtml: String): WikiBlock.DisambiguationPage? {
        if (fullPageHtml.isBlank()) return null
        val doc = Jsoup.parse(fullPageHtml)
        val contentRoot = doc.selectFirst("#mw-content-text") ?: doc.body()

        val leadPromptBuilder = StringBuilder()
        val entries = mutableListOf<DisambiguationEntry>()
        var noticeTitle = ""
        var noticeBody = ""

        for (node in contentRoot.childNodes()) {
            if (node is Element && node.hasClass("mw-parser-output")) {
                break
            }
            when (node) {
                is TextNode -> {
                    val t = node.text().trim()
                    if (t.isNotBlank()) {
                        if (leadPromptBuilder.isNotEmpty()) leadPromptBuilder.append(' ')
                        leadPromptBuilder.append(t)
                    }
                }
                is Element -> {
                    when {
                        node.tagName().equals("ul", ignoreCase = true) ||
                            node.tagName().equals("ol", ignoreCase = true) -> {
                            node.select("> li").forEach { li ->
                                parseDisambigListItem(li)?.let { entries += it }
                            }
                        }
                        node.hasClass("disambig-box") -> {
                            val textEl = node.selectFirst(".disambig-box-text") ?: node
                            noticeTitle = textEl.selectFirst("b, strong")?.text()?.trim().orEmpty()
                            val rawHtml = textEl.html()
                                .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                            noticeBody = Jsoup.parseBodyFragment(rawHtml).text()
                                .replace(Regex("\\s*\n\\s*"), "\n")
                                .trim()
                        }
                        node.tagName().equals("p", ignoreCase = true) -> {
                            val t = node.text().trim()
                            if (t.isNotBlank() && leadPromptBuilder.isEmpty()) {
                                leadPromptBuilder.append(t)
                            }
                        }
                    }
                }
            }
        }

        if (entries.isEmpty()) return null

        val summaryHint = contentRoot.select(".disambig-description")
            .map { it.text().trim() }
            .firstOrNull { text ->
                text.isNotBlank() && !text.endsWith("消歧义页面") && !text.endsWith("消歧义页")
            }
            ?.substringAfter(" - ", missingDelimiterValue = "")
            ?.trim()
            .orEmpty()

        return WikiBlock.DisambiguationPage(
            leadPrompt = leadPromptBuilder.toString().trim(),
            entries = entries,
            noticeTitle = noticeTitle,
            noticeBody = noticeBody,
            summaryHint = summaryHint
        )
    }

    private fun parseDisambigListItem(li: Element): DisambiguationEntry? {
        val anchor = li.selectFirst("a[href]") ?: return null
        val displayTitle = anchor.text().trim()
        if (displayTitle.isBlank()) return null

        val targetPage = extractWikiTarget(anchor) ?: displayTitle
        val isRedLink = anchor.hasClass("new") || anchor.attr("href").contains("redlink=1")

        // Extract description faithfully from everything after the primary link
        val fullText = li.text().trim()
        val rawDesc = if (fullText.startsWith(displayTitle)) {
            fullText.removePrefix(displayTitle)
        } else {
            val idx = fullText.indexOf(displayTitle)
            if (idx >= 0) fullText.substring(idx + displayTitle.length) else ""
        }
        val cleanDesc = rawDesc
            .trimStart(' ', '\u00A0', '\u3000', '-', '–', '—', ':', '：')
            .trim()

        return DisambiguationEntry(
            title = displayTitle,
            targetPage = targetPage,
            description = cleanDesc,
            isRedLink = isRedLink
        )
    }

    private fun extractWikiTarget(anchor: Element): String? {
        val attrTitle = anchor.attr("title").trim()
        val href = anchor.attr("href").trim()
        if (href.startsWith("/") && !href.startsWith("//") && !href.startsWith("/index.php")) {
            val rawPath = href.removePrefix("/").substringBefore("#").substringBefore("?")
            if (rawPath.isNotBlank()) {
                return runCatching { URLDecoder.decode(rawPath, "UTF-8").replace('_', ' ') }
                    .getOrDefault(rawPath.replace('_', ' '))
            }
        }
        if (href.contains("title=")) {
            val raw = href.substringAfter("title=").substringBefore("&").substringBefore("#")
            if (raw.isNotBlank()) {
                return runCatching { URLDecoder.decode(raw, "UTF-8").replace('_', ' ') }
                    .getOrDefault(raw.replace('_', ' '))
            }
        }
        return attrTitle.removeSuffix("（页面不存在）").ifBlank { null }
    }
}
