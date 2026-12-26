package cc.thbwiki.reader.data.directory.eventworks

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiNamespace
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.parser.templates.BlockDispatchContext
import cc.thbwiki.reader.data.parser.templates.BlockDispatchOutcome
import cc.thbwiki.reader.data.parser.templates.BlockTemplateHandler
import cc.thbwiki.reader.data.repository.LoadedArticle
import org.jsoup.nodes.Element

/**
 * Self-contained Family A plugin for THBWiki's three event-works directory pages:
 * - `展会作品列表`
 * - `展会同人志列表`
 * - `展会专辑列表`
 *
 * Provides BOTH:
 * 1. Direct fast-path interception in [tryLoadNativeArticle] so opening any of the 3 pages
 *    (with or without `?e=`) bypasses the heavy 5,000-row server `action=parse` HTML generation
 *    and immediately renders the native SMW-backed MD3E directory;
 * 2. A fallback [blockHandler] registered in [cc.thbwiki.reader.data.parser.templates.BlockTemplateRegistry]
 *    for HTML-only parses (e.g. historical revisions or unit tests).
 */
object EventWorksDirectoryPlugin {

    const val PLUGIN_ID = "event_works_directory"

    /**
     * Fast-path loader invoked by [cc.thbwiki.reader.data.repository.WikiRepository.loadArticle].
     * Returns `null` for every other wiki page, leaving the standard article pipeline untouched.
     */
    suspend fun tryLoadNativeArticle(
        requestedTitle: String,
        queryParams: Map<String, String>,
        explicitFragment: String?,
        api: ThbWikiApiClient
    ): LoadedArticle? {
        val mode = EventWorksPageMode.fromPageTitle(requestedTitle) ?: return null
        val initialEventId = EventWorksRepository.normalizeEventId(
            rawEventParam = queryParams["e"],
            fragment = explicitFragment
        )
        val fetchedSummary = runCatching {
            api.fetchPageSummaries(listOf(mode.canonicalTitle), thumbSize = 480).firstOrNull()
        }.getOrNull()

        val summary = (fetchedSummary ?: WikiPageSummary(
            title = mode.canonicalTitle,
            displayTitle = mode.canonicalTitle,
            namespace = WikiNamespace.MAIN.id
        )).copy(
            title = mode.canonicalTitle,
            displayTitle = mode.canonicalTitle,
            description = fetchedSummary?.description?.takeIf { it.isNotBlank() }
                ?: "按展会快速检索同人软件、同人志、同人专辑与同人视频"
        )

        val payload = EventWorksDirectoryPayload(
            mode = mode,
            initialEventId = initialEventId
        )

        return LoadedArticle(
            summary = summary,
            namespace = WikiNamespace.MAIN,
            leadBlocks = listOf(
                WikiBlock.PluginBlock(
                    pluginId = PLUGIN_ID,
                    searchSummary = "${mode.canonicalTitle} ${mode.displayTitle} ${initialEventId.orEmpty()}".trim(),
                    payload = payload
                )
            ),
            activeQueryParams = queryParams
        )
    }

    /**
     * Fallback block handler for `.columns-4 > ul.smw-format.ul-format` event picker grids
     * encountered during raw HTML parsing (e.g. historical revisions or offline HTML fixtures).
     */
    val blockHandler: BlockTemplateHandler = object : BlockTemplateHandler {
        override val id: String = PLUGIN_ID
        override val priority: Int = 184

        override fun matches(el: Element, ctx: BlockDispatchContext): Boolean {
            if (!el.tagName().equals("div", ignoreCase = true) || !el.hasClass("columns-4")) {
                return false
            }
            val ul = el.selectFirst("> ul.smw-format.ul-format") ?: return false
            val firstHref = ul.selectFirst("li.smw-row a[href]")?.attr("href").orEmpty()
            return detectModeFromHref(firstHref) != null
        }

        override fun parse(el: Element, ctx: BlockDispatchContext): BlockDispatchOutcome {
            val ul = el.selectFirst("> ul.smw-format.ul-format") ?: return BlockDispatchOutcome.Pass
            val anchors = ul.select("li.smw-row a[href]")
            if (anchors.isEmpty()) return BlockDispatchOutcome.Pass

            val mode = anchors.firstNotNullOfOrNull { detectModeFromHref(it.attr("href")) }
                ?: return BlockDispatchOutcome.Pass

            val fallbackEvents = anchors.mapNotNull { a ->
                val target = ctx.templateContext.extractWikiTarget(a) ?: return@mapNotNull null
                val ref = WikiTargetRef.parse(target)
                val eventId = EventWorksRepository.normalizeEventId(ref.queryParams["e"], ref.fragment)
                    ?: return@mapNotNull null
                val name = a.text().trim().ifBlank { eventId.replace('#', ' ') }
                EventSummary(
                    eventId = eventId,
                    pageTitle = eventId.substringBefore('#').trim().ifBlank { eventId },
                    name = name
                )
            }

            if (fallbackEvents.isEmpty()) return BlockDispatchOutcome.Pass

            return BlockDispatchOutcome.Handled(
                listOf(
                    WikiBlock.PluginBlock(
                        pluginId = PLUGIN_ID,
                        searchSummary = "${mode.canonicalTitle} ${fallbackEvents.take(12).joinToString(" ") { it.name }}",
                        payload = EventWorksDirectoryPayload(
                            mode = mode,
                            initialEventId = null,
                            fallbackEvents = fallbackEvents
                        )
                    )
                )
            )
        }
    }

    internal fun detectModeFromHref(href: String): EventWorksPageMode? {
        if (href.isBlank()) return null
        val decoded = runCatching {
            java.net.URLDecoder.decode(href, "UTF-8")
        }.getOrDefault(href)
        return when {
            decoded.contains("展会同人志列表") && decoded.contains("e=") -> EventWorksPageMode.DOUJINSHI
            decoded.contains("展会专辑列表") && decoded.contains("e=") -> EventWorksPageMode.ALBUMS
            decoded.contains("展会作品列表") && decoded.contains("e=") -> EventWorksPageMode.ALL_WORKS
            else -> null
        }
    }
}
