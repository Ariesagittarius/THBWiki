package cc.thbwiki.reader.data.parser.templates.neta

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled parser for THBWiki `模板:捏他列表` cards (`.neta-card` / `.template-neta-card`).
 *
 * Maps cleanly onto the existing expanded [WikiBlock.Collapsible] card primitive
 * so long neta pages with dozens of cards remain scannable, searchable,
 * and individually collapsible while preserving warning notices, rich content blocks, and footers.
 */
object NetaCardParser {

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock? {
        val titleEl = el.selectFirst("> .neta-title, .neta-title")
        val warningEl = el.selectFirst("> .neta-warning, .neta-warning")
        val contentEl = el.selectFirst("> .neta-content, .neta-content")
        val footerEl = el.selectFirst("> .neta-footer, .neta-footer")

        val titleSpans = titleEl?.let {
            ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(it.childNodes()))
        }.orEmpty()
        val titlePlain = titleEl?.text()?.trim().orEmpty().ifBlank { "捏他条目" }

        val innerBlocks = mutableListOf<WikiBlock>()

        if (warningEl != null) {
            val warnSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(warningEl.childNodes()))
            val warnText = warningEl.text().trim()
            if (warnSpans.isNotEmpty() || warnText.isNotBlank()) {
                innerBlocks += WikiBlock.Callout(
                    title = "剧透 / 注意提示",
                    text = warnText,
                    spans = warnSpans,
                    tone = "warning"
                )
            }
        }

        if (contentEl != null) {
            val parsedBlocks = ctx.parseContainerBlocks(contentEl)
            if (parsedBlocks.isNotEmpty()) {
                innerBlocks += parsedBlocks
            } else {
                val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(contentEl.childNodes()))
                if (spans.isNotEmpty()) {
                    innerBlocks += WikiBlock.Paragraph(spans)
                }
            }
        } else {
            val clone = el.clone()
            clone.select(".neta-title, .neta-warning, .neta-footer").remove()
            val fallbackBlocks = ctx.parseContainerBlocks(clone)
            if (fallbackBlocks.isNotEmpty()) {
                innerBlocks += fallbackBlocks
            } else {
                val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(clone.childNodes()))
                if (spans.isNotEmpty()) {
                    innerBlocks += WikiBlock.Paragraph(spans)
                }
            }
        }

        if (footerEl != null) {
            val footerSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(footerEl.childNodes()))
            if (footerSpans.isNotEmpty()) {
                innerBlocks += WikiBlock.Paragraph(
                    spans = listOf(WikiInlineSpan.Text("来源 / 标签：", bold = true, small = true)) + footerSpans
                )
            }
        }

        if (innerBlocks.isEmpty()) return null
        val hasRichTitle = titleSpans.any { it is WikiInlineSpan.Link || it is WikiInlineSpan.Ruby }
        return WikiBlock.Collapsible(
            title = titlePlain,
            initiallyCollapsed = false,
            blocks = innerBlocks,
            titleSpans = if (hasRichTitle) titleSpans else emptyList()
        )
    }
}
