package cc.thbwiki.reader.data.editor

import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.template.TemplateBrowserRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Persistence contract for [WikitextSiteInfo] so JVM unit tests run without Android Context
 * while production persists siteinfo per wiki host in a lightweight JSON cache file.
 */
interface SiteInfoCacheStore {
    suspend fun read(siteKey: String): WikitextSiteInfo?
    suspend fun write(siteKey: String, siteInfo: WikitextSiteInfo)
}

class InMemorySiteInfoCacheStore : SiteInfoCacheStore {
    private val map = ConcurrentHashMap<String, WikitextSiteInfo>()
    override suspend fun read(siteKey: String): WikitextSiteInfo? = map[siteKey]
    override suspend fun write(siteKey: String, siteInfo: WikitextSiteInfo) {
        map[siteKey] = siteInfo
    }
}

class FileSiteInfoCacheStore(
    private val cacheFile: File,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
) : SiteInfoCacheStore {

    @Serializable
    private data class CachedSiteInfoMap(
        val entries: Map<String, WikitextSiteInfo> = emptyMap()
    )

    private val mutex = Mutex()

    override suspend fun read(siteKey: String): WikitextSiteInfo? = withContext(Dispatchers.IO) {
        mutex.withLock {
            readMapUnsafe().entries[siteKey]
        }
    }

    override suspend fun write(siteKey: String, siteInfo: WikitextSiteInfo) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = readMapUnsafe().entries.toMutableMap()
            current[siteKey] = siteInfo
            runCatching {
                cacheFile.parentFile?.mkdirs()
                cacheFile.writeText(json.encodeToString(CachedSiteInfoMap(current)), Charsets.UTF_8)
            }
        }
        Unit
    }

    private fun readMapUnsafe(): CachedSiteInfoMap {
        if (!cacheFile.exists()) return CachedSiteInfoMap()
        return runCatching {
            json.decodeFromString<CachedSiteInfoMap>(cacheFile.readText(Charsets.UTF_8))
        }.getOrDefault(CachedSiteInfoMap())
    }
}

/**
 * Editor intelligence repository backed by MediaWiki APIs + multi-tier caches:
 * 1. Dynamic syntax metadata (`siteinfo`: extensiontags, functionhooks, magicwords, interwikimap)
 * 2. Two-tier template completion (`opensearch` ns=10 + `templatedata` with LRU cache)
 * 3. Internal link & file prefix completion (`generator=prefixsearch`)
 * 4. Category prefix completion (`list=allcategories`)
 * 5. Red-link & missing-file batch validation (`action=query&titles=...`, strictly <= 50 per batch)
 */
class EditorIntelligenceRepository(
    private val apiClient: ThbWikiApiClient,
    private val siteInfoCacheStore: SiteInfoCacheStore = InMemorySiteInfoCacheStore(),
    private val siteKeyProvider: () -> String = { ThbWikiSiteConfig.PRIMARY_HOST },
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
    private val staticFallbackProvider: (suspend (templateName: String) -> TemplateDataSchema?)? = null
) {
    private data class TemplateDataCacheEntry(val schema: TemplateDataSchema?)

    private val defaultStaticFallbackRepo by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        TemplateBrowserRepository(apiClient = apiClient, siteKeyProvider = siteKeyProvider)
    }

    private val memorySiteInfo = ConcurrentHashMap<String, WikitextSiteInfo>()
    private val templateDataLru = object : LinkedHashMap<String, TemplateDataCacheEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TemplateDataCacheEntry>?): Boolean =
            size > TEMPLATE_DATA_LRU_CAPACITY
    }
    private val staticSchemaLru = object : LinkedHashMap<String, TemplateDataCacheEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TemplateDataCacheEntry>?): Boolean =
            size > TEMPLATE_DATA_LRU_CAPACITY
    }
    private val linkExistenceCache = ConcurrentHashMap<String, Boolean>()

    suspend fun getSiteInfo(forceRefresh: Boolean = false): WikitextSiteInfo {
        val siteKey = siteKeyProvider()
        val now = nowMsProvider()
        if (!forceRefresh) {
            memorySiteInfo[siteKey]?.takeIf { now - it.fetchedAtMs <= SITE_INFO_TTL_MS }?.let { return it }
            val disk = try {
                siteInfoCacheStore.read(siteKey)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            if (disk != null && now - disk.fetchedAtMs <= SITE_INFO_TTL_MS) {
                memorySiteInfo[siteKey] = disk
                return disk
            }
        }

        return try {
            val root = apiClient.getJson(
                params = buildSiteInfoParams(),
                bypassCache = forceRefresh
            )
            val parsed = parseSiteInfo(root, fetchedAtMs = now)
            memorySiteInfo[siteKey] = parsed
            try {
                siteInfoCacheStore.write(siteKey, parsed)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
            parsed
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            val fallbackDisk = try {
                siteInfoCacheStore.read(siteKey)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            memorySiteInfo[siteKey]
                ?: fallbackDisk
                ?: WikitextSiteInfo.BUILTIN_FALLBACK
        }
    }

    suspend fun searchTemplates(query: String, limit: Int = 12): List<TemplateCompletionCandidate> {
        val cleanQuery = stripTemplatePrefix(query)
        if (cleanQuery.isEmpty()) {
            return DEFAULT_THBWIKI_TEMPLATES.take(limit)
        }
        val elem = apiClient.getJsonElement(
            params = buildTemplateOpenSearchParams(cleanQuery, limit)
        )
        return parseTemplateOpenSearch(elem)
    }

    suspend fun fetchTemplateData(templateName: String): TemplateDataSchema? {
        val cleanName = stripTemplatePrefix(templateName)
        if (cleanName.isEmpty()) return null
        val cacheKey = "${siteKeyProvider()}|$cleanName"
        synchronized(templateDataLru) {
            templateDataLru[cacheKey]?.let { return it.schema }
        }
        val fullTitle = "Template:$cleanName"
        val root = apiClient.getJson(params = buildTemplateDataParams(fullTitle))
        val parsed = parseTemplateData(root, fullTitle)
        synchronized(templateDataLru) {
            templateDataLru[cacheKey] = TemplateDataCacheEntry(parsed)
        }
        return parsed
    }

    /**
     * Resolves a template's parameter schema for editor completion:
     * 1. Official MediaWiki `action=templatedata` (highest priority)
     * 2. Automatic lightweight static fallback via template wikitext + `/doc` + Lua analysis
     *    (`WikitextTemplateAnalyzer`) cached in a dedicated LRU when TemplateData is absent.
     */
    suspend fun fetchTemplateSchemaWithFallback(templateName: String): TemplateDataSchema? {
        val cleanName = stripTemplatePrefix(templateName)
        if (cleanName.isEmpty()) return null

        val templateData = try {
            fetchTemplateData(cleanName)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        if (templateData != null && templateData.params.isNotEmpty()) {
            return templateData
        }

        val cacheKey = "${siteKeyProvider()}|$cleanName"
        synchronized(staticSchemaLru) {
            staticSchemaLru[cacheKey]?.let { return it.schema }
        }

        val resolved = try {
            if (staticFallbackProvider != null) {
                staticFallbackProvider.invoke(cleanName)
            } else {
                defaultStaticFallbackRepo.fetchLightweightStaticSchema(
                    templateName = cleanName,
                    existingTemplateData = templateData
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }

        synchronized(staticSchemaLru) {
            staticSchemaLru[cacheKey] = TemplateDataCacheEntry(resolved)
        }
        return resolved
    }

    suspend fun suggestTemplateParams(
        templateName: String,
        query: String,
        existingParams: Set<String>
    ): List<TemplateParamInfo> {
        val schema = fetchTemplateSchemaWithFallback(templateName) ?: return emptyList()
        return rankAndFilterTemplateParams(schema, query, existingParams)
    }

    suspend fun searchWikiLinksAndFiles(
        query: String,
        filesOnly: Boolean = false,
        limit: Int = 10
    ): List<WikiLinkSuggestion> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val root = apiClient.getJson(
            params = buildPrefixSearchParams(
                query = clean,
                namespaces = if (filesOnly) "6" else "0|6",
                limit = limit
            )
        )
        return parsePrefixSearchSuggestions(root)
    }

    suspend fun searchCategories(query: String, limit: Int = 12): List<CategorySuggestion> {
        val clean = query.trim()
        val root = apiClient.getJson(
            params = buildAllCategoriesParams(prefix = clean, limit = limit)
        )
        return parseAllCategories(root)
    }

    /**
     * Batch-validates wiki page and file existence via `action=query&titles=...`,
     * strictly chunked at <= 50 titles per HTTP call and backed by an in-memory existence cache.
     * Failures never poison the cache with false negatives.
     */
    suspend fun checkLinksExistence(titles: Collection<String>): LinkDiagnosticResult {
        val distinctTitles = titles
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
        if (distinctTitles.isEmpty()) {
            return LinkDiagnosticResult(emptySet())
        }

        val siteKey = siteKeyProvider()
        val missing = linkedSetOf<String>()
        val uncached = ArrayList<String>()

        for (title in distinctTitles) {
            val cached = linkExistenceCache["$siteKey|$title"]
            when (cached) {
                true -> Unit
                false -> missing.add(title)
                null -> uncached.add(title)
            }
        }

        if (uncached.isNotEmpty()) {
            for (batch in uncached.chunked(MAX_TITLES_PER_BATCH)) {
                try {
                    val root = apiClient.getJson(params = buildBatchExistenceParams(batch))
                    val batchMap = parseTitleExistenceBatch(root, batch)
                    if (linkExistenceCache.size > MAX_EXISTENCE_CACHE_SIZE) {
                        linkExistenceCache.clear()
                    }
                    batchMap.forEach { (title, exists) ->
                        linkExistenceCache["$siteKey|$title"] = exists
                        if (!exists) {
                            missing.add(title)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Best-effort diagnostics: keep uncached titles unflagged when offline/failing
                }
            }
        }

        return LinkDiagnosticResult(missingTitles = missing)
    }

    companion object {
        const val MAX_TITLES_PER_BATCH = 50
        private const val SITE_INFO_TTL_MS = 24L * 60L * 60L * 1000L
        private const val TEMPLATE_DATA_LRU_CAPACITY = 64
        private const val MAX_EXISTENCE_CACHE_SIZE = 4096

        private val DEFAULT_THBWIKI_TEMPLATES = listOf(
            TemplateCompletionCandidate("人物信息", "Template:人物信息", "官方与二次设定角色信息框"),
            TemplateCompletionCandidate("同人专辑信息", "Template:同人专辑信息", "同人音乐专辑信息框"),
            TemplateCompletionCandidate("原曲信息", "Template:原曲信息", "东方官方原曲信息框"),
            TemplateCompletionCandidate("Ruby", "Template:Ruby", "注音假名/双行注音文本"),
            TemplateCompletionCandidate("黑幕", "Template:黑幕", "黑幕遮罩防剧透文本"),
            TemplateCompletionCandidate("H:title", "Template:H:title", "行内悬浮注释"),
            TemplateCompletionCandidate("Ambox", "Template:Ambox", "词条提示横幅"),
            TemplateCompletionCandidate("Hide", "Template:Hide", "可折叠内容框"),
            TemplateCompletionCandidate("Fact", "Template:Fact", "来源请求标注"),
            TemplateCompletionCandidate("Tl", "Template:Tl", "行内模板链接引用")
        )

        fun buildSiteInfoParams(): Map<String, String> = mapOf(
            "action" to "query",
            "meta" to "siteinfo",
            "siprop" to "extensiontags|functionhooks|magicwords|interwikimap"
        )

        fun buildTemplateOpenSearchParams(query: String, limit: Int = 12): Map<String, String> = mapOf(
            "action" to "opensearch",
            "namespace" to "10",
            "limit" to limit.coerceIn(1, 25).toString(),
            "search" to query.trim()
        )

        fun buildTemplateDataParams(title: String): Map<String, String> = mapOf(
            "action" to "templatedata",
            "titles" to title.trim(),
            "redirects" to "1",
            "lang" to ThbWikiApiClient.DEFAULT_API_USELANG
        )

        fun buildPrefixSearchParams(
            query: String,
            namespaces: String = "0|6",
            limit: Int = 10
        ): Map<String, String> = mapOf(
            "action" to "query",
            "generator" to "prefixsearch",
            "gpssearch" to query.trim(),
            "gpsnamespace" to namespaces,
            "gpslimit" to limit.coerceIn(1, 25).toString(),
            "prop" to "description|pageimages|info",
            "piprop" to "thumbnail",
            "pithumbsize" to "96"
        )

        fun buildAllCategoriesParams(prefix: String, limit: Int = 12): Map<String, String> = buildMap {
            put("action", "query")
            put("list", "allcategories")
            if (prefix.isNotBlank()) {
                put("acprefix", prefix.trim())
            }
            put("acprop", "size")
            put("aclimit", limit.coerceIn(1, 25).toString())
        }

        fun buildBatchExistenceParams(titles: List<String>): Map<String, String> {
            require(titles.size <= MAX_TITLES_PER_BATCH) {
                "Batch size ${titles.size} exceeds MediaWiki limit $MAX_TITLES_PER_BATCH"
            }
            return mapOf(
                "action" to "query",
                "titles" to titles.joinToString("|")
            )
        }

        fun parseSiteInfo(root: JsonObject, fetchedAtMs: Long = 0L): WikitextSiteInfo {
            val query = root["query"] as? JsonObject ?: return WikitextSiteInfo.BUILTIN_FALLBACK
            val fallback = WikitextSiteInfo.BUILTIN_FALLBACK

            val extTags = (query["extensiontags"] as? JsonArray)
                ?.mapNotNull { elem ->
                    (elem as? JsonPrimitive)?.contentOrNull
                        ?.trim()
                        ?.removePrefix("<")
                        ?.removeSuffix(">")
                        ?.trim()
                        ?.lowercase()
                        ?.takeIf { it.isNotEmpty() }
                }
                ?.toSet()
                .orEmpty()

            val hooks = (query["functionhooks"] as? JsonArray)
                ?.mapNotNull { elem ->
                    (elem as? JsonPrimitive)?.contentOrNull
                        ?.trim()
                        ?.removePrefix("#")
                        ?.lowercase()
                        ?.takeIf { it.isNotEmpty() }
                }
                ?.toSet()
                .orEmpty()

            val magic = linkedSetOf<String>()
            magic.addAll(fallback.magicWords)
            (query["magicwords"] as? JsonArray)?.forEach { elem ->
                val obj = elem as? JsonObject ?: return@forEach
                val aliases = obj["aliases"] as? JsonArray ?: return@forEach
                aliases.forEach { aliasElem ->
                    (aliasElem as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let {
                        magic.add(it)
                    }
                }
            }

            val interwiki = (query["interwikimap"] as? JsonArray)
                ?.mapNotNull { elem ->
                    ((elem as? JsonObject)?.get("prefix") as? JsonPrimitive)?.contentOrNull
                        ?.trim()
                        ?.lowercase()
                        ?.takeIf { it.isNotEmpty() }
                }
                ?.toSet()
                .orEmpty()

            return WikitextSiteInfo(
                extensionTags = (fallback.extensionTags + extTags),
                functionHooks = (fallback.functionHooks + hooks),
                magicWords = magic,
                interwikiPrefixes = interwiki.ifEmpty { fallback.interwikiPrefixes },
                fetchedAtMs = fetchedAtMs,
                isFromFallback = false
            )
        }

        fun parseTemplateOpenSearch(root: JsonElement): List<TemplateCompletionCandidate> {
            val arr = root as? JsonArray ?: return emptyList()
            val titles = arr.getOrNull(1) as? JsonArray ?: return emptyList()
            val descriptions = arr.getOrNull(2) as? JsonArray
            val out = ArrayList<TemplateCompletionCandidate>(titles.size)
            for (i in titles.indices) {
                val fullTitle = (titles[i] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (fullTitle.isEmpty()) continue
                val cleanName = stripTemplatePrefix(fullTitle)
                if (cleanName.isEmpty()) continue
                val desc = (descriptions?.getOrNull(i) as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                out.add(
                    TemplateCompletionCandidate(
                        name = cleanName,
                        fullTitle = fullTitle,
                        description = desc
                    )
                )
            }
            return out
        }

        fun parseTemplateData(root: JsonObject, requestedTitle: String = ""): TemplateDataSchema? {
            val pagesObj = root["pages"] as? JsonObject ?: return null
            if (pagesObj.isEmpty()) return null
            val pageEntry = pagesObj.entries.firstOrNull { (_, v) ->
                val obj = v as? JsonObject ?: return@firstOrNull false
                !obj.isTruthyMwFlag("missing") && !obj.isTruthyMwFlag("notemplatedata")
            }?.value as? JsonObject ?: return null

            val title = (pageEntry["title"] as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: requestedTitle
            val description = extractLocalizedText(pageEntry["description"])
            val paramOrder = (pageEntry["paramOrder"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
                .orEmpty()

            val paramsObj = pageEntry["params"] as? JsonObject ?: return TemplateDataSchema(
                title = title,
                description = description,
                params = emptyList(),
                paramOrder = paramOrder
            )

            val rawParams = linkedMapOf<String, TemplateParamInfo>()
            for ((key, elem) in paramsObj) {
                val obj = elem as? JsonObject ?: continue
                val paramName = key.trim()
                if (paramName.isEmpty()) continue
                val aliases = (obj["aliases"] as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    .orEmpty()
                val label = extractLocalizedText(obj["label"])
                val paramDesc = extractLocalizedText(obj["description"])
                val type = (obj["type"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty().ifBlank { "string" }
                val defaultVal = extractLocalizedText(obj["default"]).takeIf { it.isNotEmpty() }
                val example = extractLocalizedText(obj["example"]).takeIf { it.isNotEmpty() }
                val required = (obj["required"] as? JsonPrimitive)?.booleanOrNull == true
                val suggested = (obj["suggested"] as? JsonPrimitive)?.booleanOrNull == true
                val deprecatedElem = obj["deprecated"]
                val deprecated = when (deprecatedElem) {
                    is JsonPrimitive -> deprecatedElem.booleanOrNull == true ||
                        (!deprecatedElem.isString && deprecatedElem.contentOrNull == "true") ||
                        (deprecatedElem.isString && deprecatedElem.content.isNotBlank())
                    else -> false
                }
                rawParams[paramName] = TemplateParamInfo(
                    name = paramName,
                    aliases = aliases,
                    label = label,
                    description = paramDesc,
                    type = type,
                    defaultValue = defaultVal,
                    example = example,
                    required = required,
                    suggested = suggested,
                    deprecated = deprecated
                )
            }

            val orderedList = ArrayList<TemplateParamInfo>(rawParams.size)
            val seen = HashSet<String>(rawParams.size)
            for (orderedName in paramOrder) {
                rawParams[orderedName]?.let {
                    orderedList.add(it)
                    seen.add(orderedName)
                }
            }
            for ((name, info) in rawParams) {
                if (name !in seen) {
                    orderedList.add(info)
                }
            }

            return TemplateDataSchema(
                title = title,
                description = description,
                params = orderedList,
                paramOrder = paramOrder
            )
        }

        fun rankAndFilterTemplateParams(
            schema: TemplateDataSchema,
            query: String,
            existingParams: Set<String>
        ): List<TemplateParamInfo> {
            val cleanQuery = query.trim().lowercase()
            val normalizedExisting = existingParams.map { it.trim() }.toSet()

            return schema.params
                .asSequence()
                .map { param ->
                    val filled = param.name in normalizedExisting ||
                        param.aliases.any { it in normalizedExisting }
                    param.copy(isAlreadyFilled = filled)
                }
                .filter { param ->
                    if (cleanQuery.isEmpty()) {
                        true
                    } else {
                        param.name.lowercase().contains(cleanQuery) ||
                            param.label.lowercase().contains(cleanQuery) ||
                            param.aliases.any { it.lowercase().contains(cleanQuery) } ||
                            param.description.lowercase().contains(cleanQuery)
                    }
                }
                .sortedWith(
                    compareBy<TemplateParamInfo> { it.isAlreadyFilled }
                        .thenBy { it.deprecated }
                        .thenByDescending { it.required }
                        .thenByDescending { it.suggested }
                        .thenByDescending {
                            cleanQuery.isNotEmpty() && it.name.lowercase().startsWith(cleanQuery)
                        }
                )
                .toList()
        }

        fun parsePrefixSearchSuggestions(root: JsonObject): List<WikiLinkSuggestion> {
            val pages = (root["query"] as? JsonObject)?.get("pages") as? JsonArray ?: return emptyList()
            return pages
                .mapNotNull { elem ->
                    val obj = elem as? JsonObject ?: return@mapNotNull null
                    val title = (obj["title"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    if (title.isEmpty()) return@mapNotNull null
                    val ns = (obj["ns"] as? JsonPrimitive)?.intOrNull ?: 0
                    val isFile = ns == 6
                    val index = (obj["index"] as? JsonPrimitive)?.intOrNull ?: Int.MAX_VALUE
                    val description = (obj["description"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    val thumb = ((obj["thumbnail"] as? JsonObject)?.get("source") as? JsonPrimitive)
                        ?.contentOrNull
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { ThbWikiSiteConfig.resolveSiteUrl(it) ?: it }
                    val displayTitle = if (isFile) {
                        stripFilePrefix(title).ifBlank { title }
                    } else {
                        title
                    }
                    index to WikiLinkSuggestion(
                        title = title,
                        displayTitle = displayTitle,
                        description = description,
                        thumbnailUrl = thumb,
                        namespaceId = ns,
                        isFile = isFile
                    )
                }
                .sortedBy { it.first }
                .map { it.second }
        }

        fun parseAllCategories(root: JsonObject): List<CategorySuggestion> {
            val arr = (root["query"] as? JsonObject)?.get("allcategories") as? JsonArray ?: return emptyList()
            return arr.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val name = ((obj["category"] as? JsonPrimitive)?.contentOrNull
                    ?: (obj["*"] as? JsonPrimitive)?.contentOrNull)
                    ?.trim()
                    .orEmpty()
                if (name.isEmpty()) return@mapNotNull null
                val size = (obj["size"] as? JsonPrimitive)?.intOrNull
                CategorySuggestion(name = name, size = size)
            }
        }

        fun parseTitleExistenceBatch(
            root: JsonObject,
            requestedTitles: List<String>
        ): Map<String, Boolean> {
            val queryObj = root["query"] as? JsonObject ?: return emptyMap()

            val normalizedMap = HashMap<String, String>()
            (queryObj["normalized"] as? JsonArray)?.forEach { elem ->
                val obj = elem as? JsonObject ?: return@forEach
                val from = (obj["from"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                val to = (obj["to"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (from.isNotEmpty() && to.isNotEmpty()) {
                    normalizedMap[from] = to
                }
            }

            val pageExistsByTitle = HashMap<String, Boolean>()
            (queryObj["interwiki"] as? JsonArray)?.forEach { elem ->
                val obj = elem as? JsonObject ?: return@forEach
                val title = (obj["title"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (title.isNotEmpty()) {
                    pageExistsByTitle[title] = true
                }
            }
            (queryObj["pages"] as? JsonArray)?.forEach { elem ->
                val obj = elem as? JsonObject ?: return@forEach
                val title = (obj["title"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (title.isEmpty()) return@forEach
                val isMissing = obj.isTruthyMwFlag("missing")
                val isKnown = obj.isTruthyMwFlag("known")
                val isInvalid = obj.isTruthyMwFlag("invalid")
                val exists = !isInvalid && (!isMissing || isKnown)
                pageExistsByTitle[title] = exists
            }

            val result = LinkedHashMap<String, Boolean>(requestedTitles.size)
            for (req in requestedTitles) {
                val mapped = normalizedMap[req] ?: req
                val exists = pageExistsByTitle[mapped]
                    ?: pageExistsByTitle[req]
                    ?: pageExistsByTitle[mapped.replace('_', ' ')]
                if (exists != null) {
                    result[req] = exists
                }
            }
            return result
        }

        internal fun stripTemplatePrefix(raw: String): String {
            val trimmed = raw.trim()
            return when {
                trimmed.startsWith("Template:", ignoreCase = true) -> trimmed.substring("Template:".length).trim()
                trimmed.startsWith("模板:") -> trimmed.substring("模板:".length).trim()
                else -> trimmed
            }
        }

        internal fun stripFilePrefix(raw: String): String {
            val trimmed = raw.trim()
            for (prefix in listOf("File:", "文件:", "Image:", "图像:")) {
                if (trimmed.startsWith(prefix, ignoreCase = true)) {
                    return trimmed.substring(prefix.length).trim()
                }
            }
            return trimmed
        }

        private fun JsonObject.isTruthyMwFlag(key: String): Boolean {
            val prim = this[key] as? JsonPrimitive ?: return false
            if (prim.booleanOrNull == true) return true
            return prim.isString && prim.content.isEmpty()
        }

        private fun extractLocalizedText(elem: JsonElement?): String {
            if (elem == null) return ""
            if (elem is JsonPrimitive) {
                return if (elem.isString) elem.content.trim() else ""
            }
            val obj = elem as? JsonObject ?: return ""
            for (langKey in listOf("zh-hans", "zh-cn", "zh", "en")) {
                (obj[langKey] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    return it
                }
            }
            return obj.values.firstNotNullOfOrNull { v ->
                (v as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            }.orEmpty()
        }
    }
}
