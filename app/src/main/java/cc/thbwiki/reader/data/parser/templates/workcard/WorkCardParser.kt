package cc.thbwiki.reader.data.parser.templates.workcard

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import cc.thbwiki.reader.data.settings.ThbContentRatingHtmlPreprocessor
import org.jsoup.nodes.Element

/**
 * Decoupled parser for THBWiki work cards:
 * - `模板:简单作品信息` (`<div class="simple_work">`)
 * - `模板:详细作品信息` (`<div class="detail_work">`)
 * - Pass 1 contract `.template-work-card` / `[data-thb-block="work-card"]`
 */
object WorkCardParser {

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock.WorkCard? {
        val coverImg = el.selectFirst(".simple_work-cover img, .detail_work-cover img")
            ?: el.selectFirst("img")
        val coverUrl = coverImg?.let { ctx.extractBestImageUrl(it) }
        val titleEl = el.selectFirst(".simple_work-title, .detail_work-title, .detail_work-header")
        val titleLink = titleEl?.selectFirst("a[href]") ?: titleEl?.selectFirst("a")
        val titleText = (titleLink ?: titleEl)?.text()?.trim().orEmpty()
        val isRed = titleLink?.hasClass("new") == true
        val target = titleLink?.let { a ->
            val extracted = ctx.extractWikiTarget(a)
            val attrTitle = a.attr("title").removeSuffix("（页面不存在）").trim()
            when {
                !extracted.isNullOrBlank() -> extracted
                attrTitle.isNotBlank() -> attrTitle
                else -> titleText.ifBlank { null }
            }
        }

        val propLines = mutableListOf<List<WikiInlineSpan>>()
        val propsRoot = el.selectFirst(".simple_work-props, .detail_work-props")
        if (propsRoot != null) {
            val subDivs = propsRoot.children()
            if (subDivs.isNotEmpty()) {
                subDivs.forEach { lineEl ->
                    val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(lineEl.childNodes()))
                    if (spans.isNotEmpty()) propLines += spans
                }
            } else {
                val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(propsRoot.childNodes()))
                if (spans.isNotEmpty()) propLines += spans
            }
        }

        // Preserve optional detailed summary / footer sections from `模板:详细作品信息` (`.detail_work`)
        el.select(".detail_work-desc, .detail_work-body, .detail_work-footer").forEach { extraEl ->
            val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(extraEl.childNodes()))
            if (spans.isNotEmpty()) propLines += spans
        }

        if (titleText.isBlank() && coverUrl == null) return null
        val coverRating = ThbContentRatingHtmlPreprocessor.extractContentRating(coverImg)
            .takeIf { it.isRestricted }
            ?: ThbContentRatingHtmlPreprocessor.extractContentRating(el)
                .takeIf { it.isRestricted }
            ?: ThbContentRatingHtmlPreprocessor.extractRatingFromText(propsRoot?.text())
        return WikiBlock.WorkCard(
            title = titleText.ifBlank { coverImg?.attr("alt").orEmpty() },
            targetPage = target,
            isRedLink = isRed,
            coverUrl = coverUrl,
            coverContentRating = coverRating,
            propLines = propLines
        )
    }
}
