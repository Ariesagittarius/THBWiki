package cc.thbwiki.reader.data.calendar

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLDecoder
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Semantic event category rules for THBWiki Calendar (`calendar.thwiki.cc/api/events`).
 * Centralized here so future THBWiki event taxonomy changes only require updating this mapper.
 */
enum class ThbCalendarCategory(val displayName: String) {
    EXHIBITION("展会"),
    MEETUP_LIVE("聚会/演出"),
    OFFICIAL("官方/纪念"),
    OTHER("其他");

    companion object {
        private val EXHIBITION_REGEX = Regex("(展会|展|THO|例大祭|Comic|市集|即卖|同人)", RegexOption.IGNORE_CASE)
        private val OFFICIAL_REGEX = Regex("(官方|ZUN|发售|连载|纪念|生日|出版|广播|放送)", RegexOption.IGNORE_CASE)
        private val MEETUP_LIVE_REGEX = Regex("(聚会|茶会|例会|LIVE|夜店|舞会|音乐会|表演|演奏|读书会|观影)", RegexOption.IGNORE_CASE)

        fun classify(rawTypes: List<String>): ThbCalendarCategory {
            if (rawTypes.isEmpty()) return OTHER
            val joined = rawTypes.joinToString(" ")
            return when {
                EXHIBITION_REGEX.containsMatchIn(joined) -> EXHIBITION
                OFFICIAL_REGEX.containsMatchIn(joined) -> OFFICIAL
                MEETUP_LIVE_REGEX.containsMatchIn(joined) -> MEETUP_LIVE
                else -> OTHER
            }
        }
    }
}

@Immutable
data class ThbCalendarEvent(
    val id: String,
    val title: String,
    val description: String,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val rawTypes: List<String>,
    val category: ThbCalendarCategory,
    val url: String,
    val wikiTarget: String?
) {
    val isMultiDay: Boolean get() = endDate.isAfter(startDate)

    fun coversDate(date: LocalDate): Boolean =
        !date.isBefore(startDate) && !date.isAfter(endDate)
}

/**
 * Decoupled client & in-memory monthly cache for THBWiki's official Touhou Events API
 * (`https://calendar.thwiki.cc/api/events`).
 */
object ThbCalendarRepository {

    const val CALENDAR_EVENTS_API_URL = "https://calendar.thwiki.cc/api/events"
    const val CALENDAR_ICS_SUBSCRIBE_URL = "https://calendar.thbwiki.cc/api/ics"

    private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val monthCache = ConcurrentHashMap<YearMonth, List<ThbCalendarEvent>>()

    fun getCachedMonth(yearMonth: YearMonth): List<ThbCalendarEvent>? = monthCache[yearMonth]

    suspend fun fetchMonth(
        yearMonth: YearMonth,
        forceRefresh: Boolean = false
    ): Result<List<ThbCalendarEvent>> {
        if (!forceRefresh) {
            monthCache[yearMonth]?.let { return Result.success(it) }
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val startStr = yearMonth.atDay(1).format(DATE_FMT)
                val endStr = yearMonth.atEndOfMonth().format(DATE_FMT)
                val request = Request.Builder()
                    .url("$CALENDAR_EVENTS_API_URL?start=$startStr&end=$endStr")
                    .header("User-Agent", "THBWiki-Android/1.7 (Native MD3E Calendar)")
                    .header("Accept", "application/json")
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("HTTP ${response.code}")
                    }
                    val body = response.body?.string().orEmpty()
                    val parsed = parseEventsJson(body)
                    monthCache[yearMonth] = parsed
                    parsed
                }
            }
        }
    }

    /**
     * Pure JSON parser exposed as internal for JVM unit testing without network calls.
     */
    internal fun parseEventsJson(jsonText: String): List<ThbCalendarEvent> {
        if (jsonText.isBlank()) return emptyList()
        val root = runCatching { Json.parseToJsonElement(jsonText) as? JsonObject }.getOrNull()
            ?: return emptyList()
        val arr = root["results"] as? JsonArray ?: return emptyList()
        val out = ArrayList<ThbCalendarEvent>(arr.size)
        for (i in arr.indices) {
            val obj = arr[i] as? JsonObject ?: continue
            val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val startRaw = obj["startStr"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (title.isEmpty() || startRaw.isEmpty()) continue

            val startDate = runCatching { LocalDate.parse(startRaw.take(10), DATE_FMT) }.getOrNull() ?: continue
            val endRaw = obj["endStr"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifEmpty { startRaw }
            val endDate = runCatching { LocalDate.parse(endRaw.take(10), DATE_FMT) }
                .getOrNull()
                ?.takeIf { !it.isBefore(startDate) }
                ?: startDate

            val rawTypes = (obj["type"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
                .orEmpty()

            val url = obj["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifEmpty { "$startRaw|$title|$i" }
            val desc = obj["desc"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()

            out += ThbCalendarEvent(
                id = id,
                title = title,
                description = desc,
                startDate = startDate,
                endDate = endDate,
                rawTypes = rawTypes,
                category = ThbCalendarCategory.classify(rawTypes),
                url = url,
                wikiTarget = extractInternalWikiTarget(url)
            )
        }
        return out.sortedWith(compareBy<ThbCalendarEvent> { it.startDate }.thenBy { it.category.ordinal }.thenBy { it.title })
    }

    internal fun extractInternalWikiTarget(url: String): String? {
        if (url.isBlank()) return null
        val cleaned = url.trim()
        val hosts = listOf(
            "https://thwiki.cc/",
            "http://thwiki.cc/",
            "https://thbwiki.cc/",
            "http://thbwiki.cc/",
            "https://test.thwiki.cc/",
            "http://test.thwiki.cc/"
        )
        val matchedPrefix = hosts.firstOrNull { cleaned.startsWith(it, ignoreCase = true) } ?: return null
        val remainder = cleaned.removePrefix(matchedPrefix)
        if (remainder.isBlank() || remainder.startsWith("index.php", ignoreCase = true)) return null
        val hashIdx = remainder.indexOf('#')
        val rawPath = if (hashIdx >= 0) remainder.substring(0, hashIdx) else remainder
        val fragment = if (hashIdx >= 0) remainder.substring(hashIdx + 1) else ""
        val decodedPath = runCatching { URLDecoder.decode(rawPath, "UTF-8") }
            .getOrDefault(rawPath)
            .replace('_', ' ')
            .trim()
        if (decodedPath.isEmpty()) return null
        val decodedFrag = if (fragment.isNotEmpty()) {
            runCatching { URLDecoder.decode(fragment, "UTF-8") }.getOrDefault(fragment).trim()
        } else ""
        return if (decodedFrag.isNotEmpty()) "$decodedPath#$decodedFrag" else decodedPath
    }
}
