package cc.thbwiki.reader.data.parser.templates.tabber

import cc.thbwiki.reader.data.model.TabItem
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled parser for MediaWiki TabberNeue (`<div class="tabber">`) tab panels.
 */
object TabberParser {

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock.Tabber? {
        val panels = el.select("> .tabber__section > article.tabber__panel, > section.tabber__section > article.tabber__panel, .tabber__panel")
        if (panels.isEmpty()) return null
        val tabs = panels.mapNotNull { panel ->
            val title = panel.attr("data-mw-tabber-title")
                .ifBlank { panel.attr("data-title") }
                .ifBlank { panel.attr("title") }
                .ifBlank { "标签" }
            val blocks = ctx.parseContainerBlocks(panel).ifEmpty {
                val imgs = ctx.parseAllContentImagesIn(panel)
                if (imgs.isNotEmpty()) listOf(WikiBlock.Gallery(imgs)) else emptyList()
            }
            if (blocks.isEmpty()) null else TabItem(title = title, blocks = blocks)
        }
        return if (tabs.isNotEmpty()) WikiBlock.Tabber(tabs) else null
    }
}
