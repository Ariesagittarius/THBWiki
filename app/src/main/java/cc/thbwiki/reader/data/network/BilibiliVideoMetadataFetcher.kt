package cc.thbwiki.reader.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class BilibiliVideoMeta(
    val title: String,
    val coverUrl: String
)

/**
 * Lightweight, rate-limited, session-cached metadata fetcher for embedded Bilibili video cards.
 *
 * - Triggered lazily when an [ExpressiveVideoCard] without a static thumbnail enters the viewport.
 * - Limits concurrency via a 2-permit [Semaphore] to stay polite and avoid -412 rate limits.
 * - Caches both hits and misses for the session so scrolling never re-queries the same video.
 * - Fails silently to the gradient placeholder card on network/rate-limit errors.
 */
object BilibiliVideoMetadataFetcher {

    const val BILIBILI_REFERER: String = "https://www.bilibili.com/"

    private val bvidRegex = Regex("""(?:^|[/?&=])(BV[0-9A-Za-z]{8,14})(?:$|[/?&#])""")
    private val aidRegex = Regex("""(?:^|[/])av(\d{1,12})(?:$|[/?&#])""", RegexOption.IGNORE_CASE)

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val concurrencyGate = Semaphore(permits = 2)

    private data class CacheEntry(val meta: BilibiliVideoMeta?)
    private val cache = ConcurrentHashMap<String, CacheEntry>()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /** Extracts `("bvid", "BV...")` or `("aid", "12345")` from a Bilibili watch URL. */
    fun extractVideoId(url: String): Pair<String, String>? {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return null
        bvidRegex.find(trimmed)?.groupValues?.getOrNull(1)?.let { return "bvid" to it }
        aidRegex.find(trimmed)?.groupValues?.getOrNull(1)?.let { return "aid" to it }
        return null
    }

    /** Pure JVM-testable parser for `https://api.bilibili.com/x/web-interface/view`. */
    fun parseViewApiJson(rawJson: String): BilibiliVideoMeta? {
        if (rawJson.isBlank()) return null
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val code = root["code"]?.jsonPrimitive?.intOrNull ?: return null
            if (code != 0) return null
            val data = root["data"]?.jsonObject ?: return null
            val rawPic = data["pic"]?.jsonPrimitive?.content?.trim().orEmpty()
            if (rawPic.isBlank()) return null
            val normalizedPic = when {
                rawPic.startsWith("//") -> "https:$rawPic"
                rawPic.startsWith("http://", ignoreCase = true) -> "https://${rawPic.substring(7)}"
                else -> rawPic
            }
            val title = data["title"]?.jsonPrimitive?.content?.trim().orEmpty()
            BilibiliVideoMeta(title = title, coverUrl = normalizedPic)
        }.getOrNull()
    }

    fun getCached(url: String): BilibiliVideoMeta? {
        val (paramKey, idVal) = extractVideoId(url) ?: return null
        return cache["$paramKey:$idVal"]?.meta
    }

    suspend fun fetchIfNeeded(url: String): BilibiliVideoMeta? {
        val (paramKey, idVal) = extractVideoId(url) ?: return null
        val cacheKey = "$paramKey:$idVal"
        cache[cacheKey]?.let { return it.meta }

        return withContext(Dispatchers.IO) {
            cache[cacheKey]?.let { return@withContext it.meta }
            concurrencyGate.withPermit {
                cache[cacheKey]?.let { return@withPermit it.meta }
                val apiUrl = "https://api.bilibili.com/x/web-interface/view?$paramKey=$idVal"
                val fetched = runCatching {
                    val req = Request.Builder()
                        .url(apiUrl)
                        .header("Referer", BILIBILI_REFERER)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
                        .get()
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val body = resp.body?.string().orEmpty()
                        parseViewApiJson(body)
                    }
                }.getOrNull()
                cache[cacheKey] = CacheEntry(fetched)
                fetched
            }
        }
    }
}
