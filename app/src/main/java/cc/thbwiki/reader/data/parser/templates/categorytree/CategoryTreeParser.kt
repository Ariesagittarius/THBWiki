package cc.thbwiki.reader.data.parser.templates.categorytree

import cc.thbwiki.reader.data.model.CategoryTreeNode
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled parser for MediaWiki `<categorytree>` extension (`<div class="CategoryTreeTag">`).
 */
object CategoryTreeParser {

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock.CategoryTree? {
        val nodes = mutableListOf<CategoryTreeNode>()

        fun walkSection(section: Element, depth: Int) {
            val itemEl = section.selectFirst("> .CategoryTreeItem")
            val link = itemEl?.selectFirst("a[href]")
            if (link != null) {
                val label = link.text().trim()
                val target = ctx.extractWikiTarget(link) ?: "分类:$label"
                if (label.isNotBlank()) {
                    nodes += CategoryTreeNode(
                        title = label,
                        targetPage = target,
                        depth = depth
                    )
                }
            }
            val childrenBox = section.selectFirst("> .CategoryTreeChildren")
            if (childrenBox != null) {
                for (childSec in childrenBox.select("> .CategoryTreeSection")) {
                    walkSection(childSec, depth + 1)
                }
            }
        }

        for (topSection in el.select("> .CategoryTreeSection")) {
            walkSection(topSection, 0)
        }

        val notice = el.selectFirst(".CategoryTreeNotice")?.text()?.trim().orEmpty()
        if (nodes.isEmpty() && notice.isBlank()) return null

        return WikiBlock.CategoryTree(
            nodes = nodes,
            notice = notice
        )
    }
}
