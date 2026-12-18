package cc.thbwiki.reader.data.parser.templates.source

import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Decoupled parser for THBWiki `<sup class="noprint Template-Fact">` inline source citation badges.
 *
 * Verified against real MediaWiki API HTML (e.g. `妖怪` -> `妖怪的产生`):
 * `<sup class="noprint Template-Fact"><span title="来源">[<a href="...">铃奈庵</a>、<a href="...">口授</a>、<a href="...">茨歌仙</a>]</span></sup>`
 *
 * Preserves all single and multi-source entries with independent clickable wiki/external links
 * as well as unlinked plain-text source labels.
 */
object SourceCitationParser {

    private val separatorRegex = Regex("[、,，;；/]+")

    fun parse(supEl: Element, ctx: TemplateParseContext): WikiInlineSpan.SourceBadge? {
        val container = supEl.selectFirst("> span") ?: supEl
        val items = mutableListOf<WikiInlineSpan.SourceCitationItem>()

        fun collect(nodes: List<Node>) {
            for (node in nodes) {
                when (node) {
                    is TextNode -> {
                        val cleaned = node.wholeText
                            .replace("[", "")
                            .replace("]", "")
                            .trim()
                        if (cleaned.isNotEmpty()) {
                            cleaned.split(separatorRegex)
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                                .forEach { part ->
                                    items += WikiInlineSpan.SourceCitationItem(label = part)
                                }
                        }
                    }
                    is Element -> {
                        if (node.tagName().equals("a", ignoreCase = true) && node.hasAttr("href")) {
                            val label = node.text()
                                .trim()
                                .removePrefix("[")
                                .removeSuffix("]")
                                .trim()
                            if (label.isNotEmpty()) {
                                val target = ctx.extractWikiTarget(node)
                                val href = node.attr("href").trim()
                                val extUrl = if (
                                    target == null &&
                                    (href.startsWith("http://") || href.startsWith("https://"))
                                ) href else null
                                items += WikiInlineSpan.SourceCitationItem(
                                    label = label,
                                    targetPage = target,
                                    externalUrl = extUrl,
                                    isRedLink = node.hasClass("new")
                                )
                            }
                        } else {
                            collect(node.childNodes())
                        }
                    }
                }
            }
        }

        collect(container.childNodes())

        if (items.isEmpty()) {
            val fallback = supEl.text()
                .trim()
                .removePrefix("[")
                .removeSuffix("]")
                .trim()
            if (fallback.isBlank()) return null
            items += WikiInlineSpan.SourceCitationItem(label = fallback)
        }

        val first = items.first()
        return WikiInlineSpan.SourceBadge(
            label = items.joinToString("、") { it.label },
            targetPage = if (items.size == 1) first.targetPage else null,
            externalUrl = if (items.size == 1) first.externalUrl else null,
            isRedLink = if (items.size == 1) first.isRedLink else false,
            items = items
        )
    }
}
