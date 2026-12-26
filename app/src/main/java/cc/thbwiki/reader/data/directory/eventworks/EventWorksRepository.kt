package cc.thbwiki.reader.data.directory.eventworks

import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Decoupled SMW `action=ask` repository & in-memory cache for THBWiki Event Works directories
 * (`展会作品列表`, `展会同人志列表`, `展会专辑列表`).
 *
 * Uses `kotlinx.serialization.json` exclusively so all parsing logic is 100% pure-JVM unit-testable.
 */
object EventWorksRepository {

    const val DEFAULT_EVENTS_PAGE_SIZE = 500
    const val DEFAULT_WORKS_PAGE_SIZE = 60
    private const val IMAGEINFO_BATCH_SIZE = 45

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val fallbackHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    // In-memory caches
    private val eventsLock = Any()
    private var cachedEvents: List<EventSummary> = emptyList()
    private var cachedEventsNextOffset: Int? = 0

    private val eventInfoCache = ConcurrentHashMap<String, EventSummary>()
    private val redirectResolveCache = ConcurrentHashMap<String, String>()
    private val coverThumbCache = ConcurrentHashMap<String, String>()

    internal data class CachedWorksBucket(
        val items: List<EventWorkItem>,
        val nextOffset: Int?
    ) {
        val hasMore: Boolean get() = nextOffset != null
    }

    private val worksCache = ConcurrentHashMap<Pair<String, EventWorkCategory>, CachedWorksBucket>()

    fun getCachedEventsSnapshot(): EventListPage = synchronized(eventsLock) {
        EventListPage(
            events = cachedEvents,
            nextOffset = if (cachedEvents.isEmpty() && cachedEventsNextOffset == 0) 0 else cachedEventsNextOffset
        )
    }

    fun getCachedEventInfo(eventId: String): EventSummary? {
        val norm = normalizeEventId(eventId) ?: return null
        return eventInfoCache[norm] ?: synchronized(eventsLock) {
            cachedEvents.firstOrNull { it.eventId.equals(norm, ignoreCase = true) }
        }
    }

    internal fun getCachedWorks(eventId: String, category: EventWorkCategory): CachedWorksBucket? {
        val norm = normalizeEventId(eventId) ?: return null
        return worksCache[norm to category]
    }

    fun clearMemoryCachesForTest() {
        synchronized(eventsLock) {
            cachedEvents = emptyList()
            cachedEventsNextOffset = 0
        }
        eventInfoCache.clear()
        redirectResolveCache.clear()
        coverThumbCache.clear()
        worksCache.clear()
    }

    /**
     * Normalizes an `?e=` event subobject parameter (plus optional URL fragment when `#` wasn't percent-encoded).
     * Examples:
     * - `"Comic_Market#105"` -> `"Comic Market#105"`
     * - `"Comic+Market%23105"` -> `"Comic Market#105"`
     * - `rawEventParam = "Comic Market", fragment = "105"` -> `"Comic Market#105"`
     */
    fun normalizeEventId(rawEventParam: String?, fragment: String? = null): String? {
        val raw = rawEventParam?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val decoded = if (raw.contains('%') || raw.contains('+')) {
            runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
        } else {
            raw
        }
        var cleaned = decoded.replace('_', ' ').replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) return null
        if (!cleaned.contains('#')) {
            val cleanFrag = fragment?.trim()?.replace('_', ' ').orEmpty()
            if (cleanFrag.isNotEmpty() && !cleanFrag.equals("filter", ignoreCase = true)) {
                cleaned = "$cleaned#$cleanFrag"
            }
        }
        return cleaned
    }

    /**
     * Fetches the next page of events from SMW (`limit=500`, sorted by `展会日期 desc`).
     */
    suspend fun fetchEventsPage(
        loadMore: Boolean = false,
        forceRefresh: Boolean = false,
        client: OkHttpClient? = null
    ): Result<EventListPage> {
        val targetOffset: Int = synchronized(eventsLock) {
            if (!forceRefresh && !loadMore && cachedEvents.isNotEmpty()) {
                return Result.success(EventListPage(cachedEvents, cachedEventsNextOffset))
            }
            if (forceRefresh) {
                0
            } else if (loadMore) {
                cachedEventsNextOffset ?: return Result.success(EventListPage(cachedEvents, null))
            } else {
                0
            }
        }

        return withContext(Dispatchers.IO) {
            runCatching {
                val query = buildEventsListAskQuery(limit = DEFAULT_EVENTS_PAGE_SIZE, offset = targetOffset)
                val body = executeAskRaw(query, client ?: fallbackHttpClient)
                val page = parseEventsAskJson(body)
                synchronized(eventsLock) {
                    val merged = if (targetOffset == 0) {
                        page.events
                    } else {
                        val seen = LinkedHashSet<String>(cachedEvents.size + page.events.size)
                        val out = ArrayList<EventSummary>(cachedEvents.size + page.events.size)
                        for (ev in cachedEvents) {
                            if (seen.add(ev.eventId)) out += ev
                        }
                        for (ev in page.events) {
                            if (seen.add(ev.eventId)) out += ev
                        }
                        out
                    }
                    merged.forEach { ev -> eventInfoCache[ev.eventId] = ev }
                    cachedEvents = merged
                    cachedEventsNextOffset = page.nextOffset
                    EventListPage(events = merged, nextOffset = page.nextOffset)
                }
            }
        }
    }

    /**
     * Online SMW search for older or arbitrarily named events beyond the first cached page.
     */
    suspend fun searchEventsOnline(
        keyword: String,
        limit: Int = 50,
        client: OkHttpClient? = null
    ): Result<List<EventSummary>> {
        val clean = keyword.trim()
        if (clean.isEmpty()) return Result.success(emptyList())
        return withContext(Dispatchers.IO) {
            runCatching {
                val escaped = sanitizeSmwValue(clean)
                val query = "[[-发售展会::+]][[展会名称::~*$escaped*]]|?展会名称|?展会译名|?展会日期|?地点|?摊位数|sort=展会日期|order=desc|limit=$limit"
                val body = executeAskRaw(query, client ?: fallbackHttpClient)
                val parsed = parseEventsAskJson(body).events
                parsed.forEach { ev -> eventInfoCache[ev.eventId] = ev }
                parsed
            }
        }
    }

    /**
     * Fetches authoritative metadata for a single event subobject (resolving base-page redirects if needed).
     */
    suspend fun fetchEventInfo(
        rawEventId: String,
        forceRefresh: Boolean = false,
        client: OkHttpClient? = null
    ): Result<EventSummary> {
        val norm = normalizeEventId(rawEventId)
            ?: return Result.failure(IllegalArgumentException("展会标识不能为空"))
        val effectiveId = redirectResolveCache[norm] ?: norm
        if (!forceRefresh) {
            eventInfoCache[effectiveId]?.let { cached ->
                // Prefer entries that already carry location/date metadata when available
                if (cached.dateIso.isNotBlank() || cached.location.isNotBlank() || cached.boothCount != null) {
                    return Result.success(cached)
                }
            }
        }

        val http = client ?: fallbackHttpClient
        return withContext(Dispatchers.IO) {
            runCatching {
                val primary = querySingleEventInfo(effectiveId, http)
                if (primary != null) {
                    eventInfoCache[primary.eventId] = primary
                    eventInfoCache[norm] = primary
                    return@runCatching primary
                }

                // Fallback: resolve base page redirect (mirrors online `{{#redirect:...}}#subobject`)
                val basePage = effectiveId.substringBefore('#').trim()
                val suffix = effectiveId.substringAfter('#', "").trim()
                val redirectedBase = resolvePageRedirect(basePage, http)
                if (!redirectedBase.isNullOrBlank() && !redirectedBase.equals(basePage, ignoreCase = true)) {
                    val resolvedId = if (suffix.isNotEmpty()) "$redirectedBase#$suffix" else redirectedBase
                    redirectResolveCache[norm] = resolvedId
                    val retried = querySingleEventInfo(resolvedId, http)
                    if (retried != null) {
                        eventInfoCache[retried.eventId] = retried
                        eventInfoCache[norm] = retried
                        return@runCatching retried
                    }
                }

                // Construct graceful synthetic summary so works query can still run
                EventSummary(
                    eventId = effectiveId,
                    pageTitle = basePage.ifBlank { effectiveId },
                    name = effectiveId.replace('#', ' ')
                )
            }
        }
    }

    /**
     * Fetches paginated works for `(eventId, category)` via SMW `action=ask` (`limit=60`)
     * and resolves cover thumbnails in a single batched `action=query&prop=imageinfo` call.
     */
    internal suspend fun fetchWorksPage(
        rawEventId: String,
        category: EventWorkCategory,
        loadMore: Boolean = false,
        forceRefresh: Boolean = false,
        pageSize: Int = DEFAULT_WORKS_PAGE_SIZE,
        client: OkHttpClient? = null
    ): Result<CachedWorksBucket> {
        val norm = normalizeEventId(rawEventId)
            ?: return Result.failure(IllegalArgumentException("展会标识不能为空"))
        val effectiveEventId = redirectResolveCache[norm] ?: norm
        val cacheKey = effectiveEventId to category
        val existing = worksCache[cacheKey]

        if (!forceRefresh && !loadMore && existing != null) {
            return Result.success(existing)
        }
        val offset = when {
            forceRefresh -> 0
            loadMore -> existing?.nextOffset ?: return Result.success(existing ?: CachedWorksBucket(emptyList(), null))
            else -> 0
        }

        val http = client ?: fallbackHttpClient
        return withContext(Dispatchers.IO) {
            runCatching {
                val query = buildWorksAskQuery(
                    eventId = effectiveEventId,
                    category = category,
                    limit = pageSize,
                    offset = offset
                )
                val body = executeAskRaw(query, http)
                val page = parseWorksAskJson(body, category)

                // Batch-resolve missing cover thumbnails in one fast MediaWiki imageinfo call
                val missingCoverTitles = page.items
                    .mapNotNull { it.coverFileTitle }
                    .distinct()
                    .filter { !coverThumbCache.containsKey(it) }

                if (missingCoverTitles.isNotEmpty()) {
                    runCatching {
                        resolveCoverThumbnails(missingCoverTitles, http)
                    }
                }

                val enrichedItems = page.items.map { item ->
                    val thumb = item.coverFileTitle?.let { coverThumbCache[it] } ?: item.coverThumbUrl
                    if (thumb != null && thumb != item.coverThumbUrl) item.copy(coverThumbUrl = thumb) else item
                }

                val combinedItems = if (offset == 0 || existing == null) {
                    enrichedItems
                } else {
                    val seen = HashSet<String>(existing.items.size + enrichedItems.size)
                    val out = ArrayList<EventWorkItem>(existing.items.size + enrichedItems.size)
                    for (it in existing.items) {
                        if (seen.add(it.pageTitle)) out += it
                    }
                    for (it in enrichedItems) {
                        if (seen.add(it.pageTitle)) out += it
                    }
                    out
                }

                val bucket = CachedWorksBucket(
                    items = combinedItems,
                    nextOffset = page.nextOffset
                )
                worksCache[cacheKey] = bucket
                bucket
            }
        }
    }

    // -------------------------------------------------------------------------
    // SMW Query Builders (exposed internal for deterministic JVM testing)
    // -------------------------------------------------------------------------

    internal fun buildEventsListAskQuery(
        limit: Int = DEFAULT_EVENTS_PAGE_SIZE,
        offset: Int = 0
    ): String {
        val base = "[[-发售展会::+]][[展会名称::+]]|?展会名称|?展会译名|?展会日期|?地点|?摊位数|sort=展会日期|order=desc|limit=$limit"
        return if (offset > 0) "$base|offset=$offset" else base
    }

    internal fun buildSingleEventInfoAskQuery(eventId: String): String {
        val safe = sanitizeSmwValue(eventId)
        return "[[$safe]]|?展会名称|?展会译名|?展会日期|?地点|?摊位数|limit=1"
    }

    internal fun buildWorksAskQuery(
        eventId: String,
        category: EventWorkCategory,
        limit: Int = DEFAULT_WORKS_PAGE_SIZE,
        offset: Int = 0
    ): String {
        val safeEvent = sanitizeSmwValue(eventId)
        val printouts = when (category) {
            EventWorkCategory.SOFTWARE ->
                "|?软件名称|?软件译名|?封面图片|?制作方|?系列编号|?游戏类型|?软件类型|?发售价格|?官网页面|sort=制作方"
            EventWorkCategory.DOUJINSHI ->
                "|?同人志名称|?同人志译名|?封面图片|?制作方|?尺寸|?同人志类型|?年龄限制|?页数|?发售价格|?官网页面|sort=制作方"
            EventWorkCategory.ALBUM ->
                "|?专辑名称|?专辑译名|?封面图片|?制作方|?系列编号|?专辑类型|?专辑音轨数|?专辑碟数|?发售价格|?官网页面|sort=制作方"
            EventWorkCategory.VIDEO ->
                "|?视频名称|?视频译名|?封面图片|?制作方|?系列编号|?发售价格|?官网页面|sort=制作方"
        }
        val offsetClause = if (offset > 0) "|offset=$offset" else ""
        return "[[发售展会::$safeEvent]][[分类:${category.smwCategory}]]$printouts|limit=$limit$offsetClause"
    }

    // -------------------------------------------------------------------------
    // Pure JSON & Field Parsers (100% pure JVM, zero Android framework deps)
    // -------------------------------------------------------------------------

    internal fun parseEventsAskJson(jsonText: String): EventListPage {
        if (jsonText.isBlank()) return EventListPage(emptyList(), null)
        val root = runCatching { json.parseToJsonElement(jsonText) as? JsonObject }.getOrNull()
            ?: return EventListPage(emptyList(), null)
        val nextOffset = root["query-continue-offset"]?.jsonPrimitive?.intOrNull
        val results = root["query"]?.jsonObject?.get("results") as? JsonArray
            ?: return EventListPage(emptyList(), nextOffset)

        val events = ArrayList<EventSummary>(results.size)
        for (entry in results) {
            val wrapper = entry as? JsonObject ?: continue
            val key = wrapper.keys.firstOrNull() ?: continue
            val body = wrapper[key] as? JsonObject ?: continue
            val fullText = body["fulltext"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { key }
            val pageTitle = fullText.substringBefore('#').trim().ifBlank { fullText }
            val printouts = body["printouts"] as? JsonObject

            val name = printouts?.firstString("展会名称").orEmpty().ifBlank { fullText.replace('#', ' ') }
            val translatedName = printouts?.firstString("展会译名").orEmpty()
            val dateIso = printouts?.firstDateIso("展会日期").orEmpty()
            val location = printouts?.firstString("地点").orEmpty()
            val boothCount = printouts?.firstInt("摊位数")

            events += EventSummary(
                eventId = fullText,
                pageTitle = pageTitle,
                name = name,
                translatedName = translatedName,
                dateIso = dateIso,
                location = location,
                boothCount = boothCount
            )
        }
        return EventListPage(events = events, nextOffset = nextOffset)
    }

    internal fun parseWorksAskJson(
        jsonText: String,
        category: EventWorkCategory
    ): EventWorksPage {
        if (jsonText.isBlank()) return EventWorksPage(emptyList(), null)
        val root = runCatching { json.parseToJsonElement(jsonText) as? JsonObject }.getOrNull()
            ?: return EventWorksPage(emptyList(), null)
        val nextOffset = root["query-continue-offset"]?.jsonPrimitive?.intOrNull
        val results = root["query"]?.jsonObject?.get("results") as? JsonArray
            ?: return EventWorksPage(emptyList(), nextOffset)

        val items = ArrayList<EventWorkItem>(results.size)
        for (entry in results) {
            val wrapper = entry as? JsonObject ?: continue
            val key = wrapper.keys.firstOrNull() ?: continue
            val body = wrapper[key] as? JsonObject ?: continue
            val fullText = body["fulltext"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { key }
            val pageTitle = fullText.substringBefore('#').trim().ifBlank { fullText }
            val p = body["printouts"] as? JsonObject

            val (nameProp, transProp) = when (category) {
                EventWorkCategory.SOFTWARE -> "软件名称" to "软件译名"
                EventWorkCategory.DOUJINSHI -> "同人志名称" to "同人志译名"
                EventWorkCategory.ALBUM -> "专辑名称" to "专辑译名"
                EventWorkCategory.VIDEO -> "视频名称" to "视频译名"
            }

            val title = p?.firstString(nameProp).orEmpty().ifBlank { pageTitle }
            val translatedTitle = p?.firstString(transProp).orEmpty()
            val circles = p?.allPageTitles("制作方").orEmpty()
            val catalogNumber = p?.firstString("系列编号").orEmpty()
            val coverFileTitle = p?.allPageTitles("封面图片")?.firstOrNull()
                ?.takeIf { it.isNotBlank() }

            val rawTypes = when (category) {
                EventWorkCategory.SOFTWARE ->
                    (p?.allStrings("游戏类型").orEmpty() + p?.allStrings("软件类型").orEmpty()).distinct()
                EventWorkCategory.DOUJINSHI ->
                    p?.allStrings("同人志类型").orEmpty()
                EventWorkCategory.ALBUM ->
                    p?.allStrings("专辑类型").orEmpty()
                EventWorkCategory.VIDEO ->
                    emptyList()
            }

            val ageRating = p?.firstString("年龄限制").orEmpty()
            val size = p?.firstString("尺寸").orEmpty()
            val pages = p?.firstInt("页数")?.takeIf { it > 0 }
            val trackCount = p?.firstInt("专辑音轨数")?.takeIf { it > 0 }
            val discCount = p?.firstInt("专辑碟数")?.takeIf { it > 0 }

            val prices = p?.allStrings("发售价格")
                ?.mapNotNull(::parsePriceValue)
                ?.distinct()
                .orEmpty()

            val officialLinks = p?.allStrings("官网页面")
                ?.mapNotNull(::parseOfficialLinkValue)
                ?.distinctBy { it.url }
                .orEmpty()

            items += EventWorkItem(
                pageTitle = pageTitle,
                title = title,
                translatedTitle = translatedTitle,
                category = category,
                circles = circles,
                catalogNumber = catalogNumber,
                types = rawTypes,
                ageRating = ageRating,
                size = size,
                pages = pages,
                trackCount = trackCount,
                discCount = discCount,
                prices = prices,
                officialLinks = officialLinks,
                coverFileTitle = coverFileTitle
            )
        }
        return EventWorksPage(items = items, nextOffset = nextOffset)
    }

    /**
     * Parses THBWiki SMW `_pri` custom price strings into clean Chinese display text:
     * - `"JPY 00001500.00"` -> `"1500日元"`
     * - `"JPY 00000000.00"` -> `"免费"`
     * - `"CNY 00000045.50"` -> `"45.5元"`
     * - `"J 0 00000000.00"` / `"C 0 00000000.00"` / `"U 0 00000000.00"` (unset sentinel) -> `null`
     */
    internal fun parsePriceValue(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        // Single-letter zero-sentinel emitted by THBWiki's SMW `_pri` when price is omitted (`J 0 00000000.00`)
        if (SMW_UNSET_PRICE_REGEX.matches(trimmed)) return null

        val match = SMW_PRICE_REGEX.matchEntire(trimmed)
        if (match != null) {
            val code = match.groupValues[1].uppercase()
            val amount = match.groupValues[2].toDoubleOrNull() ?: return null
            if (amount <= 0.0001) return "免费"
            val formattedNum = if (amount % 1.0 == 0.0) {
                amount.toLong().toString()
            } else {
                String.format(java.util.Locale.US, "%.2f", amount).trimEnd('0').trimEnd('.')
            }
            val unit = when (code) {
                "JPY" -> "日元"
                "CNY", "RMB" -> "元"
                "USD" -> "美元"
                "TWD" -> "新台币"
                "HKD" -> "港币"
                "EUR" -> "欧元"
                "GBP" -> "英镑"
                "KRW" -> "韩元"
                else -> " $code"
            }
            return "$formattedNum$unit"
        }

        if (trimmed == "0日元" || trimmed == "免费") return "免费"
        return trimmed
    }

    /**
     * Parses THBWiki SMW `_lin` link printout strings (e.g. `"https://x.com/foo/status/123 X"` or bare URL).
     */
    internal fun parseOfficialLinkValue(raw: String): EventWorkLink? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        val firstSpace = trimmed.indexOfFirst { it.isWhitespace() }
        return if (firstSpace > 0) {
            val url = trimmed.substring(0, firstSpace).trim()
            val label = trimmed.substring(firstSpace + 1).trim()
            EventWorkLink(url = url, label = label)
        } else {
            EventWorkLink(url = trimmed, label = "")
        }
    }

    internal fun parseImageInfoThumbnailsJson(jsonText: String): Map<String, String> {
        if (jsonText.isBlank()) return emptyMap()
        val root = runCatching { json.parseToJsonElement(jsonText) as? JsonObject }.getOrNull()
            ?: return emptyMap()
        val queryObj = root["query"] as? JsonObject ?: return emptyMap()

        // Track normalized title mappings so callers querying `文件:Foo.jpg` match canonical titles
        val reverseAlias = HashMap<String, MutableList<String>>()
        (queryObj["normalized"] as? JsonArray)?.forEach { elem ->
            val obj = elem as? JsonObject ?: return@forEach
            val from = obj["from"]?.jsonPrimitive?.contentOrNull ?: return@forEach
            val to = obj["to"]?.jsonPrimitive?.contentOrNull ?: return@forEach
            reverseAlias.getOrPut(to) { mutableListOf() }.add(from)
        }

        val pages = queryObj["pages"] as? JsonArray ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (pageElem in pages) {
            val obj = pageElem as? JsonObject ?: continue
            val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (title.isEmpty()) continue
            val info = (obj["imageinfo"] as? JsonArray)?.firstOrNull() as? JsonObject ?: continue
            val rawUrl = info["thumburl"]?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?: info["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: continue
            val resolved = ThbWikiSiteConfig.resolveSiteUrl(rawUrl) ?: rawUrl
            out[title] = resolved
            reverseAlias[title]?.forEach { alias -> out[alias] = resolved }
        }
        return out
    }

    // -------------------------------------------------------------------------
    // Network Helpers
    // -------------------------------------------------------------------------

    private fun querySingleEventInfo(eventId: String, client: OkHttpClient): EventSummary? {
        val body = executeAskRaw(buildSingleEventInfoAskQuery(eventId), client)
        return parseEventsAskJson(body).events.firstOrNull()
    }

    private fun resolvePageRedirect(basePage: String, client: OkHttpClient): String? {
        if (basePage.isBlank()) return null
        val url = ThbWikiSiteConfig.API_BASE.toHttpUrl().newBuilder()
            .addQueryParameter("action", "query")
            .addQueryParameter("titles", basePage)
            .addQueryParameter("redirects", "1")
            .addQueryParameter("format", "json")
            .addQueryParameter("formatversion", "2")
            .build()
        val body = executeGetRaw(url.toString(), client)
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        return root["query"]?.jsonObject
            ?.get("redirects")?.jsonArray
            ?.lastOrNull()?.jsonObject
            ?.get("to")?.jsonPrimitive?.contentOrNull
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    private fun resolveCoverThumbnails(fileTitles: List<String>, client: OkHttpClient) {
        for (chunk in fileTitles.chunked(IMAGEINFO_BATCH_SIZE)) {
            val url = ThbWikiSiteConfig.API_BASE.toHttpUrl().newBuilder()
                .addQueryParameter("action", "query")
                .addQueryParameter("titles", chunk.joinToString("|"))
                .addQueryParameter("prop", "imageinfo")
                .addQueryParameter("iiprop", "url")
                .addQueryParameter("iiurlwidth", "240")
                .addQueryParameter("format", "json")
                .addQueryParameter("formatversion", "2")
                .build()
            val body = executeGetRaw(url.toString(), client)
            val resolvedMap = parseImageInfoThumbnailsJson(body)
            coverThumbCache.putAll(resolvedMap)
        }
    }

    private fun executeAskRaw(askQuery: String, client: OkHttpClient): String {
        val url = ThbWikiSiteConfig.API_BASE.toHttpUrl().newBuilder()
            .addQueryParameter("action", "ask")
            .addQueryParameter("query", askQuery)
            .addQueryParameter("api_version", "3")
            .addQueryParameter("format", "json")
            .addQueryParameter("formatversion", "2")
            .build()
        return executeGetRaw(url.toString(), client)
    }

    private fun executeGetRaw(url: String, client: OkHttpClient): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", ThbWikiSiteConfig.USER_AGENT)
            .header("Referer", ThbWikiSiteConfig.REFERER)
            .header("Accept", "application/json")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code}: ${resp.message}")
            }
            return resp.body?.string().orEmpty()
        }
    }

    // -------------------------------------------------------------------------
    // JSON Printout Extractors
    // -------------------------------------------------------------------------

    private fun sanitizeSmwValue(raw: String): String =
        raw.replace("[", "").replace("]", "").replace("|", "").trim()

    private fun JsonObject.firstString(prop: String): String? = allStrings(prop).firstOrNull()

    private fun JsonObject.allStrings(prop: String): List<String> {
        val arr = this[prop] as? JsonArray ?: return emptyList()
        return arr.mapNotNull(::extractStringValue).distinct()
    }

    private fun JsonObject.allPageTitles(prop: String): List<String> {
        val arr = this[prop] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { elem ->
            when (elem) {
                is JsonPrimitive -> elem.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                is JsonObject -> elem["fulltext"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: elem["displaytitle"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                else -> null
            }
        }.distinct()
    }

    private fun JsonObject.firstInt(prop: String): Int? {
        val arr = this[prop] as? JsonArray ?: return null
        for (elem in arr) {
            val prim = elem as? JsonPrimitive ?: continue
            prim.intOrNull?.let { return it }
            prim.doubleOrNull?.let { return it.toInt() }
            prim.contentOrNull?.trim()?.toIntOrNull()?.let { return it }
        }
        return null
    }

    private fun JsonObject.firstDateIso(prop: String): String? {
        val arr = this[prop] as? JsonArray ?: return null
        for (elem in arr) {
            when (elem) {
                is JsonObject -> {
                    val raw = elem["raw"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (raw.isNotEmpty()) {
                        val parts = raw.split('/')
                        if (parts.size >= 2 && (parts[0] == "1" || parts[0] == "2")) {
                            val y = parts[1]
                            val m = parts.getOrNull(2)?.takeIf { it != "0" }?.padStart(2, '0')
                            val d = parts.getOrNull(3)?.takeIf { it != "0" }?.padStart(2, '0')
                            return listOfNotNull(y, m, d).joinToString("-")
                        }
                        return raw
                    }
                }
                is JsonPrimitive -> {
                    val s = elem.contentOrNull?.trim().orEmpty()
                    if (s.isNotEmpty()) return s
                }
                else -> Unit
            }
        }
        return null
    }

    private fun extractStringValue(elem: JsonElement): String? = when (elem) {
        is JsonPrimitive -> elem.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        is JsonObject -> elem["fulltext"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            ?: elem["displaytitle"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            ?: elem["raw"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        else -> null
    }

    private val SMW_UNSET_PRICE_REGEX = Regex("""^[A-Z]\s+0\s+0+(?:\.0+)?$""", RegexOption.IGNORE_CASE)
    private val SMW_PRICE_REGEX = Regex("""^([A-Z]{2,4})\s+0*(\d+(?:\.\d+)?)$""", RegexOption.IGNORE_CASE)
}
