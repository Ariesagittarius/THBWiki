package cc.thbwiki.reader.data.parser.templates.novel

import cc.thbwiki.reader.data.model.NovelParagraph
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled parser for THBWiki `模板:引用小说` (`<div class="novel-text ...">`),
 * preserving official light-novel prose, centered section headers (`tt-header`),
 * empty scene breaks, and right-aligned signatures (`tt-zhr`).
 */
object NovelTextParser {

    fun parseSingle(el: Element, ctx: TemplateParseContext): NovelParagraph? {
        val isHeader = el.hasClass("tt-header")
        val isRight = el.hasClass("tt-zhr")
        val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(el.childNodes()))
        if (spans.isEmpty()) {
            return if (isHeader) NovelParagraph(isSceneBreak = true) else null
        }
        return NovelParagraph(
            spans = spans,
            isHeader = isHeader,
            isRightAligned = isRight,
            isSceneBreak = false
        )
    }

    fun appendToBlocks(
        paragraph: NovelParagraph,
        blocksOut: MutableList<WikiBlock>
    ) {
        val prev = blocksOut.lastOrNull()
        if (prev is WikiBlock.NovelSection) {
            blocksOut[blocksOut.lastIndex] = prev.copy(paragraphs = prev.paragraphs + paragraph)
        } else {
            blocksOut += WikiBlock.NovelSection(listOf(paragraph))
        }
    }
}
