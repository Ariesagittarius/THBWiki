package cc.thbwiki.reader.data.editor

import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight disk persistence for THBWiki Form Edit Extension definitions (`模板:页面模板/...` catalog,
 * `MediaWiki:Edit-hint-definition`, and `MediaWiki:Suggest-definition`) so startup is instant
 * and JVM unit tests run with [InMemoryFormEditCacheStore].
 */
@Serializable
data class PersistedFormEditBundle(
    val boilerplateCatalog: CachedBoilerplateCatalog? = null,
    val editHintIndex: ThbEditHintIndex? = null,
    val suggestIndex: ThbSuggestIndex? = null
)

interface FormEditCacheStore {
    suspend fun read(siteKey: String): PersistedFormEditBundle?
    suspend fun write(siteKey: String, bundle: PersistedFormEditBundle)
}

class InMemoryFormEditCacheStore : FormEditCacheStore {
    private val map = ConcurrentHashMap<String, PersistedFormEditBundle>()
    override suspend fun read(siteKey: String): PersistedFormEditBundle? = map[siteKey]
    override suspend fun write(siteKey: String, bundle: PersistedFormEditBundle) {
        map[siteKey] = bundle
    }
}

class FileFormEditCacheStore(
    private val cacheFile: File,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
) : FormEditCacheStore {

    @Serializable
    private data class CachedMap(
        val entries: Map<String, PersistedFormEditBundle> = emptyMap()
    )

    private val mutex = Mutex()

    override suspend fun read(siteKey: String): PersistedFormEditBundle? = withContext(Dispatchers.IO) {
        mutex.withLock { readUnsafe().entries[siteKey] }
    }

    override suspend fun write(siteKey: String, bundle: PersistedFormEditBundle) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val next = readUnsafe().entries.toMutableMap()
            next[siteKey] = bundle
            runCatching {
                cacheFile.parentFile?.mkdirs()
                cacheFile.writeText(json.encodeToString(CachedMap(next)), Charsets.UTF_8)
            }
        }
        Unit
    }

    private fun readUnsafe(): CachedMap {
        if (!cacheFile.exists()) return CachedMap()
        return runCatching {
            json.decodeFromString<CachedMap>(cacheFile.readText(Charsets.UTF_8))
        }.getOrDefault(CachedMap())
    }
}

/**
 * Dedicated repository for THBWiki's official Form Edit Extension 0.7.2 & Page Boilerplate system:
 * - Dynamic discovery & preload fetching of `模板:页面模板/...` (`分类:页面插入模板`)
 * - Live `MediaWiki:Edit-hint-definition` parameter & category editing tips
 * - Live `MediaWiki:Suggest-definition` + `MediaWiki:Suggest-list-*` value/param/snippet suggestions
 */
class ThbFormEditRepository(
    private val apiClient: ThbWikiApiClient,
    private val cacheStore: FormEditCacheStore = InMemoryFormEditCacheStore(),
    private val siteKeyProvider: () -> String = { ThbWikiSiteConfig.PRIMARY_HOST },
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val bundleMutex = Mutex()
    private val memoryBundles = ConcurrentHashMap<String, PersistedFormEditBundle>()

    private val boilerplateContentLru = object : LinkedHashMap<String, String>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > BOILERPLATE_CONTENT_LRU_CAPACITY
    }
    private val suggestListLru = object : LinkedHashMap<String, List<ThbSuggestListEntry>>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<ThbSuggestListEntry>>?): Boolean =
            size > SUGGEST_LIST_LRU_CAPACITY
    }

    private suspend fun getOrLoadBundle(siteKey: String): PersistedFormEditBundle {
        memoryBundles[siteKey]?.let { return it }
        val disk = runCatching { cacheStore.read(siteKey) }.getOrNull() ?: PersistedFormEditBundle()
        memoryBundles[siteKey] = disk
        return disk
    }

    private suspend fun updateBundle(
        siteKey: String,
        transform: (PersistedFormEditBundle) -> PersistedFormEditBundle
    ): PersistedFormEditBundle = bundleMutex.withLock {
        val current = getOrLoadBundle(siteKey)
        val updated = transform(current)
        memoryBundles[siteKey] = updated
        runCatching { cacheStore.write(siteKey, updated) }
        updated
    }

    /**
     * Fetches the live catalog of official THBWiki page framework templates (`模板:页面模板/...`).
     */
    suspend fun fetchBoilerplateCatalog(forceRefresh: Boolean = false): CachedBoilerplateCatalog {
        val siteKey = siteKeyProvider()
        val now = nowMsProvider()
        if (!forceRefresh) {
            val cached = getOrLoadBundle(siteKey).boilerplateCatalog
            if (cached != null && !cached.isFallback && now - cached.fetchedAtMs <= DEFINITION_TTL_MS) {
                return cached
            }
        }
        return try {
            val root = apiClient.getJson(
                params = mapOf(
                    "action" to "query",
                    "list" to "allpages",
                    "apnamespace" to "10",
                    "apprefix" to "页面模板/",
                    "aplimit" to "100",
                    "formatversion" to "2"
                ),
                bypassCache = forceRefresh
            )
            val parsed = ThbFormEditParsers.parseBoilerplateAllPages(root)
            if (parsed.isNotEmpty()) {
                val snapshot = CachedBoilerplateCatalog(
                    entries = parsed,
                    fetchedAtMs = now,
                    isFallback = false
                )
                updateBundle(siteKey) { it.copy(boilerplateCatalog = snapshot) }
                snapshot
            } else {
                getOrLoadBundle(siteKey).boilerplateCatalog
                    ?: ThbFormEditParsers.buildFallbackBoilerplateCatalog()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            getOrLoadBundle(siteKey).boilerplateCatalog
                ?: ThbFormEditParsers.buildFallbackBoilerplateCatalog()
        }
    }

    /**
     * Fetches and strips MediaWiki preload markup (`<noinclude>`, `<includeonly>`, `<onlyinclude>`)
     * for a specific official `模板:页面模板/...` page.
     */
    suspend fun fetchBoilerplateContent(
        fullTitle: String,
        forceRefresh: Boolean = false
    ): String? {
        val entry = ThbFormEditParsers.buildBoilerplateEntry(fullTitle)
        val cacheKey = "${siteKeyProvider()}|${entry.fullTitle}"
        if (!forceRefresh) {
            synchronized(boilerplateContentLru) {
                boilerplateContentLru[cacheKey]?.let { return it }
            }
        }
        val raw = fetchRawPageContent(entry.fullTitle, forceRefresh = forceRefresh) ?: return null
        val preloaded = ThbFormEditParsers.stripMediaWikiPreloadMarkup(raw)
        if (preloaded.isNotBlank()) {
            synchronized(boilerplateContentLru) {
                boilerplateContentLru[cacheKey] = preloaded
            }
        }
        return preloaded
    }

    /**
     * Fetches and caches `MediaWiki:Edit-hint-definition` (Form Edit Extension 0.7.2).
     */
    suspend fun getEditHintIndex(forceRefresh: Boolean = false): ThbEditHintIndex {
        val siteKey = siteKeyProvider()
        val now = nowMsProvider()
        if (!forceRefresh) {
            val cached = getOrLoadBundle(siteKey).editHintIndex
            if (cached != null && cached.rules.isNotEmpty() && now - cached.fetchedAtMs <= DEFINITION_TTL_MS) {
                return cached
            }
        }
        return try {
            val raw = fetchRawPageContent(
                ThbFormEditParsers.EDIT_HINT_DEFINITION_TITLE,
                forceRefresh = forceRefresh
            )
            if (!raw.isNullOrBlank()) {
                val parsed = ThbFormEditParsers.parseEditHintDefinition(raw, fetchedAtMs = now)
                if (parsed.rules.isNotEmpty()) {
                    updateBundle(siteKey) { it.copy(editHintIndex = parsed) }
                    return parsed
                }
            }
            getOrLoadBundle(siteKey).editHintIndex ?: ThbEditHintIndex()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            getOrLoadBundle(siteKey).editHintIndex ?: ThbEditHintIndex()
        }
    }

    /**
     * Fetches and caches `MediaWiki:Suggest-definition`.
     */
    suspend fun getSuggestIndex(forceRefresh: Boolean = false): ThbSuggestIndex {
        val siteKey = siteKeyProvider()
        val now = nowMsProvider()
        if (!forceRefresh) {
            val cached = getOrLoadBundle(siteKey).suggestIndex
            if (cached != null && cached.rules.isNotEmpty() && now - cached.fetchedAtMs <= DEFINITION_TTL_MS) {
                return cached
            }
        }
        return try {
            val raw = fetchRawPageContent(
                ThbFormEditParsers.SUGGEST_DEFINITION_TITLE,
                forceRefresh = forceRefresh
            )
            if (!raw.isNullOrBlank()) {
                val parsed = ThbFormEditParsers.parseSuggestDefinition(raw, fetchedAtMs = now)
                if (parsed.rules.isNotEmpty()) {
                    updateBundle(siteKey) { it.copy(suggestIndex = parsed) }
                    return parsed
                }
            }
            getOrLoadBundle(siteKey).suggestIndex ?: ThbSuggestIndex()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            getOrLoadBundle(siteKey).suggestIndex ?: ThbSuggestIndex()
        }
    }

    /**
     * Fetches and caches a single `MediaWiki:Suggest-list-<listName>` definition page.
     */
    suspend fun fetchSuggestList(
        listName: String,
        forceRefresh: Boolean = false
    ): List<ThbSuggestListEntry> {
        val cleanName = listName.trim()
        if (cleanName.isEmpty()) return emptyList()
        val cacheKey = "${siteKeyProvider()}|$cleanName"
        if (!forceRefresh) {
            synchronized(suggestListLru) {
                suggestListLru[cacheKey]?.let { return it }
            }
        }
        val raw = fetchRawPageContent(
            "${ThbFormEditParsers.SUGGEST_LIST_PREFIX}$cleanName",
            forceRefresh = forceRefresh
        ) ?: return emptyList()
        val parsed = ThbFormEditParsers.parseSuggestList(raw)
        synchronized(suggestListLru) {
            suggestListLru[cacheKey] = parsed
        }
        return parsed
    }

    /**
     * Fetches official initial/section snippet groups (`MediaWiki:Suggest-list-*初始建议`)
     * relevant to the current page's inferred categories (or all categories if none inferred).
     */
    suspend fun fetchInitialSnippetGroups(
        wikitext: String,
        pageTitle: String
    ): List<Pair<ThbSuggestRule, List<ThbSuggestListEntry>>> {
        val categories = ThbFormEditParsers.inferPageFormCategories(wikitext, pageTitle)
        val index = getSuggestIndex()
        val rules = ThbFormEditParsers.resolveInitialSnippetRules(index, categories)
        val out = ArrayList<Pair<ThbSuggestRule, List<ThbSuggestListEntry>>>(rules.size)
        for (rule in rules) {
            val entries = fetchSuggestList(rule.listName)
            if (entries.isNotEmpty()) {
                out.add(rule to entries)
            }
        }
        return out
    }

    /**
     * Evaluates official THBWiki Form Edit Extension hints and parameter-value suggestions
     * for the current cursor inside [activeCall].
     */
    suspend fun resolveActiveFormAssist(
        wikitext: String,
        pageTitle: String,
        activeCall: ActiveTemplateCallContext?,
        cursorOffset: Int? = null
    ): ThbActiveFormAssist {
        val inferredCats = ThbFormEditParsers.inferPageFormCategories(wikitext, pageTitle)
        val editHintIndex = getEditHintIndex()
        val generalHint = ThbFormEditParsers.resolveCategoryGeneralHint(editHintIndex, inferredCats)

        if (activeCall == null) {
            return ThbActiveFormAssist(
                inferredCategories = inferredCats,
                categoryGeneralHint = generalHint
            )
        }

        val activeParam = activeCall.activeParam
        val paramName = activeParam?.rawKey?.takeIf { !activeParam.isPositional && it.isNotBlank() }
        val paramHint = if (paramName != null) {
            ThbFormEditParsers.resolveEditHint(editHintIndex, paramName, inferredCats)
        } else {
            null
        }

        val existingKeys = activeCall.providedParams
            .filterNot { it.isPositional }
            .map { it.rawKey.trim() }
            .toSet()

        var valueSuggestions: List<ThbResolvedSuggestion> = emptyList()
        var matchedListName: String? = null
        var valueSeparator: String? = null

        if (activeCall.cursorInValue && activeParam != null && paramName != null) {
            val suggestIndex = getSuggestIndex()
            val rule = ThbFormEditParsers.resolveValueSuggestRule(
                index = suggestIndex,
                templateName = activeCall.templateName,
                paramName = paramName,
                activeCategories = inferredCats
            )
            if (rule != null) {
                matchedListName = rule.listName
                valueSeparator = rule.separator
                val rawValueSlice = wikitext.substring(
                    startIndex = activeParam.valueStart.coerceIn(0, wikitext.length),
                    endIndex = activeParam.valueEnd.coerceIn(0, wikitext.length)
                )
                valueSuggestions = if (rule.getFromParams.isNotEmpty()) {
                    ThbFormEditParsers.extractValuesForGetRule(
                        wikitext = wikitext,
                        rule = rule,
                        valueStart = activeParam.valueStart,
                        valueEnd = activeParam.valueEnd
                    )
                } else {
                    val entries = fetchSuggestList(rule.listName)
                    ThbFormEditParsers.filterAndEvaluateSuggestEntries(
                        rule = rule,
                        entries = entries,
                        rawValueText = rawValueSlice,
                        valueStart = activeParam.valueStart,
                        valueEnd = activeParam.valueEnd,
                        existingParams = existingKeys,
                        cursorOffset = cursorOffset
                    )
                }
            }
        }

        return ThbActiveFormAssist(
            inferredCategories = inferredCats,
            activeParamName = paramName,
            activeParamHint = paramHint,
            categoryGeneralHint = generalHint,
            valueSuggestions = valueSuggestions,
            matchedSuggestListName = matchedListName,
            valueSeparator = valueSeparator
        )
    }

    /**
     * Resolves conditional template parameter suggestions from `MediaWiki:Suggest-list-*信息建议`
     * (honoring `:+` and `:-` rules) to enrich parameter-key completion inside THBWiki infobox templates.
     */
    suspend fun suggestConditionalTemplateParams(
        wikitext: String,
        pageTitle: String,
        templateName: String,
        query: String,
        existingParams: Set<String>
    ): List<TemplateParamInfo> {
        val inferredCats = ThbFormEditParsers.inferPageFormCategories(wikitext, pageTitle)
        val suggestIndex = getSuggestIndex()
        val rule = ThbFormEditParsers.resolveTemplateParamSuggestRule(
            index = suggestIndex,
            templateName = templateName,
            activeCategories = inferredCats
        ) ?: return emptyList()
        val entries = fetchSuggestList(rule.listName)
        if (entries.isEmpty()) return emptyList()
        val q = query.trim().lowercase()
        val editHintIndex = getEditHintIndex()
        val out = ArrayList<TemplateParamInfo>()
        for (entry in entries) {
            if (entry.requiredExistingParams.any { it !in existingParams }) continue
            if (entry.forbiddenExistingParams.any { it in existingParams }) continue
            val cleanInsert = entry.insertValue.trim()
            // Extract primary parameter name before `=`
            val primaryKey = cleanInsert.substringBefore('=').trim().removePrefix("|").trim()
            if (primaryKey.isEmpty()) continue
            if (q.isNotEmpty() &&
                !entry.display.lowercase().contains(q) &&
                !primaryKey.lowercase().contains(q) &&
                entry.aliases.none { it.lowercase().contains(q) }
            ) {
                continue
            }
            val hint = ThbFormEditParsers.resolveEditHint(editHintIndex, primaryKey, inferredCats)
            out.add(
                TemplateParamInfo(
                    name = primaryKey,
                    label = entry.display,
                    description = hint?.hintText ?: "THBWiki 表单建议（${rule.listName}）",
                    suggested = true,
                    isAlreadyFilled = primaryKey in existingParams,
                    confidenceLabel = "THBWiki 表单"
                )
            )
        }
        return out
    }

    private suspend fun fetchRawPageContent(
        title: String,
        forceRefresh: Boolean = false
    ): String? {
        return try {
            val root = apiClient.getJson(
                params = mapOf(
                    "action" to "query",
                    "titles" to title,
                    "prop" to "revisions",
                    "rvprop" to "content",
                    "rvslots" to "main",
                    "formatversion" to "2"
                ),
                bypassCache = forceRefresh
            )
            extractFirstPageContent(root)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        private const val DEFINITION_TTL_MS = 24L * 60L * 60L * 1000L
        private const val BOILERPLATE_CONTENT_LRU_CAPACITY = 32
        private const val SUGGEST_LIST_LRU_CAPACITY = 48

        internal fun extractFirstPageContent(root: JsonObject): String? {
            val pages = root["query"]?.jsonObject?.get("pages")?.jsonArray ?: return null
            val first = pages.firstOrNull()?.jsonObject ?: return null
            if (first["missing"]?.jsonPrimitive?.contentOrNull == "true") return null
            val rev = first["revisions"]?.jsonArray?.firstOrNull()?.jsonObject ?: return null
            val slotContent = rev["slots"]?.jsonObject
                ?.get("main")?.jsonObject
                ?.get("content")?.jsonPrimitive?.contentOrNull
            return slotContent ?: rev["content"]?.jsonPrimitive?.contentOrNull
        }
    }
}
