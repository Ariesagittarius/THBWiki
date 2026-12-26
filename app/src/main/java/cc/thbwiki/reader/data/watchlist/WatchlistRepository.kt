package cc.thbwiki.reader.data.watchlist

import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * MediaWiki Watchlist data layer supporting:
 * - `action=query&prop=info&inprop=watched` (per-page watch state lookup)
 * - `action=query&list=watchlist` (recent changes on watched pages, driven by `feedDefaults`)
 * - `action=query&list=watchlistraw` (`wrcontinue` pagination of watched titles)
 * - `POST action=watch` (single/batch watch & unwatch via `AuthRepository` `watch` token + `badtoken` retry)
 * - Reactive in-memory [watchedStates] cache so Article, Editor, and Watchlist screens stay in sync.
 */
class WatchlistRepository(
    private val apiClient: ThbWikiApiClient,
    private val authRepository: AuthRepository
) {
    private val _watchedStates = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val watchedStates: StateFlow<Map<String, Boolean>> = _watchedStates.asStateFlow()

    companion object {
        const val DEFAULT_RAW_PAGE_LIMIT = 100
        const val MAX_TITLES_PER_WATCH_REQUEST = 50

        private const val WL_PROPS = "ids|title|flags|user|userid|comment|timestamp|sizes|loginfo"

        fun normalizeTitleKey(title: String): String =
            title.trim().replace('_', ' ')

        fun parseWatchStatusJson(root: JsonObject, requestedTitle: String): Pair<String, Boolean> {
            val pages = root["query"]?.jsonObject?.get("pages")
            val pageObj = when (pages) {
                is JsonArray -> pages.firstOrNull()?.jsonObject
                is JsonObject -> pages.values.firstOrNull()?.jsonObject
                else -> null
            } ?: return normalizeTitleKey(requestedTitle) to false

            val resolvedTitle = pageObj["title"]?.jsonPrimitive?.contentOrNull
                ?.trim()?.takeIf { it.isNotEmpty() } ?: requestedTitle
            val watchedElem = pageObj["watched"]
            val isWatched = when {
                watchedElem == null -> false
                watchedElem.jsonPrimitive.booleanOrNull != null -> watchedElem.jsonPrimitive.booleanOrNull == true
                else -> true // MediaWiki formatversion=1 uses `"watched": ""` when watched
            }
            return normalizeTitleKey(resolvedTitle) to isWatched
        }

        fun parseWatchlistChangesJson(root: JsonObject): WatchlistChangesPage {
            val list = root["query"]?.jsonObject?.get("watchlist") as? JsonArray
            val items = list?.mapNotNull { elem ->
                val obj = elem.jsonObject
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isBlank()) return@mapNotNull null
                val type = obj["type"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "edit" }
                val isMinor = obj["minor"]?.jsonPrimitive?.booleanOrNull == true ||
                    obj["minor"]?.jsonPrimitive?.contentOrNull == ""
                val isBot = obj["bot"]?.jsonPrimitive?.booleanOrNull == true ||
                    obj["bot"]?.jsonPrimitive?.contentOrNull == ""
                val isNew = type.equals("new", ignoreCase = true) ||
                    obj["new"]?.jsonPrimitive?.booleanOrNull == true
                WatchlistChangeItem(
                    title = title,
                    namespace = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0,
                    pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0,
                    revId = obj["revid"]?.jsonPrimitive?.longOrNull ?: 0L,
                    oldRevId = obj["old_revid"]?.jsonPrimitive?.longOrNull ?: 0L,
                    type = type,
                    timestampIso = obj["timestamp"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    user = obj["user"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    userId = obj["userid"]?.jsonPrimitive?.intOrNull ?: 0,
                    comment = obj["comment"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    oldLen = obj["oldlen"]?.jsonPrimitive?.intOrNull ?: 0,
                    newLen = obj["newlen"]?.jsonPrimitive?.intOrNull ?: 0,
                    isMinor = isMinor,
                    isBot = isBot,
                    isNew = isNew,
                    logType = obj["logtype"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
                    logAction = obj["logaction"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                )
            }.orEmpty()

            val nextContinue = root["continue"]?.jsonObject
                ?.get("wlcontinue")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }

            return WatchlistChangesPage(
                items = items,
                nextContinue = nextContinue
            )
        }

        fun parseWatchlistRawJson(root: JsonObject): WatchlistRawPage {
            // Note: MediaWiki returns `watchlistraw` at the top level of the response (sibling to `continue`),
            // and occasionally under `query.watchlistraw` on customized wrappers — support both cleanly.
            val arr = (root["watchlistraw"] as? JsonArray)
                ?: (root["query"]?.jsonObject?.get("watchlistraw") as? JsonArray)
            val items = arr?.mapNotNull { elem ->
                val obj = elem.jsonObject
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isBlank()) return@mapNotNull null
                WatchlistRawItem(
                    title = title,
                    namespace = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0,
                    changedIso = obj["changed"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                )
            }.orEmpty()

            val nextContinue = root["continue"]?.jsonObject
                ?.get("wrcontinue")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }

            return WatchlistRawPage(
                items = items,
                nextContinue = nextContinue
            )
        }
    }

    suspend fun fetchWatchlistChanges(
        filter: WatchlistChangesFilter = WatchlistChangesFilter(),
        continueToken: String? = null
    ): WatchlistChangesPage {
        val params = linkedMapOf(
            "action" to "query",
            "list" to "watchlist",
            "wlprop" to WL_PROPS,
            "wllimit" to filter.effectiveLimit.toString(),
            "wlend" to filter.computeWlEndIso(),
            "wlallrev" to "1"
        )
        filter.wlShowParam?.let { params["wlshow"] = it }
        if (filter.mainNamespaceOnly) {
            params["wlnamespace"] = "0"
        }
        if (!continueToken.isNullOrBlank()) {
            params["wlcontinue"] = continueToken
        }

        val root = apiClient.getJson(params = params, bypassCache = true)
        checkApiError(root)
        return parseWatchlistChangesJson(root)
    }

    fun clearCachedWatchStates() {
        _watchedStates.value = emptyMap()
    }

    fun recordLocalWatchState(title: String, watched: Boolean) {
        val key = normalizeTitleKey(title)
        if (key.isEmpty()) return
        _watchedStates.update { current ->
            if (current[key] == watched) current else current + (key to watched)
        }
    }

    /**
     * Queries whether the currently authenticated user is watching [title] via
     * `action=query&prop=info&inprop=watched` and updates [watchedStates].
     */
    suspend fun fetchWatchStatus(title: String): Boolean {
        val cleaned = title.trim()
        if (cleaned.isEmpty()) return false
        val root = apiClient.getJson(
            params = mapOf(
                "action" to "query",
                "prop" to "info",
                "inprop" to "watched",
                "titles" to cleaned
            ),
            bypassCache = true
        )
        checkApiError(root)
        val (resolvedKey, isWatched) = parseWatchStatusJson(root, cleaned)
        val requestedKey = normalizeTitleKey(cleaned)
        _watchedStates.update { current ->
            buildMap {
                putAll(current)
                put(requestedKey, isWatched)
                if (resolvedKey.isNotEmpty()) {
                    put(resolvedKey, isWatched)
                }
            }
        }
        return isWatched
    }

    suspend fun fetchWatchlistRaw(
        limit: Int = DEFAULT_RAW_PAGE_LIMIT,
        continueToken: String? = null
    ): WatchlistRawPage {
        val params = linkedMapOf(
            "action" to "query",
            "list" to "watchlistraw",
            "wrlimit" to limit.coerceIn(1, 500).toString(),
            "wrprop" to "changed"
        )
        if (!continueToken.isNullOrBlank()) {
            params["wrcontinue"] = continueToken
        }

        val root = apiClient.getJson(params = params, bypassCache = true)
        checkApiError(root)
        val page = parseWatchlistRawJson(root)
        if (page.items.isNotEmpty()) {
            _watchedStates.update { current ->
                buildMap {
                    putAll(current)
                    for (item in page.items) {
                        val key = normalizeTitleKey(item.title)
                        if (key.isNotEmpty()) put(key, true)
                    }
                }
            }
        }
        return page
    }

    /**
     * Watches one or more [titles] via `POST action=watch` in batches of up to 50 titles,
     * reusing [AuthRepository.executeWithWatchTokenRetry] for silent `badtoken` recovery.
     * Returns the set of titles confirmed watched by MediaWiki.
     */
    suspend fun watchTitles(titles: List<String>): Set<String> =
        mutateWatchStatus(titles = titles, unwatch = false)

    /**
     * Unwatches one or more [titles] via `POST action=watch&unwatch=1` in batches of up to 50 titles,
     * reusing [AuthRepository.executeWithWatchTokenRetry] for silent `badtoken` recovery.
     * Returns the set of titles confirmed unwatched by MediaWiki.
     */
    suspend fun unwatchTitles(titles: List<String>): Set<String> =
        mutateWatchStatus(titles = titles, unwatch = true)

    private suspend fun mutateWatchStatus(
        titles: List<String>,
        unwatch: Boolean
    ): Set<String> {
        val cleaned = titles.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleaned.isEmpty()) return emptySet()

        val confirmed = LinkedHashSet<String>(cleaned.size)
        for (chunk in cleaned.chunked(MAX_TITLES_PER_WATCH_REQUEST)) {
            authRepository.executeWithWatchTokenRetry(requireAuthenticated = true) { watchToken ->
                val form = linkedMapOf(
                    "action" to "watch",
                    "titles" to chunk.joinToString("|"),
                    "token" to watchToken,
                    "assert" to "user"
                )
                if (unwatch) {
                    form["unwatch"] = "1"
                }
                val root = apiClient.postFormJson(form)
                checkApiError(root)
                val watchArr = root["watch"] as? JsonArray
                if (watchArr != null) {
                    for (entry in watchArr) {
                        val obj = entry.jsonObject
                        val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        val flagKey = if (unwatch) "unwatched" else "watched"
                        val ok = obj[flagKey]?.jsonPrimitive?.booleanOrNull == true ||
                            obj.containsKey(flagKey)
                        if (title.isNotBlank() && ok) {
                            confirmed += title
                        }
                    }
                } else {
                    confirmed.addAll(chunk)
                }
            }
        }
        if (confirmed.isNotEmpty()) {
            val targetWatched = !unwatch
            _watchedStates.update { current ->
                buildMap {
                    putAll(current)
                    for (title in cleaned) {
                        val k = normalizeTitleKey(title)
                        if (k.isNotEmpty()) put(k, targetWatched)
                    }
                    for (title in confirmed) {
                        val k = normalizeTitleKey(title)
                        if (k.isNotEmpty()) put(k, targetWatched)
                    }
                }
            }
        }
        return confirmed
    }

    private fun checkApiError(root: JsonObject) {
        val err = root["error"]?.jsonObject ?: return
        val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
        throw MediaWikiApiException(
            code = code.ifBlank { "api_error" },
            info = info.ifBlank { "监视列表请求失败" }
        )
    }
}
