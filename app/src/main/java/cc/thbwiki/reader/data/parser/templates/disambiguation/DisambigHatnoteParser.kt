package cc.thbwiki.reader.data.parser.templates.disambiguation

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled dual-channel parser for top-of-article hatnotes:
 * - `模板:消歧义` (`<div class="disambig-box">`)
 * - `模板:Rellink` / `模板:Main` / `模板:Catmain` (`.rellink`, `.hatnote`,
 *   `.template-hatnote`, `.template-catmain`)
 */
object DisambigHatnoteParser {

    fun matches(el: Element): Boolean =
        el.hasClass("disambig-box") ||
            el.hasClass("rellink") ||
            el.hasClass("hatnote") ||
            TemplateContract.hasAnyClass(el, TemplateContract.CLASS_HATNOTE, TemplateContract.CLASS_CATMAIN) ||
            TemplateContract.blockType(el) == "hatnote"

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock.DisambigHatnote? {
        val isDisambigBox = el.hasClass("disambig-box")
        val textBox = if (isDisambigBox) {
            el.selectFirst(".disambig-box-text") ?: el
        } else {
            el.selectFirst("> dd") ?: el
        }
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

        val plainLead = textBox.text().trim()
        val badgeLabel = when {
            isDisambigBox -> "消歧义导向"
            el.hasClass(TemplateContract.CLASS_CATMAIN) -> "主条目"
            plainLead.contains("主条目") || plainLead.contains("主要条目") -> "主条目"
            plainLead.contains("消歧义") -> "消歧义导向"
            else -> "延伸参见"
        }

        return WikiBlock.DisambigHatnote(
            leadSpans = leadSpans,
            detailBlocks = detailBlocks,
            badgeLabel = badgeLabel
        )
    }
}
