package cc.thbwiki.reader.data.parser.templates.source

import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Decoupled dual-channel parser for THBWiki inline citation badges:
 * - `模板:Fact` (`.template-fact` / verified official source)
 * - `模板:NoFact` (`.template-nofact` / dubious or unverified claim)
 * - `模板:二设代表作品` (`.template-fanwork-ref` / representative fanwork reference)
 *
 * Verified against real MediaWiki API HTML (e.g. `妖怪` -> `妖怪的产生`):
 * `<sup class="noprint Template-Fact"><span title="来源">[<a href="...">铃奈庵</a>、<a href="...">口授</a>、<a href="...">茨歌仙</a>]</span></sup>`
 *
 * Preserves all single and multi-source entries with independent clickable wiki/external links
 * as well as unlinked plain-text source labels and semantic citation kinds.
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

        val joinedLabel = items.joinToString("、") { it.label }
        val kind = classifyKind(supEl, container, joinedLabel)
        val first = items.first()
        return WikiInlineSpan.SourceBadge(
            label = joinedLabel,
            targetPage = if (items.size == 1) first.targetPage else null,
            externalUrl = if (items.size == 1) first.externalUrl else null,
            isRedLink = if (items.size == 1) first.isRedLink else false,
            items = items,
            kind = kind
        )
    }

    private fun classifyKind(
        supEl: Element,
        container: Element,
        joinedLabel: String
    ): WikiInlineSpan.SourceCitationKind {
        // Pass 1: Explicit semantic contract classes on badge element
        // NOTE: Jsoup's `hasClass` is case-insensitive, so legacy `Template-Fact` (shared by Fact,
        // NoFact, and 二设代表作品) matches `template-fact`! Always check `nofact` / `fanwork-ref`
        // and Pass 2 dubious/fanwork signals before resolving to `VERIFIED`.
        if (supEl.hasClass(TemplateContract.CLASS_NOFACT) || container.hasClass(TemplateContract.CLASS_NOFACT)) {
            return WikiInlineSpan.SourceCitationKind.DUBIOUS
        }
        if (supEl.hasClass(TemplateContract.CLASS_FANWORK_REF) || container.hasClass(TemplateContract.CLASS_FANWORK_REF)) {
            return WikiInlineSpan.SourceCitationKind.FANWORK
        }

        // Pass 2a: Inspect immediately preceding source-scope span (`.bg-color-warning-30`, `title="可以参考..."`)
        val prev = supEl.previousElementSibling()
        if (prev != null) {
            if (prev.hasClass(TemplateContract.CLASS_NOFACT_SCOPE)) {
                return WikiInlineSpan.SourceCitationKind.DUBIOUS
            }
            if (prev.hasClass(TemplateContract.CLASS_FANWORK_REF_SCOPE)) {
                return WikiInlineSpan.SourceCitationKind.FANWORK
            }
            if (prev.hasClass(TemplateContract.CLASS_FACT_SCOPE)) {
                return WikiInlineSpan.SourceCitationKind.VERIFIED
            }
            val prevClasses = prev.className().lowercase()
            val prevTitle = prev.attr("title").trim()
            if ("bg-color-warning" in prevClasses || prevTitle.contains("不确定") || prevTitle.contains("争议")) {
                return WikiInlineSpan.SourceCitationKind.DUBIOUS
            }
            if (prevTitle.startsWith("可以参考") || prevTitle.contains("二设") || prevTitle.contains("代表作")) {
                return WikiInlineSpan.SourceCitationKind.FANWORK
            }
        }

        // Pass 2b: Inspect badge title & label text cues
        val titleAttr = container.attr("title").trim().ifBlank { supEl.attr("title").trim() }
        if (
            joinedLabel.contains("不确定") ||
            joinedLabel.contains("需要来源") ||
            joinedLabel.contains("来源请求") ||
            joinedLabel.contains("存疑") ||
            joinedLabel.contains("争议") ||
            titleAttr.contains("不确定") ||
            titleAttr.contains("争议")
        ) {
            return WikiInlineSpan.SourceCitationKind.DUBIOUS
        }
        if (
            titleAttr.startsWith("可以参考") ||
            titleAttr.contains("二设") ||
            titleAttr.contains("代表作")
        ) {
            return WikiInlineSpan.SourceCitationKind.FANWORK
        }

        return WikiInlineSpan.SourceCitationKind.VERIFIED
    }
}
