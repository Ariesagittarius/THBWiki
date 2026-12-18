package cc.thbwiki.reader.data.parser.templates.disambiguation

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled parser for top-of-article `模板:消歧义` hatnote boxes (`<div class="disambig-box">`),
 * distinct from full Collision disambiguation pages.
 */
object DisambigHatnoteParser {

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock.DisambigHatnote? {
        val textBox = el.selectFirst(".disambig-box-text") ?: el
        val captionEl = textBox.selectFirst(".mw-collapsible-caption")
        val contentEl = textBox.selectFirst(".mw-collapsible-content")

        val leadSpans = if (captionEl != null) {
            ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(captionEl.childNodes()))
        } else {
            val clone = textBox.clone()
            clone.select(".mw-collapsible-content").remove()
            ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(clone.childNodes()))
        }

        val detailBlocks = contentEl?.let { ctx.parseContainerBlocks(it) }.orEmpty()
        if (leadSpans.isEmpty() && detailBlocks.isEmpty()) return null

        return WikiBlock.DisambigHatnote(
            leadSpans = leadSpans,
            detailBlocks = detailBlocks
        )
    }
}
