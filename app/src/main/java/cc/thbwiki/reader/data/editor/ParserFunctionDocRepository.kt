package cc.thbwiki.reader.data.editor

import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Persistence contract for locally cached parser function documentation (zero bundled assets).
 */
interface ParserFunctionDocCacheStore {
    suspend fun read(siteKey: String): CachedParserFunctionDocBundle?
    suspend fun write(siteKey: String, bundle: CachedParserFunctionDocBundle)
    suspend fun delete(siteKey: String)
}

class InMemoryParserFunctionDocCacheStore : ParserFunctionDocCacheStore {
    private val map = ConcurrentHashMap<String, CachedParserFunctionDocBundle>()
    override suspend fun read(siteKey: String): CachedParserFunctionDocBundle? = map[siteKey]
    override suspend fun write(siteKey: String, bundle: CachedParserFunctionDocBundle) {
        map[siteKey] = bundle
    }
    override suspend fun delete(siteKey: String) {
        map.remove(siteKey)
    }
}

class FileParserFunctionDocCacheStore(
    private val cacheFile: File,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
) : ParserFunctionDocCacheStore {

    @Serializable
    private data class CachedBundleMap(
        val entries: Map<String, CachedParserFunctionDocBundle> = emptyMap()
    )

    private val mutex = Mutex()

    override suspend fun read(siteKey: String): CachedParserFunctionDocBundle? = withContext(Dispatchers.IO) {
        mutex.withLock {
            readMapUnsafe().entries[siteKey]?.takeIf {
                it.schemaVersion in 1..CachedParserFunctionDocBundle.CURRENT_SCHEMA_VERSION
            }
        }
    }

    override suspend fun write(siteKey: String, bundle: CachedParserFunctionDocBundle) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = readMapUnsafe().entries.toMutableMap()
            current[siteKey] = bundle
            runCatching {
                cacheFile.parentFile?.mkdirs()
                cacheFile.writeText(json.encodeToString(CachedBundleMap(current)), Charsets.UTF_8)
            }
        }
        Unit
    }

    override suspend fun delete(siteKey: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = readMapUnsafe().entries.toMutableMap()
            if (current.remove(siteKey) != null) {
                runCatching {
                    if (current.isEmpty()) {
                        cacheFile.delete()
                    } else {
                        cacheFile.writeText(json.encodeToString(CachedBundleMap(current)), Charsets.UTF_8)
                    }
                }
            }
        }
        Unit
    }

    private fun readMapUnsafe(): CachedBundleMap {
        if (!cacheFile.exists()) return CachedBundleMap()
        return runCatching {
            json.decodeFromString<CachedBundleMap>(cacheFile.readText(Charsets.UTF_8))
        }.getOrDefault(CachedBundleMap())
    }
}

/**
 * On-demand local documentation cache and revision-based update checker for THBWiki parser functions
 * (`帮助:解析函数` + its `{{#lsth:...}}` sub-help pages).
 */
class ParserFunctionDocRepository(
    private val apiClient: ThbWikiApiClient,
    private val cacheStore: ParserFunctionDocCacheStore = InMemoryParserFunctionDocCacheStore(),
    private val siteKeyProvider: () -> String = { ThbWikiSiteConfig.PRIMARY_HOST },
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val opMutex = Mutex()
    private val _status = MutableStateFlow(ParserFunctionDocStatus())
    val status: StateFlow<ParserFunctionDocStatus> = _status.asStateFlow()

    @Volatile
    private var lookupIndex: Map<String, ParserFunctionDocEntry> = emptyMap()

    @Volatile
    private var loadedSiteKey: String? = null

    /**
     * Loads any existing disk cache into memory without issuing network requests.
     */
    suspend fun ensureLoaded(): CachedParserFunctionDocBundle? {
        val siteKey = siteKeyProvider()
        if (loadedSiteKey == siteKey && _status.value.cachedBundle != null) {
            return _status.value.cachedBundle
        }
        val disk = try {
            cacheStore.read(siteKey)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        loadedSiteKey = siteKey
        if (disk != null) {
            lookupIndex = ParserFunctionDocParser.buildLookupIndex(disk.entries)
            _status.update {
                it.copy(
                    cachedBundle = disk,
                    errorMessage = null
                )
            }
        } else {
            lookupIndex = emptyMap()
            _status.update {
                it.copy(
                    cachedBundle = null,
                    updateAvailable = false,
                    remoteRevId = null,
                    remoteRevTimestamp = null
                )
            }
        }
        return disk
    }

    /**
     * Fetches the latest `帮助:解析函数` page, batch-fetches any referenced `{{#lsth:...}}`
     * sub-pages, parses all entries off the main thread, and persists the bundle locally.
     */
    suspend fun downloadLatest(
        magicWordsAliases: Map<String, List<String>> = emptyMap()
    ): Result<CachedParserFunctionDocBundle> = opMutex.withLock {
        val siteKey = siteKeyProvider()
        _status.update { it.copy(isLoading = true, errorMessage = null) }
        try {
            // 1. Primary path: MediaWiki action=parse expands all {{#lsth:...}} transclusions
            //    server-side and preserves full HTML (syntaxhighlight blocks, inline <code>, links, tables).
            val parseRoot = runCatching {
                apiClient.getJson(
                    params = mapOf(
                        "action" to "parse",
                        "page" to ParserFunctionDocEntry.DEFAULT_DOC_TITLE,
                        "prop" to "text|revid",
                        "redirects" to "1",
                        "disableeditsection" to "1",
                        "formatversion" to "2"
                    ),
                    bypassCache = true
                )
            }.getOrNull()

            val parseObj = parseRoot?.get("parse")?.jsonObject
            val parsedHtml = parseObj?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty()
            val parsedRevId = parseObj?.get("revid")?.jsonPrimitive?.longOrNull ?: 0L

            var finalRevId = parsedRevId
            var finalTimestamp = ""
            var subRevIds = LinkedHashMap<String, Long>()

            val entries = if (parsedHtml.isNotBlank()) {
                // Best-effort lightweight timestamp lookup
                runCatching {
                    val revRoot = apiClient.getJson(
                        params = mapOf(
                            "action" to "query",
                            "prop" to "revisions",
                            "rvprop" to "ids|timestamp",
                            "titles" to ParserFunctionDocEntry.DEFAULT_DOC_TITLE,
                            "redirects" to "1",
                            "formatversion" to "2"
                        ),
                        bypassCache = true
                    )
                    val mainRev = extractPagesRevOnly(revRoot).values.firstOrNull()
                    if (mainRev != null) {
                        if (finalRevId <= 0L) finalRevId = mainRev.revId
                        finalTimestamp = mainRev.timestamp
                    }
                }
                withContext(Dispatchers.Default) {
                    ParserFunctionDocParser.parseFromRenderedHtml(
                        html = parsedHtml,
                        sourceTitle = ParserFunctionDocEntry.DEFAULT_DOC_TITLE,
                        magicWordsAliases = magicWordsAliases
                    )
                }
            } else {
                emptyList()
            }

            val resolvedEntries = if (entries.isNotEmpty()) {
                entries
            } else {
                // Fallback path: raw wikitext + {{#lsth:...}} client expansion
                val mainRoot = apiClient.getJson(
                    params = mapOf(
                        "action" to "query",
                        "prop" to "revisions",
                        "rvprop" to "ids|timestamp|content",
                        "rvslots" to "main",
                        "titles" to ParserFunctionDocEntry.DEFAULT_DOC_TITLE,
                        "redirects" to "1",
                        "formatversion" to "2"
                    ),
                    bypassCache = true
                )
                val mainPage = extractPagesWithContent(mainRoot).firstOrNull()
                    ?: throw IllegalStateException("未找到「${ParserFunctionDocEntry.DEFAULT_DOC_TITLE}」页面内容")
                finalRevId = mainPage.revId
                finalTimestamp = mainPage.timestamp

                val lsthPages = ParserFunctionDocParser.extractLsthPages(mainPage.content)
                val subContents = LinkedHashMap<String, String>()
                if (lsthPages.isNotEmpty()) {
                    for (chunk in lsthPages.toList().chunked(20)) {
                        runCatching {
                            val subRoot = apiClient.getJson(
                                params = mapOf(
                                    "action" to "query",
                                    "prop" to "revisions",
                                    "rvprop" to "ids|timestamp|content",
                                    "rvslots" to "main",
                                    "titles" to chunk.joinToString("|"),
                                    "redirects" to "1",
                                    "formatversion" to "2"
                                ),
                                bypassCache = true
                            )
                            for (p in extractPagesWithContent(subRoot)) {
                                subContents[p.title] = p.content
                                if (p.revId > 0L) subRevIds[p.title] = p.revId
                            }
                        }
                    }
                }
                withContext(Dispatchers.Default) {
                    val expanded = ParserFunctionDocParser.expandLsthTransclusions(mainPage.content, subContents)
                    ParserFunctionDocParser.parse(
                        expandedWikitext = expanded,
                        sourceTitle = ParserFunctionDocEntry.DEFAULT_DOC_TITLE,
                        magicWordsAliases = magicWordsAliases
                    )
                }
            }

            val bundle = CachedParserFunctionDocBundle(
                schemaVersion = CachedParserFunctionDocBundle.CURRENT_SCHEMA_VERSION,
                sourceTitle = ParserFunctionDocEntry.DEFAULT_DOC_TITLE,
                revId = finalRevId,
                revTimestamp = finalTimestamp,
                subPageRevIds = subRevIds,
                fetchedAtMs = nowMsProvider(),
                entries = resolvedEntries
            )
            cacheStore.write(siteKey, bundle)
            loadedSiteKey = siteKey
            lookupIndex = ParserFunctionDocParser.buildLookupIndex(resolvedEntries)
            _status.update {
                it.copy(
                    isLoading = false,
                    cachedBundle = bundle,
                    remoteRevId = finalRevId,
                    remoteRevTimestamp = finalTimestamp,
                    updateAvailable = false,
                    lastCheckMs = nowMsProvider(),
                    errorMessage = null
                )
            }
            Result.success(bundle)
        } catch (e: CancellationException) {
            _status.update { it.copy(isLoading = false) }
            throw e
        } catch (t: Throwable) {
            val msg = NetworkErrorFormatter.format(t, "解析函数文档").toCompactMessage()
            _status.update { it.copy(isLoading = false, errorMessage = msg) }
            Result.failure(t)
        }
    }

    /**
     * Lightweight revision check (`rvprop=ids|timestamp`, ~300 bytes) against `帮助:解析函数`
     * and cached sub-pages. Only runs if a local cache exists; respects 24h throttle unless [force].
     */
    suspend fun checkForUpdates(force: Boolean = false): Result<Boolean> {
        val bundle = ensureLoaded() ?: return Result.success(false)
        val now = nowMsProvider()
        if (!force && now - _status.value.lastCheckMs < UPDATE_CHECK_INTERVAL_MS) {
            return Result.success(_status.value.updateAvailable)
        }
        return opMutex.withLock {
            _status.update { it.copy(isCheckingUpdate = true, errorMessage = null) }
            try {
                val titlesToCheck = buildList {
                    add(bundle.sourceTitle)
                    addAll(bundle.subPageRevIds.keys)
                }.distinct().take(25)

                val root = apiClient.getJson(
                    params = mapOf(
                        "action" to "query",
                        "prop" to "revisions",
                        "rvprop" to "ids|timestamp",
                        "titles" to titlesToCheck.joinToString("|"),
                        "redirects" to "1",
                        "formatversion" to "2"
                    ),
                    bypassCache = true
                )
                val revMap = extractPagesRevOnly(root)
                val mainRemote = revMap[bundle.sourceTitle]
                    ?: revMap.values.firstOrNull()
                val mainChanged = mainRemote != null && mainRemote.revId > 0L && mainRemote.revId != bundle.revId
                val subChanged = bundle.subPageRevIds.any { (title, cachedRev) ->
                    val remote = revMap[title]
                    remote != null && remote.revId > 0L && remote.revId != cachedRev
                }
                val schemaUpgradeNeeded = bundle.schemaVersion < CachedParserFunctionDocBundle.CURRENT_SCHEMA_VERSION
                val hasUpdate = mainChanged || subChanged || schemaUpgradeNeeded

                _status.update {
                    it.copy(
                        isCheckingUpdate = false,
                        remoteRevId = mainRemote?.revId ?: it.remoteRevId,
                        remoteRevTimestamp = mainRemote?.timestamp ?: it.remoteRevTimestamp,
                        updateAvailable = hasUpdate,
                        lastCheckMs = nowMsProvider(),
                        errorMessage = null
                    )
                }
                Result.success(hasUpdate)
            } catch (e: CancellationException) {
                _status.update { it.copy(isCheckingUpdate = false) }
                throw e
            } catch (t: Throwable) {
                _status.update {
                    it.copy(
                        isCheckingUpdate = false,
                        errorMessage = if (force) NetworkErrorFormatter.format(t, "检查更新").toCompactMessage() else it.errorMessage
                    )
                }
                Result.failure(t)
            }
        }
    }

    suspend fun clearCache() = opMutex.withLock {
        val siteKey = siteKeyProvider()
        cacheStore.delete(siteKey)
        lookupIndex = emptyMap()
        _status.update {
            ParserFunctionDocStatus()
        }
    }

    /**
     * O(1) in-memory lookup by raw parser function name (e.g. `"#arraymap"`, `"arraymap"`, `"color"`).
     */
    fun lookup(rawName: String): ParserFunctionDocEntry? {
        val key = rawName.trim().removeSuffix(":").trim().lowercase()
        if (key.isEmpty()) return null
        return lookupIndex[key] ?: lookupIndex[key.removePrefix("#")]
    }

    /**
     * Prefix + substring search across cached parser functions for editor completion.
     */
    fun searchCached(query: String, limit: Int = 12): List<ParserFunctionDocEntry> {
        val entries = _status.value.cachedBundle?.entries ?: return emptyList()
        val q = query.trim().removePrefix("#").lowercase()
        if (q.isEmpty()) {
            return entries.filter { it.summary.isNotBlank() || it.syntax.isNotBlank() }.take(limit)
        }
        val prefixHits = mutableListOf<ParserFunctionDocEntry>()
        val containsHits = mutableListOf<ParserFunctionDocEntry>()
        for (entry in entries) {
            val name = entry.canonicalName.lowercase()
            val aliasHit = entry.aliases.any { it.removePrefix("#").lowercase().startsWith(q) }
            when {
                name.startsWith(q) || aliasHit -> prefixHits.add(entry)
                name.contains(q) -> containsHits.add(entry)
            }
        }
        return (prefixHits + containsHits).take(limit)
    }

    private data class FetchedPage(
        val title: String,
        val revId: Long,
        val timestamp: String,
        val content: String
    )

    private fun extractPagesWithContent(root: JsonObject): List<FetchedPage> {
        val pages = root["query"]?.jsonObject?.get("pages")?.jsonArray ?: return emptyList()
        val out = ArrayList<FetchedPage>(pages.size)
        for (elem in pages) {
            val obj = elem.jsonObject
            if (obj["missing"]?.jsonPrimitive?.contentOrNull == "true") continue
            val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim() ?: continue
            val rev = obj["revisions"]?.jsonArray?.firstOrNull()?.jsonObject ?: continue
            val revId = rev["revid"]?.jsonPrimitive?.longOrNull ?: 0L
            val ts = rev["timestamp"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val content = rev["slots"]?.jsonObject?.get("main")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
                ?: rev["content"]?.jsonPrimitive?.contentOrNull
                ?: continue
            out.add(FetchedPage(title = title, revId = revId, timestamp = ts, content = content))
        }
        return out
    }

    private fun extractPagesRevOnly(root: JsonObject): Map<String, FetchedPage> {
        val pages = root["query"]?.jsonObject?.get("pages")?.jsonArray ?: return emptyMap()
        val out = LinkedHashMap<String, FetchedPage>(pages.size)
        for (elem in pages) {
            val obj = elem.jsonObject
            val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim() ?: continue
            val rev = obj["revisions"]?.jsonArray?.firstOrNull()?.jsonObject ?: continue
            val revId = rev["revid"]?.jsonPrimitive?.longOrNull ?: 0L
            val ts = rev["timestamp"]?.jsonPrimitive?.contentOrNull.orEmpty()
            out[title] = FetchedPage(title = title, revId = revId, timestamp = ts, content = "")
        }
        return out
    }

    companion object {
        const val UPDATE_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
    }
}
