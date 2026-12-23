package cc.thbwiki.reader.data.parser.templates.tabber

import cc.thbwiki.reader.data.model.TabItem
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled parser for MediaWiki TabberNeue (`<div class="tabber">`) tab panels.
 *
 * Supports both:
 * - TabberNeue 2.x (`<section class="tabber__section"><article class="tabber__panel" data-mw-tabber-title="...">`)
 * - TabberNeue 4.x on MediaWiki 1.47 (`<header class="tabber__header">...<a class="tabber__tab" id="..." aria-controls="...">Title</a>`
 *   paired with `<div class="tabber__section"><div class="tabber__panel" id="..." aria-labelledby="...">`)
 */
object TabberParser {

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock.Tabber? {
        val directPanels = el.select("> .tabber__section > .tabber__panel")
        val panels = if (directPanels.isNotEmpty()) directPanels else el.select(".tabber__panel")
        if (panels.isEmpty()) return null

        val directTabButtons = el.select("> header.tabber__header .tabber__tab")
        val tabLabelById = HashMap<String, String>()
        val tabLabelByPanelId = HashMap<String, String>()
        directTabButtons.forEach { btn ->
            val label = btn.text().trim()
            if (label.isBlank()) return@forEach
            btn.id().trim().takeIf { it.isNotBlank() }?.let { tabLabelById[it] = label }
            btn.attr("aria-controls").trim().takeIf { it.isNotBlank() }?.let { tabLabelByPanelId[it] = label }
            val hrefTarget = btn.attr("href").trim().removePrefix("#").trim()
            if (hrefTarget.isNotBlank()) tabLabelByPanelId.putIfAbsent(hrefTarget, label)
        }

        val tabs = panels.mapIndexedNotNull { idx, panel ->
            val labelledBy = panel.attr("aria-labelledby").trim()
            val panelId = panel.id().trim()
            val title = panel.attr("data-mw-tabber-title").trim()
                .ifBlank { panel.attr("data-title").trim() }
                .ifBlank { panel.attr("title").trim() }
                .ifBlank { tabLabelById[labelledBy].orEmpty() }
                .ifBlank { tabLabelByPanelId[panelId].orEmpty() }
                .ifBlank { directTabButtons.getOrNull(idx)?.text()?.trim().orEmpty() }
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
