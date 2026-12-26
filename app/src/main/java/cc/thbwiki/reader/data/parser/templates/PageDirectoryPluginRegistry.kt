package cc.thbwiki.reader.data.parser.templates

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.filterdict.FilterDictionaryPlugin
import cc.thbwiki.reader.data.parser.templates.musictemplate.MusicTemplateCatalogPlugin
import org.jsoup.nodes.Element

/**
 * Decoupled document-level registry for structured multi-element directory pages
 * (Family B: `捏他列表` / `东方CP列表`; Family C: `音乐名模板目录`).
 *
 * When a specialized directory structure matches on [root], it inserts a lightweight synthetic
 * placeholder element (`<div data-thb-page-plugin="...">`) in place of the consumed directory
 * nodes so surrounding notices, intro prose, footnotes, and trailing sections continue flowing
 * untouched through the standard [cc.thbwiki.reader.data.parser.WikiHtmlParser] pipeline.
 *
 * When no specialized structure matches (e.g. if THBWiki significantly changes a template),
 * [root] is left untouched and an empty map is returned, guaranteeing 100% lossless fallback.
 */
object PageDirectoryPluginRegistry {

    const val ATTR_PLACEHOLDER = "data-thb-page-plugin"

    fun transform(
        root: Element,
        ctx: TemplateParseContext,
        queryParams: Map<String, String> = emptyMap()
    ): Map<String, WikiBlock> {
        val result = LinkedHashMap<String, WikiBlock>()

        fun applyReplacement(
            block: WikiBlock,
            anchor: Element,
            consumed: List<Element>
        ) {
            val key = result.size.toString()
            result[key] = block
            val marker = Element("div").attr(ATTR_PLACEHOLDER, key)
            if (anchor.parent() != null) {
                anchor.before(marker)
            } else {
                root.prependChild(marker)
            }
            consumed.forEach { el ->
                if (el.parent() != null) el.remove()
            }
        }

        FilterDictionaryPlugin.tryTransform(root, ctx, queryParams)?.let { hit ->
            applyReplacement(hit.block, hit.anchorElement, hit.consumedElements)
            return result
        }

        MusicTemplateCatalogPlugin.tryTransform(root, ctx, queryParams)?.let { hit ->
            applyReplacement(hit.block, hit.anchorElement, hit.consumedElements)
            return result
        }

        return result
    }
}
