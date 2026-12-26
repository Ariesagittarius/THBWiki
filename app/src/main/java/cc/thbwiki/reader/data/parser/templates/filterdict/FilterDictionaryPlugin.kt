package cc.thbwiki.reader.data.parser.templates.filterdict

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled Family B page-level plugin binding [NetaDirectoryParser] and [CpDirectoryParser]
 * onto a single [WikiBlock.PluginBlock] entry without adding business logic to `WikiHtmlParser`.
 */
object FilterDictionaryPlugin {

    const val PLUGIN_ID = "filterable_dictionary"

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
        NetaDirectoryParser.parseFromRoot(root, ctx, queryParams)?.let { outcome ->
            val summary = buildSearchSummary(outcome.data)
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

        CpDirectoryParser.parseFromRoot(root, ctx, queryParams)?.let { outcome ->
            val summary = buildSearchSummary(outcome.data)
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

        return null
    }

    private fun buildSearchSummary(data: FilterDictionaryData): String = buildString {
        append(data.title).append(' ')
        data.entries.take(80).forEach { e ->
            append(e.title).append(' ')
            e.aliases.take(2).forEach { append(it).append(' ') }
        }
    }.trim()
}
