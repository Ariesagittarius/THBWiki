package cc.thbwiki.reader.data.parser.templates.workcard

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled parser for THBWiki circle work list cards (`<div class="simple_work">`).
 */
object WorkCardParser {

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock.WorkCard? {
        val coverImg = el.selectFirst(".simple_work-cover img")
        val coverUrl = coverImg?.let { ctx.extractBestImageUrl(it) }
        val titleEl = el.selectFirst(".simple_work-title")
        val titleLink = titleEl?.selectFirst("a")
        val titleText = (titleLink ?: titleEl)?.text()?.trim().orEmpty()
        val isRed = titleLink?.hasClass("new") == true
        val target = titleLink?.let { a ->
            val attrTitle = a.attr("title").removeSuffix("（页面不存在）").trim()
            when {
                attrTitle.isNotBlank() -> attrTitle
                else -> ctx.extractWikiTarget(a) ?: titleText.ifBlank { null }
            }
        }
        val propsRoot = el.selectFirst(".simple_work-props")
        val propLines = mutableListOf<List<WikiInlineSpan>>()
        if (propsRoot != null) {
            val subDivs = propsRoot.children()
            if (subDivs.isNotEmpty()) {
                subDivs.forEach { lineEl ->
                    val spans = ctx.parseInlineNodes(lineEl.childNodes())
                    if (spans.isNotEmpty()) propLines += spans
                }
            } else {
                val spans = ctx.parseInlineNodes(propsRoot.childNodes())
                if (spans.isNotEmpty()) propLines += spans
            }
        }
        if (titleText.isBlank() && coverUrl == null) return null
        return WikiBlock.WorkCard(
            title = titleText.ifBlank { coverImg?.attr("alt").orEmpty() },
            targetPage = target,
            isRedLink = isRed,
            coverUrl = coverUrl,
            propLines = propLines
        )
    }
}
