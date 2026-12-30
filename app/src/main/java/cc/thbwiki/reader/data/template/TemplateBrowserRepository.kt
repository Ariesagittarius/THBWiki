package cc.thbwiki.reader.data.template

import cc.thbwiki.reader.data.editor.EditorIntelligenceRepository
import cc.thbwiki.reader.data.editor.TemplateDataSchema
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiFootnote
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException

class TemplateNotFoundException(
    val templateName: String
) : IOException("未找到模板「$templateName」")

/**
 * Repository powering:
 * 1. Paginated THBWiki template browsing (`allpages` NS=10, Lua / Infobox categories, `pageswithprop=templatedata`)
 * 2. Real-time prefix/keyword template search (`opensearch` NS=10 + `allpages&apprefix=` + category search)
 * 3. Deep template inspection (parallel template + `/doc` + `templatedata` + up to 3 Lua modules + native doc `WikiBlock` rendering)
 * 4. Lightweight static schema fallback for editor completion (`EditorIntelligenceRepository`)
 */
class TemplateBrowserRepository(
    private val apiClient: ThbWikiApiClient,
    private val siteKeyProvider: () -> String = { ThbWikiSiteConfig.PRIMARY_HOST },
    extraParserFunctionsProvider: () -> Set<String> = { emptySet() }
) {
    @Volatile
    private var dynamicParserFunctionsProvider: () -> Set<String> = extraParserFunctionsProvider

    fun setExtraParserFunctionsProvider(provider: () -> Set<String>) {
        dynamicParserFunctionsProvider = provider
    }

    private fun currentExtraParserFunctions(): Set<String> =
        runCatching { dynamicParserFunctionsProvider() }.getOrDefault(emptySet())
    private data class LuaCacheEntry(val source: String?)

    private val inspectionLru = object : LinkedHashMap<String, InspectedTemplateBundle>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, InspectedTemplateBundle>?): Boolean =
            size > INSPECTION_LRU_CAPACITY
    }

    private data class EditorReportCacheEntry(val report: TemplateInspectionReport?)

    private val editorReportLru = object : LinkedHashMap<String, EditorReportCacheEntry>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, EditorReportCacheEntry>?): Boolean =
            size > EDITOR_REPORT_LRU_CAPACITY
    }

    private val luaSourceLru = object : LinkedHashMap<String, LuaCacheEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LuaCacheEntry>?): Boolean =
            size > LUA_SOURCE_LRU_CAPACITY
    }

    suspend fun browseTemplates(
        filter: TemplateBrowserFilter = TemplateBrowserFilter.ALL,
        query: String = "",
        continueToken: String? = null,
        limit: Int = DEFAULT_PAGE_LIMIT
    ): TemplateBrowserPage {
        val cleanQuery = WikitextTemplateAnalyzer.normalizeTemplateName(query)
        val rawPage = when {
            cleanQuery.isNotEmpty() -> searchTemplatesWithFilter(filter, cleanQuery, continueToken, limit)
            filter == TemplateBrowserFilter.ALL -> fetchAllTemplatesPage(prefix = "", continueToken = continueToken, limit = limit)
            filter == TemplateBrowserFilter.LUA -> fetchCategoryTemplatesPage(
                categoryTitle = CATEGORY_LUA_TEMPLATES,
                isLua = true,
                isInfobox = false,
                continueToken = continueToken,
                limit = limit
            )
            filter == TemplateBrowserFilter.INFOBOX -> fetchCategoryTemplatesPage(
                categoryTitle = CATEGORY_INFOBOX_TEMPLATES,
                isLua = false,
                isInfobox = true,
                continueToken = continueToken,
                limit = limit
            )
            filter == TemplateBrowserFilter.TEMPLATE_DATA -> fetchTemplateDataPages(
                continueToken = continueToken,
                limit = limit
            )
            else -> fetchAllTemplatesPage(prefix = "", continueToken = continueToken, limit = limit)
        }
        return rawPage.copy(items = enrichWithCachedMetadata(rawPage.items))
    }

    suspend fun inspectTemplate(
        templateName: String,
        forceRefresh: Boolean = false,
        overrideRawWikitext: String? = null
    ): InspectedTemplateBundle = coroutineScope {
        val target = WikitextTemplateAnalyzer.resolveInspectionTarget(templateName)
        require(target.fetchTitle.isNotEmpty()) { "模板或页面名称不能为空" }

        // Direct live-source analysis mode (e.g., inspecting unsaved sandbox edits as a template)
        if (overrideRawWikitext != null) {
            val invokedModules = WikitextTemplateAnalyzer.extractInvokedModules(overrideRawWikitext)
                .take(MAX_AUTO_LUA_MODULES)
            val luaSources = if (invokedModules.isNotEmpty()) {
                runCatching { fetchLuaModulesCached(invokedModules, forceRefresh = forceRefresh) }
                    .getOrDefault(emptyMap())
            } else {
                emptyMap()
            }
            val report = withContext(Dispatchers.Default) {
                WikitextTemplateAnalyzer.analyze(
                    templateTitle = templateName,
                    rawWikitext = overrideRawWikitext,
                    docWikitext = null,
                    templateData = null,
                    luaSources = luaSources,
                    extraParserFunctions = currentExtraParserFunctions()
                )
            }
            return@coroutineScope InspectedTemplateBundle(
                report = report,
                docBlocks = emptyList(),
                docFootnotes = emptyMap()
            )
        }

        val siteKey = siteKeyProvider()
        val cacheKey = "$siteKey|${target.fetchTitle}"

        if (!forceRefresh) {
            synchronized(inspectionLru) {
                inspectionLru[cacheKey]?.let { return@coroutineScope it }
            }
        }

        val mainRequestTitle = target.fetchTitle
        val docRequestTitle = target.docTitle

        // Batch 1 (parallel): target + /doc wikitext AND official TemplateData
        val wikitextDef = async {
            fetchBatchWikitextSources(
                titles = listOf(mainRequestTitle, docRequestTitle),
                bypassCache = forceRefresh
            )
        }
        val templateDataDef = async {
            runCatching {
                val root = apiClient.getJson(
                    params = EditorIntelligenceRepository.buildTemplateDataParams(target.templateDataTitle),
                    bypassCache = forceRefresh
                )
                EditorIntelligenceRepository.parseTemplateData(root, target.templateDataTitle)
            }.getOrNull()
        }

        val fetchedSources = wikitextDef.await()
        val mainSource = fetchedSources[mainRequestTitle]
            ?: fetchedSources.entries.firstOrNull { !it.key.endsWith("/doc", ignoreCase = true) }?.value
            ?: throw TemplateNotFoundException(target.displayName)
        val resolvedTitleRaw = mainSource.resolvedTitle.ifBlank { mainRequestTitle }
        val resolvedTarget = if (target.isNonTemplatePage) {
            WikitextTemplateAnalyzer.resolveInspectionTarget(
                WikitextTemplateAnalyzer.encodeRawPageAsTemplateTarget(resolvedTitleRaw)
            )
        } else {
            WikitextTemplateAnalyzer.resolveInspectionTarget(resolvedTitleRaw)
        }
        val resolvedBareName = resolvedTarget.displayName.ifBlank { target.displayName }
        val resolvedFullTitle = resolvedTarget.fetchTitle.ifBlank { mainRequestTitle }

        val docSource = fetchedSources[docRequestTitle]
            ?: if (resolvedFullTitle != mainRequestTitle) {
                runCatching {
                    fetchBatchWikitextSources(listOf("$resolvedFullTitle/doc"), bypassCache = forceRefresh)
                        .values.firstOrNull()
                }.getOrNull()
            } else null

        val rawWikitext = mainSource.content
        val docWikitext = docSource?.content?.takeIf { it.isNotBlank() }
        val tdSchema = templateDataDef.await()

        // Batch 2 (parallel): referenced Lua modules (up to 3, LRU cached) + native doc WikiBlock rendering
        val invokedModules = WikitextTemplateAnalyzer.extractInvokedModules(rawWikitext)
            .take(MAX_AUTO_LUA_MODULES)

        val luaDef = async {
            fetchLuaModulesCached(invokedModules, forceRefresh = forceRefresh)
        }

        val docBlocksDef = async {
            loadNativeDocBlocks(
                resolvedBareName = resolvedBareName,
                resolvedFullTitle = resolvedFullTitle,
                hasSubpageDoc = docWikitext != null,
                rawWikitext = rawWikitext
            )
        }

        val luaSources = luaDef.await()
        val analyzeInputTitle = if (resolvedTarget.isNonTemplatePage) {
            WikitextTemplateAnalyzer.encodeRawPageAsTemplateTarget(resolvedFullTitle)
        } else {
            resolvedFullTitle
        }
        val report = withContext(Dispatchers.Default) {
            WikitextTemplateAnalyzer.analyze(
                templateTitle = analyzeInputTitle,
                rawWikitext = rawWikitext,
                docWikitext = docWikitext,
                templateData = tdSchema,
                luaSources = luaSources,
                extraParserFunctions = currentExtraParserFunctions()
            )
        }
        val (docBlocks, docFootnotes) = docBlocksDef.await()

        val bundle = InspectedTemplateBundle(
            report = report,
            docBlocks = docBlocks,
            docFootnotes = docFootnotes
        )
        synchronized(inspectionLru) {
            inspectionLru[cacheKey] = bundle
            val resolvedCacheKey = "$siteKey|$resolvedFullTitle"
            if (resolvedCacheKey != cacheKey) {
                inspectionLru[resolvedCacheKey] = bundle
            }
        }
        bundle
    }

    /**
     * Lightweight static schema extraction for editor auto-completion fallback when
     * MediaWiki `action=templatedata` returns empty. Skips doc HTML rendering to minimize latency.
     */
    suspend fun fetchLightweightStaticSchema(
        templateName: String,
        existingTemplateData: TemplateDataSchema? = null
    ): TemplateDataSchema? = coroutineScope {
        val bareName = WikitextTemplateAnalyzer.normalizeTemplateName(templateName)
        if (bareName.isEmpty()) return@coroutineScope null
        val cacheKey = "${siteKeyProvider()}|$bareName"

        synchronized(inspectionLru) {
            inspectionLru[cacheKey]?.report?.toTemplateDataSchema()
                ?.takeIf { it.params.isNotEmpty() }
                ?.let { return@coroutineScope it }
        }

        val mainReq = "模板:$bareName"
        val docReq = "模板:$bareName/doc"
        val fetched = try {
            fetchBatchWikitextSources(listOf(mainReq, docReq), bypassCache = false)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            return@coroutineScope null
        }

        val mainSource = fetched[mainReq]
            ?: fetched.entries.firstOrNull { !it.key.endsWith("/doc", ignoreCase = true) }?.value
            ?: return@coroutineScope null
        val docSource = fetched[docReq]

        val invokedModules = WikitextTemplateAnalyzer.extractInvokedModules(mainSource.content)
            .take(MAX_AUTO_LUA_MODULES)
        val luaSources = if (invokedModules.isNotEmpty()) {
            try {
                fetchLuaModulesCached(invokedModules, forceRefresh = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                emptyMap()
            }
        } else {
            emptyMap()
        }

        val report = withContext(Dispatchers.Default) {
            WikitextTemplateAnalyzer.analyze(
                templateTitle = mainSource.resolvedTitle.ifBlank { mainReq },
                rawWikitext = mainSource.content,
                docWikitext = docSource?.content?.takeIf { it.isNotBlank() },
                templateData = existingTemplateData,
                luaSources = luaSources,
                extraParserFunctions = currentExtraParserFunctions()
            )
        }
        synchronized(editorReportLru) {
            editorReportLru[cacheKey] = EditorReportCacheEntry(report)
        }
        report.toTemplateDataSchema().takeIf { it.params.isNotEmpty() }
    }

    /**
     * Fast cached static + TemplateData analysis report for live editor semantic hints and
     * template parameter diagnostics (skips `/doc` HTML rendering).
     */
    suspend fun fetchEditorTemplateAnalysis(
        templateName: String
    ): TemplateInspectionReport? = coroutineScope {
        val bareName = WikitextTemplateAnalyzer.normalizeTemplateName(templateName)
        if (bareName.isEmpty()) return@coroutineScope null
        val siteKey = siteKeyProvider()
        val cacheKey = "$siteKey|$bareName"

        synchronized(inspectionLru) {
            inspectionLru[cacheKey]?.report?.let { return@coroutineScope it }
        }
        synchronized(editorReportLru) {
            editorReportLru[cacheKey]?.let { return@coroutineScope it.report }
        }

        val mainReq = "模板:$bareName"
        val docReq = "模板:$bareName/doc"

        val wikitextDef = async {
            try {
                fetchBatchWikitextSources(listOf(mainReq, docReq), bypassCache = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                emptyMap()
            }
        }
        val tdDef = async {
            try {
                val root = apiClient.getJson(
                    params = EditorIntelligenceRepository.buildTemplateDataParams("Template:$bareName"),
                    bypassCache = false
                )
                EditorIntelligenceRepository.parseTemplateData(root, "Template:$bareName")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
        }

        val fetched = wikitextDef.await()
        val tdSchema = tdDef.await()
        val mainSource = fetched[mainReq]
            ?: fetched.entries.firstOrNull { !it.key.endsWith("/doc", ignoreCase = true) }?.value

        val report = if (mainSource != null) {
            val resolvedBareName = WikitextTemplateAnalyzer.normalizeTemplateName(mainSource.resolvedTitle)
                .ifBlank { bareName }
            val docSource = fetched[docReq]
            val invokedModules = WikitextTemplateAnalyzer.extractInvokedModules(mainSource.content)
                .take(MAX_AUTO_LUA_MODULES)
            val luaSources = if (invokedModules.isNotEmpty()) {
                try {
                    fetchLuaModulesCached(invokedModules, forceRefresh = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    emptyMap()
                }
            } else {
                emptyMap()
            }
            withContext(Dispatchers.Default) {
                WikitextTemplateAnalyzer.analyze(
                    templateTitle = "模板:$resolvedBareName",
                    rawWikitext = mainSource.content,
                    docWikitext = docSource?.content?.takeIf { it.isNotBlank() },
                    templateData = tdSchema,
                    luaSources = luaSources,
                    extraParserFunctions = currentExtraParserFunctions()
                )
            }
        } else if (tdSchema != null) {
            withContext(Dispatchers.Default) {
                WikitextTemplateAnalyzer.analyze(
                    templateTitle = "模板:$bareName",
                    rawWikitext = "",
                    templateData = tdSchema
                )
            }
        } else {
            null
        }

        synchronized(editorReportLru) {
            editorReportLru[cacheKey] = EditorReportCacheEntry(report)
        }
        report
    }

    private suspend fun fetchAllTemplatesPage(
        prefix: String,
        continueToken: String?,
        limit: Int
    ): TemplateBrowserPage {
        val root = apiClient.getJson(
            params = buildAllTemplatesParams(
                prefix = prefix,
                continueToken = continueToken,
                limit = limit
            )
        )
        return parseAllTemplatesPage(root)
    }

    private suspend fun fetchCategoryTemplatesPage(
        categoryTitle: String,
        isLua: Boolean,
        isInfobox: Boolean,
        continueToken: String?,
        limit: Int
    ): TemplateBrowserPage {
        val root = apiClient.getJson(
            params = buildCategoryTemplatesParams(
                categoryTitle = categoryTitle,
                continueToken = continueToken,
                limit = limit
            )
        )
        return parseCategoryTemplatesPage(root, isLua = isLua, isInfobox = isInfobox)
    }

    private suspend fun fetchTemplateDataPages(
        continueToken: String?,
        limit: Int
    ): TemplateBrowserPage {
        val root = apiClient.getJson(
            params = buildTemplateDataListParams(
                continueToken = continueToken,
                limit = limit
            )
        )
        return parseTemplateDataListPage(root)
    }

    private suspend fun searchTemplatesWithFilter(
        filter: TemplateBrowserFilter,
        cleanQuery: String,
        continueToken: String?,
        limit: Int
    ): TemplateBrowserPage = coroutineScope {
        when (filter) {
            TemplateBrowserFilter.ALL -> {
                if (continueToken != null) {
                    fetchAllTemplatesPage(prefix = cleanQuery, continueToken = continueToken, limit = limit)
                } else {
                    val openSearchDef = async {
                        runCatching {
                            val elem = apiClient.getJsonElement(
                                params = EditorIntelligenceRepository.buildTemplateOpenSearchParams(
                                    query = cleanQuery,
                                    limit = 25
                                )
                            )
                            parseOpenSearchBrowserItems(elem)
                        }.getOrDefault(emptyList())
                    }
                    val prefixDef = async {
                        runCatching {
                            fetchAllTemplatesPage(prefix = cleanQuery, continueToken = null, limit = limit)
                        }.getOrDefault(TemplateBrowserPage(emptyList(), null))
                    }
                    val osItems = openSearchDef.await()
                    val prefixPage = prefixDef.await()
                    val merged = linkedMapOf<String, TemplateBrowserItem>()
                    for (item in osItems) {
                        merged[item.name] = item
                    }
                    for (item in prefixPage.items) {
                        val existing = merged[item.name]
                        if (existing == null) {
                            merged[item.name] = item
                        } else if (existing.pageId == 0 && item.pageId > 0) {
                            merged[item.name] = existing.copy(pageId = item.pageId)
                        }
                    }
                    TemplateBrowserPage(
                        items = merged.values.toList(),
                        nextContinue = prefixPage.nextContinue
                    )
                }
            }

            TemplateBrowserFilter.LUA,
            TemplateBrowserFilter.INFOBOX -> {
                val categoryName = if (filter == TemplateBrowserFilter.LUA) {
                    CATEGORY_LUA_TEMPLATES.removePrefix("分类:")
                } else {
                    CATEGORY_INFOBOX_TEMPLATES.removePrefix("分类:")
                }
                val offset = continueToken?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                val root = apiClient.getJson(
                    params = buildScopedTemplateSearchParams(
                        categoryName = categoryName,
                        query = cleanQuery,
                        offset = offset,
                        limit = limit
                    )
                )
                parseScopedTemplateSearchPage(
                    root = root,
                    isLua = filter == TemplateBrowserFilter.LUA,
                    isInfobox = filter == TemplateBrowserFilter.INFOBOX
                )
            }

            TemplateBrowserFilter.TEMPLATE_DATA -> {
                val page = fetchTemplateDataPages(continueToken = continueToken, limit = 150)
                val needle = cleanQuery.lowercase()
                page.copy(
                    items = page.items.filter { it.name.lowercase().contains(needle) }
                )
            }
        }
    }

    private suspend fun fetchLuaModulesCached(
        moduleNames: List<String>,
        forceRefresh: Boolean
    ): Map<String, String> {
        if (moduleNames.isEmpty()) return emptyMap()
        val siteKey = siteKeyProvider()
        val result = linkedMapOf<String, String>()
        val toFetch = mutableListOf<String>()

        if (!forceRefresh) {
            synchronized(luaSourceLru) {
                for (mod in moduleNames) {
                    val entry = luaSourceLru["$siteKey|$mod"]
                    if (entry != null) {
                        entry.source?.let { result[mod] = it }
                    } else {
                        toFetch += mod
                    }
                }
            }
        } else {
            toFetch.addAll(moduleNames)
        }

        if (toFetch.isNotEmpty()) {
            val reqTitles = toFetch.map { "模块:$it" }
            val fetched = fetchBatchWikitextSources(reqTitles, bypassCache = forceRefresh)
            synchronized(luaSourceLru) {
                for (mod in toFetch) {
                    val req = "模块:$mod"
                    val src = fetched[req]?.content
                    luaSourceLru["$siteKey|$mod"] = LuaCacheEntry(src)
                    if (!src.isNullOrBlank()) {
                        result[mod] = src
                    }
                }
            }
        }
        return result
    }

    private suspend fun loadNativeDocBlocks(
        resolvedBareName: String,
        resolvedFullTitle: String,
        hasSubpageDoc: Boolean,
        rawWikitext: String
    ): Pair<List<WikiBlock>, Map<String, WikiFootnote>> {
        return try {
            val html = if (hasSubpageDoc) {
                apiClient.fetchPageHtml("模板:$resolvedBareName/doc")
            } else {
                val noincludeText = extractNoincludeDocForParse(rawWikitext)
                if (noincludeText.isBlank()) {
                    ""
                } else {
                    val root = apiClient.postFormJson(
                        params = buildWikitextDocParseParams(
                            title = resolvedFullTitle,
                            wikitext = noincludeText
                        )
                    )
                    root["parse"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty()
                }
            }
            if (html.isBlank()) {
                emptyList<WikiBlock>() to emptyMap()
            } else {
                val parsed = WikiHtmlParser.parse(html)
                parsed.blocks to parsed.footnotes
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList<WikiBlock>() to emptyMap()
        }
    }

    private fun extractNoincludeDocForParse(rawWikitext: String): String {
        val masked = WikitextTemplateAnalyzer.maskHtmlComments(rawWikitext)
        val regex = Regex("""<noinclude\b[^>]*>([\s\S]*?)</noinclude\s*>""", RegexOption.IGNORE_CASE)
        return regex.findAll(masked)
            .mapNotNull { m ->
                val slice = rawWikitext.substring(m.range.first, m.range.last + 1)
                regex.matchEntire(slice)?.groupValues?.getOrNull(1)?.trim()
            }
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
    }

    private fun enrichWithCachedMetadata(items: List<TemplateBrowserItem>): List<TemplateBrowserItem> {
        val siteKey = siteKeyProvider()
        return synchronized(inspectionLru) {
            items.map { item ->
                val cached = inspectionLru["$siteKey|${item.name}"]?.report ?: return@map item
                item.copy(
                    description = item.description.ifBlank { cached.description },
                    isLuaDriven = item.isLuaDriven || cached.hasLua,
                    hasTemplateData = item.hasTemplateData || cached.hasTemplateData
                )
            }
        }
    }

    internal data class FetchedPageSource(
        val resolvedTitle: String,
        val content: String
    )

    internal suspend fun fetchBatchWikitextSources(
        titles: List<String>,
        bypassCache: Boolean = false
    ): Map<String, FetchedPageSource> {
        val cleanTitles = titles.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanTitles.isEmpty()) return emptyMap()
        val root = apiClient.getJson(
            params = buildBatchWikitextQueryParams(cleanTitles),
            bypassCache = bypassCache
        )
        return parseBatchWikitextQuery(root, cleanTitles)
    }

    companion object {
        const val DEFAULT_PAGE_LIMIT = 50
        const val MAX_AUTO_LUA_MODULES = 3
        const val CATEGORY_LUA_TEMPLATES = "分类:使用Lua编写的模板"
        const val CATEGORY_INFOBOX_TEMPLATES = "分类:信息模板"
        private const val INSPECTION_LRU_CAPACITY = 32
        private const val EDITOR_REPORT_LRU_CAPACITY = 48
        private const val LUA_SOURCE_LRU_CAPACITY = 64

        fun buildAllTemplatesParams(
            prefix: String = "",
            continueToken: String? = null,
            limit: Int = DEFAULT_PAGE_LIMIT
        ): Map<String, String> = buildMap {
            put("action", "query")
            put("list", "allpages")
            put("apnamespace", "10")
            put("apfilterredir", "nonredirects")
            put("aplimit", limit.coerceIn(1, 100).toString())
            if (prefix.isNotBlank()) {
                put("apprefix", prefix.trim())
            }
            if (!continueToken.isNullOrBlank()) {
                put("apcontinue", continueToken.trim())
            }
        }

        fun buildCategoryTemplatesParams(
            categoryTitle: String,
            continueToken: String? = null,
            limit: Int = DEFAULT_PAGE_LIMIT
        ): Map<String, String> = buildMap {
            put("action", "query")
            put("list", "categorymembers")
            put("cmtitle", categoryTitle)
            put("cmnamespace", "10")
            put("cmlimit", limit.coerceIn(1, 100).toString())
            if (!continueToken.isNullOrBlank()) {
                put("cmcontinue", continueToken.trim())
            }
        }

        fun buildTemplateDataListParams(
            continueToken: String? = null,
            limit: Int = DEFAULT_PAGE_LIMIT
        ): Map<String, String> = buildMap {
            put("action", "query")
            put("list", "pageswithprop")
            put("pwppropname", "templatedata")
            put("pwpprop", "ids|title")
            put("pwplimit", limit.coerceIn(1, 200).toString())
            if (!continueToken.isNullOrBlank()) {
                put("pwpcontinue", continueToken.trim())
            }
        }

        fun buildScopedTemplateSearchParams(
            categoryName: String,
            query: String,
            offset: Int = 0,
            limit: Int = DEFAULT_PAGE_LIMIT
        ): Map<String, String> = buildMap {
            put("action", "query")
            put("list", "search")
            put("srnamespace", "10")
            put("srsearch", "incategory:\"$categoryName\" ${query.trim()}")
            put("srlimit", limit.coerceIn(1, 50).toString())
            if (offset > 0) {
                put("sroffset", offset.toString())
            }
        }

        fun buildBatchWikitextQueryParams(titles: List<String>): Map<String, String> = mapOf(
            "action" to "query",
            "titles" to titles.joinToString("|"),
            "prop" to "revisions",
            "rvprop" to "content",
            "rvslots" to "main",
            "redirects" to "1",
            "converttitles" to "1"
        )

        fun buildWikitextDocParseParams(title: String, wikitext: String): Map<String, String> = mapOf(
            "action" to "parse",
            "title" to title,
            "text" to wikitext,
            "uselang" to ThbWikiApiClient.DEFAULT_API_USELANG,
            "prop" to "text",
            "disablelimitreport" to "1",
            "disableeditsection" to "1",
            "disabletoc" to "1",
            "contentmodel" to "wikitext"
        )

        fun parseAllTemplatesPage(root: JsonObject): TemplateBrowserPage {
            val arr = (root["query"] as? JsonObject)?.get("allpages") as? JsonArray
            val items = arr?.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val fullTitle = (obj["title"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (fullTitle.isEmpty()) return@mapNotNull null
                val bare = WikitextTemplateAnalyzer.normalizeTemplateName(fullTitle)
                if (bare.isEmpty()) return@mapNotNull null
                val pageId = (obj["pageid"] as? JsonPrimitive)?.intOrNull ?: 0
                TemplateBrowserItem(
                    name = bare,
                    fullTitle = "模板:$bare",
                    pageId = pageId
                )
            }.orEmpty()
            val next = (root["continue"] as? JsonObject)?.get("apcontinue")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
            return TemplateBrowserPage(items = items, nextContinue = next)
        }

        fun parseCategoryTemplatesPage(
            root: JsonObject,
            isLua: Boolean,
            isInfobox: Boolean
        ): TemplateBrowserPage {
            val arr = (root["query"] as? JsonObject)?.get("categorymembers") as? JsonArray
            val items = arr?.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val fullTitle = (obj["title"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (fullTitle.isEmpty()) return@mapNotNull null
                val bare = WikitextTemplateAnalyzer.normalizeTemplateName(fullTitle)
                if (bare.isEmpty()) return@mapNotNull null
                val pageId = (obj["pageid"] as? JsonPrimitive)?.intOrNull ?: 0
                TemplateBrowserItem(
                    name = bare,
                    fullTitle = "模板:$bare",
                    isLuaDriven = isLua,
                    isInfobox = isInfobox,
                    pageId = pageId
                )
            }.orEmpty()
            val next = (root["continue"] as? JsonObject)?.get("cmcontinue")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
            return TemplateBrowserPage(items = items, nextContinue = next)
        }

        fun parseTemplateDataListPage(root: JsonObject): TemplateBrowserPage {
            val arr = (root["query"] as? JsonObject)?.get("pageswithprop") as? JsonArray
            val deduped = linkedMapOf<String, TemplateBrowserItem>()
            arr?.forEach { elem ->
                val obj = elem as? JsonObject ?: return@forEach
                val ns = (obj["ns"] as? JsonPrimitive)?.intOrNull ?: 10
                if (ns != 10) return@forEach
                val fullTitle = (obj["title"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (fullTitle.isEmpty()) return@forEach
                val bareRaw = WikitextTemplateAnalyzer.normalizeTemplateName(fullTitle)
                // MediaWiki commonly stores `<templatedata>` inside `/doc`; map back to parent template
                val bare = if (bareRaw.endsWith("/doc", ignoreCase = true) && bareRaw.length > 4) {
                    bareRaw.substring(0, bareRaw.length - 4).trim()
                } else {
                    bareRaw
                }
                if (bare.isEmpty()) return@forEach
                val pageId = (obj["pageid"] as? JsonPrimitive)?.intOrNull ?: 0
                if (bare !in deduped) {
                    deduped[bare] = TemplateBrowserItem(
                        name = bare,
                        fullTitle = "模板:$bare",
                        hasTemplateData = true,
                        pageId = pageId
                    )
                }
            }
            val next = (root["continue"] as? JsonObject)?.get("pwpcontinue")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
            return TemplateBrowserPage(items = deduped.values.toList(), nextContinue = next)
        }

        fun parseOpenSearchBrowserItems(root: JsonElement): List<TemplateBrowserItem> {
            return EditorIntelligenceRepository.parseTemplateOpenSearch(root).map { cand ->
                TemplateBrowserItem(
                    name = cand.name,
                    fullTitle = "模板:${cand.name}",
                    description = cand.description
                )
            }
        }

        fun parseScopedTemplateSearchPage(
            root: JsonObject,
            isLua: Boolean,
            isInfobox: Boolean
        ): TemplateBrowserPage {
            val arr = (root["query"] as? JsonObject)?.get("search") as? JsonArray
            val items = arr?.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val fullTitle = (obj["title"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (fullTitle.isEmpty()) return@mapNotNull null
                val bare = WikitextTemplateAnalyzer.normalizeTemplateName(fullTitle)
                if (bare.isEmpty()) return@mapNotNull null
                val pageId = (obj["pageid"] as? JsonPrimitive)?.intOrNull ?: 0
                TemplateBrowserItem(
                    name = bare,
                    fullTitle = "模板:$bare",
                    isLuaDriven = isLua,
                    isInfobox = isInfobox,
                    pageId = pageId
                )
            }.orEmpty()
            val next = (root["continue"] as? JsonObject)?.get("sroffset")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
            return TemplateBrowserPage(items = items, nextContinue = next)
        }

        internal fun parseBatchWikitextQuery(
            root: JsonObject,
            requestedTitles: List<String>
        ): Map<String, FetchedPageSource> {
            val queryObj = root["query"] as? JsonObject ?: return emptyMap()

            val normalizedMap = HashMap<String, String>()
            (queryObj["normalized"] as? JsonArray)?.forEach { elem ->
                val obj = elem as? JsonObject ?: return@forEach
                val from = (obj["from"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                val to = (obj["to"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (from.isNotEmpty() && to.isNotEmpty()) normalizedMap[from] = to
            }

            val redirectMap = HashMap<String, String>()
            (queryObj["redirects"] as? JsonArray)?.forEach { elem ->
                val obj = elem as? JsonObject ?: return@forEach
                val from = (obj["from"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                val to = (obj["to"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (from.isNotEmpty() && to.isNotEmpty()) redirectMap[from] = to
            }

            val convertedMap = HashMap<String, String>()
            (queryObj["converted"] as? JsonArray)?.forEach { elem ->
                val obj = elem as? JsonObject ?: return@forEach
                val from = (obj["from"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                val to = (obj["to"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (from.isNotEmpty() && to.isNotEmpty()) convertedMap[from] = to
            }

            val contentByTitle = LinkedHashMap<String, FetchedPageSource>()
            (queryObj["pages"] as? JsonArray)?.forEach { elem ->
                val obj = elem as? JsonObject ?: return@forEach
                val isMissing = (obj["missing"] as? JsonPrimitive)?.let { p ->
                    p.booleanOrNull == true || (p.isString && (p.content.isEmpty() || p.content.equals("true", true)))
                } == true
                if (isMissing) return@forEach
                val title = (obj["title"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (title.isEmpty()) return@forEach
                val revObj = (obj["revisions"] as? JsonArray)?.firstOrNull() as? JsonObject
                val content = ((revObj?.get("slots") as? JsonObject)
                    ?.get("main") as? JsonObject)
                    ?.get("content")?.jsonPrimitive?.contentOrNull
                    ?: revObj?.get("content")?.jsonPrimitive?.contentOrNull
                    ?: ""
                val src = FetchedPageSource(resolvedTitle = title, content = content)
                contentByTitle[title] = src
                contentByTitle[title.replace('_', ' ')] = src
            }

            val result = LinkedHashMap<String, FetchedPageSource>(requestedTitles.size)
            for (req in requestedTitles) {
                var cur = req
                repeat(4) {
                    val next = normalizedMap[cur] ?: convertedMap[cur] ?: redirectMap[cur]
                    if (next != null && next != cur) cur = next
                }
                val found = contentByTitle[cur]
                    ?: contentByTitle[req]
                    ?: contentByTitle[cur.replace('_', ' ')]
                    ?: contentByTitle[normalizeAltNamespace(cur)]
                if (found != null) {
                    result[req] = found
                }
            }
            return result
        }

        private fun normalizeAltNamespace(title: String): String = when {
            title.startsWith("模板:") -> "Template:${title.removePrefix("模板:")}"
            title.startsWith("Template:", ignoreCase = true) -> "模板:${title.substring("Template:".length)}"
            title.startsWith("模块:") -> "Module:${title.removePrefix("模块:")}"
            title.startsWith("Module:", ignoreCase = true) -> "模块:${title.substring("Module:".length)}"
            else -> title
        }
    }
}
