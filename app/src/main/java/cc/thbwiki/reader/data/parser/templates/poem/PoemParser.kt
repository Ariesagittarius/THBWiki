package cc.thbwiki.reader.data.parser.templates.poem

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Decoupled parser for MediaWiki `<div class="poem">` blocks, including THBWiki patterns
 * that interleave `<p>` headings with nested `<div class="tt-zh tt-type-omake"><div class="poem">...</div></div>`
 * (e.g. `八云紫` -> `东方文花帖` -> `射命丸文的评价`).
 */
object PoemParser {

    fun parse(
        poemEl: Element,
        ctx: TemplateParseContext,
        isHeading: Boolean = false
    ): WikiBlock.Poem? {
        val spans = mutableListOf<WikiInlineSpan>()

        fun trailingNewlines(): Int {
            var count = 0
            for (i in spans.lastIndex downTo 0) {
                val s = spans[i]
                if (s !is WikiInlineSpan.Text) break
                val t = s.text
                for (j in t.lastIndex downTo 0) {
                    if (t[j] == '\n') count++ else return count
                }
            }
            return count
        }

        fun ensureNewlines(minCount: Int) {
            if (spans.isEmpty()) return
            val existing = trailingNewlines()
            if (existing < minCount) {
                spans += WikiInlineSpan.Text("\n".repeat(minCount - existing))
            }
        }

        fun walk(nodes: List<Node>) {
            for (node in nodes) {
                when (node) {
                    is TextNode -> {
                        val t = node.wholeText.replace("\r\n", "\n")
                        if (t.isNotBlank()) {
                            spans += WikiInlineSpan.Text(t.trim('\n'))
                        }
                    }
                    is Element -> {
                        val tag = node.tagName().lowercase()
                        when {
                            tag == "br" -> {
                                if (spans.isNotEmpty() && trailingNewlines() < 2) {
                                    spans += WikiInlineSpan.Text("\n")
                                }
                            }
                            tag == "p" -> {
                                ensureNewlines(2)
                                val inner = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(node.childNodes()))
                                if (inner.isNotEmpty()) {
                                    spans += inner
                                }
                            }
                            tag == "div" || tag == "section" || tag == "blockquote" -> {
                                ensureNewlines(1)
                                walk(node.childNodes())
                                ensureNewlines(1)
                            }
                            else -> {
                                val inner = ctx.parseInlineNodes(listOf(node))
                                if (inner.isNotEmpty()) {
                                    spans += inner
                                }
                            }
                        }
                    }
                }
            }
        }

        walk(poemEl.childNodes())
        val cleaned = ctx.trimLeadingTrailingBlankLines(spans)
        return if (cleaned.isNotEmpty()) WikiBlock.Poem(cleaned, isHeading = isHeading) else null
    }
}
