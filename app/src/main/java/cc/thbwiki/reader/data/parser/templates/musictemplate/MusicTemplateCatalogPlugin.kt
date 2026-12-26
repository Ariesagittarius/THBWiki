package cc.thbwiki.reader.data.parser.templates.musictemplate

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled Family C page-level plugin for `音乐名模板目录`.
 */
object MusicTemplateCatalogPlugin {

    const val PLUGIN_ID = "music_template_catalog"

    data class PageTransformResult(
        val block: WikiBlock.PluginBlock,
        val anchorElement: Element,
        val consumedElements: List<Element>
    )

    fun tryTransform(
        root: Element,
        ctx: TemplateParseContext,
        queryParams: Map<String, String> = emptyMap()
    ): PageTransformResult? {
        val outcome = MusicTemplateCatalogParser.parseFromRoot(root, ctx, queryParams) ?: return null
        MusicTemplateCatalogRepository.seedCache(outcome.data)
        val summary = buildString {
            append("音乐名模板目录 ")
            outcome.data.sections.forEach { sec ->
                append(sec.sectionTitle).append(' ')
                sec.groups.forEach { grp ->
                    grp.gameTemplateName?.let { append(it).append(' ') }
                    grp.albumTemplateName?.let { append(it).append(' ') }
                }
            }
        }.trim()
        return PageTransformResult(
            block = WikiBlock.PluginBlock(
                pluginId = PLUGIN_ID,
                searchSummary = summary,
                payload = outcome.data
            ),
            anchorElement = outcome.anchorElement,
            consumedElements = outcome.consumedElements
        )
    }
}
