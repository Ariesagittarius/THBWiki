package cc.thbwiki.reader.data.notifications

import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * MediaWiki Echo Notifications data layer supporting:
 * - `action=query&meta=notifications&notformat=model&notprop=list|count|seenTime`
 * - `action=query&meta=notifications&notprop=count` (lightweight unread badge polling)
 * - `POST action=echomarkread` (`list`, `unreadlist`, or `all=1`) via [AuthRepository.executeWithCsrfRetry]
 * - `POST action=echomarkseen` (best-effort seen-time sync)
 * - Reactive [unreadCount] StateFlow shared across entry points (Library, Settings, Notifications).
 */
class NotificationsRepository(
    private val apiClient: ThbWikiApiClient,
    private val authRepository: AuthRepository
) {
    private val _unreadCount = MutableStateFlow(0)
    val unreadCount: StateFlow<Int> = _unreadCount.asStateFlow()

    companion object {
        const val DEFAULT_PAGE_LIMIT = 30
        const val MAX_IDS_PER_MARK_REQUEST = 50

        private val HTML_TAG_REGEX = Regex("<[^>]+>")
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val NUMERIC_ENTITY_DEC_REGEX = Regex("&#(\\d+);")
        private val NUMERIC_ENTITY_HEX_REGEX = Regex("&#[xX]([0-9a-fA-F]+);")

        /**
         * Pure-JVM HTML-to-plain-text normalizer for Echo `notformat=model` `header` / `body`
         * snippets so parsers remain 100% unit-testable without Android framework dependencies.
         */
        fun stripEchoHtml(raw: String?): String {
            val input = raw?.trim().orEmpty()
            if (input.isEmpty()) return ""
            var text = input.replace(HTML_TAG_REGEX, "")
            text = text
                .replace("&nbsp;", " ")
                .replace("&quot;", "\"")
                .replace("&#34;", "\"")
                .replace("&apos;", "'")
                .replace("&#39;", "'")
                .replace("&#039;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&amp;", "&")
            text = NUMERIC_ENTITY_DEC_REGEX.replace(text) { match ->
                match.groupValues[1].toIntOrNull()?.let { code ->
                    runCatching { String(Character.toChars(code)) }.getOrNull()
                } ?: match.value
            }
            text = NUMERIC_ENTITY_HEX_REGEX.replace(text) { match ->
                match.groupValues[1].toIntOrNull(16)?.let { code ->
                    runCatching { String(Character.toChars(code)) }.getOrNull()
                } ?: match.value
            }
            return text.replace(WHITESPACE_REGEX, " ").trim()
        }

        fun normalizeEchoUrl(rawUrl: String?): String {
            val url = rawUrl?.trim().orEmpty()
            if (url.isEmpty()) return ""
            return when {
                url.startsWith("http://", ignoreCase = true) ||
                    url.startsWith("https://", ignoreCase = true) -> url
                url.startsWith("//") -> "https:$url"
                url.startsWith("/") -> "${ThbWikiSiteConfig.SITE_BASE.trimEnd('/')}$url"
                else -> "${ThbWikiSiteConfig.SITE_BASE.trimEnd('/')}/$url"
            }
        }

        fun parseUnreadCountJson(root: JsonObject): Int {
            val notifObj = root["query"]?.jsonObject?.get("notifications")?.jsonObject ?: return 0
            return extractUnreadCount(notifObj).second
        }

        fun parseNotificationsJson(root: JsonObject): NotificationsPage {
            val notifObj = root["query"]?.jsonObject?.get("notifications")?.jsonObject
                ?: return NotificationsPage(
                    items = emptyList(),
                    nextContinue = null,
                    unreadCount = 0,
                    rawUnreadCount = 0
                )

            val (displayCount, rawCount) = extractUnreadCount(notifObj)

            val seenTimeObj = notifObj["seenTime"] as? JsonObject
            val seenAlertIso = seenTimeObj?.get("alert")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            val seenMessageIso = seenTimeObj?.get("message")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

            // Echo `list` can be either a JsonArray (formatversion=2 or newer) or a JsonObject keyed by ID.
            val rawElements: List<JsonObject> = when (val listElem = notifObj["list"]) {
                is JsonArray -> listElem.mapNotNull { it as? JsonObject }
                is JsonObject -> listElem.values.mapNotNull { it as? JsonObject }
                else -> emptyList()
            }

            val items = rawElements.mapNotNull(::parseSingleNotification)
                .sortedByDescending { it.timestampEpochMs }

            val nextContinue = root["continue"]?.jsonObject
                ?.get("notcontinue")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?: notifObj["continue"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

            return NotificationsPage(
                items = items,
                nextContinue = nextContinue,
                unreadCount = displayCount,
                rawUnreadCount = rawCount,
                seenAlertIso = seenAlertIso,
                seenMessageIso = seenMessageIso
            )
        }

        private fun extractUnreadCount(notifObj: JsonObject): Pair<Int, Int> {
            val rawCount = notifObj["rawcount"]?.jsonPrimitive?.intOrNull
            val countStr = notifObj["count"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val parsedCount = countStr.filter { it.isDigit() }.toIntOrNull()
            val effectiveRaw = (rawCount ?: parsedCount ?: 0).coerceAtLeast(0)
            val effectiveDisplay = (parsedCount ?: effectiveRaw).coerceAtLeast(0)
            return effectiveDisplay to effectiveRaw
        }

        private fun parseSingleNotification(obj: JsonObject): NotificationItem? {
            val id = obj["id"]?.jsonPrimitive?.longOrNull
                ?: obj["id"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                ?: return null

            val type = obj["type"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val category = obj["category"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val section = obj["section"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "alert" }

            val tsObj = obj["timestamp"] as? JsonObject
            val utcIso = tsObj?.get("utciso8601")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val utcUnix = tsObj?.get("utcunix")?.jsonPrimitive?.longOrNull
                ?: tsObj?.get("utcunix")?.jsonPrimitive?.contentOrNull?.toLongOrNull()
            val mwTs = tsObj?.get("mw")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val epochMs = when {
                utcUnix != null && utcUnix > 0L -> utcUnix * 1000L
                utcIso.isNotEmpty() -> NotificationFormatters.parseTimestampEpochMs(utcIso)
                mwTs.isNotEmpty() -> NotificationFormatters.parseTimestampEpochMs(mwTs)
                else -> 0L
            }

            // In Echo API, `read` is a non-empty timestamp string when read, and absent (or false/empty) when unread.
            val readElem = obj["read"]
            val isRead = when {
                readElem == null -> false
                readElem.jsonPrimitive.booleanOrNull != null -> readElem.jsonPrimitive.booleanOrNull == true
                else -> !readElem.jsonPrimitive.contentOrNull.isNullOrBlank()
            }

            val titleFull = (obj["title"] as? JsonObject)
                ?.get("full")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

            val agentObj = obj["agent"] as? JsonObject
            val agentName = agentObj?.get("name")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            val agentId = agentObj?.get("id")?.jsonPrimitive?.intOrNull ?: 0

            val modelObj = obj["*"] as? JsonObject
            val headerHtml = modelObj?.get("header")?.jsonPrimitive?.contentOrNull.orEmpty()
            val headerPlain = stripEchoHtml(headerHtml).ifBlank {
                titleFull ?: type.ifBlank { "新通知" }
            }
            val bodyPlain = stripEchoHtml(modelObj?.get("body")?.jsonPrimitive?.contentOrNull)
            val iconKey = modelObj?.get("icon")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()

            val linksObj = modelObj?.get("links") as? JsonObject
            val primaryLink = parseLinkObject(linksObj?.get("primary"))
            val secondaryLinks = parseSecondaryLinks(linksObj?.get("secondary"))

            val bundledIds = (obj["bundledIds"] as? JsonArray)?.mapNotNull { elem ->
                elem.jsonPrimitive.longOrNull ?: elem.jsonPrimitive.contentOrNull?.toLongOrNull()
            }.orEmpty()

            return NotificationItem(
                id = id,
                type = type,
                category = category,
                section = section,
                timestampUtcIso = utcIso.ifBlank { mwTs },
                timestampEpochMs = epochMs,
                isRead = isRead,
                titleFull = titleFull,
                agentName = agentName,
                agentId = agentId,
                headerHtml = headerHtml,
                headerPlain = headerPlain,
                bodyPlain = bodyPlain,
                iconKey = iconKey,
                primaryLink = primaryLink,
                secondaryLinks = secondaryLinks,
                bundledIds = bundledIds
            )
        }

        private fun parseLinkObject(elem: JsonElement?): NotificationLink? {
            val obj = elem as? JsonObject ?: return null
            val url = normalizeEchoUrl(obj["url"]?.jsonPrimitive?.contentOrNull)
            if (url.isEmpty()) return null
            val label = stripEchoHtml(obj["label"]?.jsonPrimitive?.contentOrNull)
            val description = stripEchoHtml(obj["description"]?.jsonPrimitive?.contentOrNull)
            val icon = obj["icon"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val prioritized = obj["prioritized"]?.jsonPrimitive?.booleanOrNull == true
            return NotificationLink(
                url = url,
                label = label,
                description = description,
                icon = icon,
                prioritized = prioritized
            )
        }

        private fun parseSecondaryLinks(elem: JsonElement?): List<NotificationLink> {
            val objects: List<JsonObject> = when (elem) {
                is JsonArray -> elem.mapNotNull { it as? JsonObject }
                is JsonObject -> elem.values.mapNotNull { it as? JsonObject }
                else -> emptyList()
            }
            return objects.mapNotNull { obj ->
                val link = parseLinkObject(obj)
                if (link != null && link.label.isNotBlank()) link else null
            }
        }
    }

    fun clearCachedState() {
        _unreadCount.value = 0
    }

    fun updateLocalUnreadCount(count: Int) {
        _unreadCount.value = count.coerceAtLeast(0)
    }

    suspend fun fetchNotifications(
        filter: NotificationReadFilter = NotificationReadFilter.ALL,
        section: NotificationSection = NotificationSection.ALL,
        limit: Int = DEFAULT_PAGE_LIMIT,
        continueToken: String? = null
    ): NotificationsPage {
        val params = linkedMapOf(
            "action" to "query",
            "meta" to "notifications",
            "notprop" to "list|count|seenTime",
            "notformat" to "model",
            "notfilter" to filter.apiFilter,
            "notsections" to section.apiValue,
            "notlimit" to limit.coerceIn(1, 50).toString(),
            "notbundle" to "1",
            "uselang" to ThbWikiApiClient.DEFAULT_API_USELANG
        )
        if (!continueToken.isNullOrBlank()) {
            params["notcontinue"] = continueToken
        }

        val root = apiClient.getJson(params = params, bypassCache = true)
        checkApiError(root)
        val page = parseNotificationsJson(root)
        // Only overwrite the global unread badge when querying across all sections (`alert|message`)
        if (section == NotificationSection.ALL) {
            _unreadCount.value = page.rawUnreadCount
        }
        return page
    }

    suspend fun refreshUnreadCount(): Int {
        val root = apiClient.getJson(
            params = mapOf(
                "action" to "query",
                "meta" to "notifications",
                "notprop" to "count",
                "notfilter" to "!read",
                "notsections" to "alert|message"
            ),
            bypassCache = true
        )
        checkApiError(root)
        val count = parseUnreadCountJson(root)
        _unreadCount.value = count
        return count
    }

    suspend fun markAsRead(ids: List<Long>): Int {
        val clean = ids.filter { it > 0L }.distinct()
        if (clean.isEmpty()) return _unreadCount.value
        var latestRawCount = _unreadCount.value
        for (chunk in clean.chunked(MAX_IDS_PER_MARK_REQUEST)) {
            val root = authRepository.executeWithCsrfRetry(requireAuthenticated = true) { csrfToken ->
                val res = apiClient.postFormJson(
                    mapOf(
                        "action" to "echomarkread",
                        "list" to chunk.joinToString("|"),
                        "token" to csrfToken
                    )
                )
                checkApiError(res)
                res
            }
            extractMarkReadRawCount(root)?.let { latestRawCount = it }
        }
        _unreadCount.value = latestRawCount.coerceAtLeast(0)
        return _unreadCount.value
    }

    suspend fun markAsUnread(ids: List<Long>): Int {
        val clean = ids.filter { it > 0L }.distinct()
        if (clean.isEmpty()) return _unreadCount.value
        var latestRawCount = _unreadCount.value
        for (chunk in clean.chunked(MAX_IDS_PER_MARK_REQUEST)) {
            val root = authRepository.executeWithCsrfRetry(requireAuthenticated = true) { csrfToken ->
                val res = apiClient.postFormJson(
                    mapOf(
                        "action" to "echomarkread",
                        "unreadlist" to chunk.joinToString("|"),
                        "token" to csrfToken
                    )
                )
                checkApiError(res)
                res
            }
            extractMarkReadRawCount(root)?.let { latestRawCount = it }
        }
        _unreadCount.value = latestRawCount.coerceAtLeast(0)
        return _unreadCount.value
    }

    suspend fun markAllAsRead(section: NotificationSection = NotificationSection.ALL): Int {
        val root = authRepository.executeWithCsrfRetry(requireAuthenticated = true) { csrfToken ->
            val res = apiClient.postFormJson(
                mapOf(
                    "action" to "echomarkread",
                    "all" to "1",
                    "sections" to section.apiValue,
                    "token" to csrfToken
                )
            )
            checkApiError(res)
            res
        }
        val raw = extractMarkReadRawCount(root)
        if (raw != null) {
            _unreadCount.value = raw.coerceAtLeast(0)
        } else if (section == NotificationSection.ALL) {
            _unreadCount.value = 0
        }
        return _unreadCount.value
    }

    suspend fun markSeenBestEffort() {
        runCatching {
            authRepository.executeWithCsrfRetry(requireAuthenticated = true) { csrfToken ->
                val res = apiClient.postFormJson(
                    mapOf(
                        "action" to "echomarkseen",
                        "type" to "all",
                        "timestampFormat" to "ISO_8601",
                        "token" to csrfToken
                    )
                )
                checkApiError(res)
                res
            }
        }
    }

    private fun extractMarkReadRawCount(root: JsonObject): Int? {
        val markObj = root["query"]?.jsonObject?.get("echomarkread")?.jsonObject ?: return null
        return markObj["rawcount"]?.jsonPrimitive?.intOrNull
            ?: markObj["count"]?.jsonPrimitive?.contentOrNull?.filter { it.isDigit() }?.toIntOrNull()
    }

    private fun checkApiError(root: JsonObject) {
        val error = root["error"] as? JsonObject ?: return
        val code = error["code"]?.jsonPrimitive?.contentOrNull ?: "unknown_error"
        val info = error["info"]?.jsonPrimitive?.contentOrNull ?: "通知请求失败"
        throw MediaWikiApiException(code = code, info = info)
    }
}
