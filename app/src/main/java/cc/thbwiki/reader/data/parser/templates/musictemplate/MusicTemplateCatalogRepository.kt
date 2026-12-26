package cc.thbwiki.reader.data.parser.templates.musictemplate

import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.CacheControl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * In-memory per-language (`type=1` / `type=2` / `type=3`) cache & silent fetcher for `音乐名模板目录`.
 *
 * - First switch to an uncached language silently fetches `action=parse&page=音乐名模板目录&type=X`
 *   and parses in-place without pushing a navigation stack entry or resetting scroll/work filter.
 * - Subsequent language toggles hit memory cache in 0ms.
 * - Also preserves a `slotKey -> canonicalZhOrJaTitle` lookup across cached languages so tapping
 *   an English track title seamlessly navigates to the existing THBWiki track article.
 */
object MusicTemplateCatalogRepository {

    const val CATALOG_PAGE_TITLE = "音乐名模板目录"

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

    private val langCache = ConcurrentHashMap<MusicTemplateLang, MusicTemplateCatalogData>()
    private val canonicalTrackTargetBySlot = ConcurrentHashMap<String, String>()

    fun seedCache(data: MusicTemplateCatalogData) {
        langCache[data.language] = data
        indexCanonicalTargets(data)
    }

    fun getCached(lang: MusicTemplateLang): MusicTemplateCatalogData? = langCache[lang]

    /**
     * Resolves the best THBWiki article target for [track].
     * For English displays (where English-titled wiki pages often do not exist), falls back to
     * any cached Chinese or Japanese title recorded for the same track slot.
     */
    fun resolveWikiTarget(track: MusicTemplateTrack, currentLang: MusicTemplateLang): String {
        if (currentLang != MusicTemplateLang.EN) return track.wikiTarget
        return canonicalTrackTargetBySlot[track.slotKey]?.takeIf { it.isNotBlank() } ?: track.wikiTarget
    }

    fun clearMemoryCacheForTest() {
        langCache.clear()
        canonicalTrackTargetBySlot.clear()
    }

    suspend fun fetchLanguage(
        lang: MusicTemplateLang,
        forceRefresh: Boolean = false,
        client: OkHttpClient? = null
    ): Result<MusicTemplateCatalogData> {
        if (!forceRefresh) {
            langCache[lang]?.let { return Result.success(it) }
        }
        val http = client ?: fallbackHttpClient
        return withContext(Dispatchers.IO) {
            runCatching {
                val url = ThbWikiSiteConfig.API_BASE.toHttpUrl().newBuilder()
                    .addQueryParameter("action", "parse")
                    .addQueryParameter("page", CATALOG_PAGE_TITLE)
                    .addQueryParameter("prop", "text")
                    .addQueryParameter("disablelimitreport", "1")
                    .addQueryParameter("disableeditsection", "1")
                    .addQueryParameter("disabletoc", "1")
                    .addQueryParameter("redirects", "1")
                    .addQueryParameter("type", lang.urlType.toString())
                    .addQueryParameter("format", "json")
                    .addQueryParameter("formatversion", "2")
                    .build()

                val request = Request.Builder()
                    .url(url)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .header("User-Agent", ThbWikiSiteConfig.USER_AGENT)
                    .header("Referer", ThbWikiSiteConfig.REFERER)
                    .header("Accept", "application/json")
                    .get()
                    .build()

                val body = http.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IOException("HTTP ${resp.code}: ${resp.message}")
                    }
                    resp.body?.string().orEmpty()
                }

                val html = extractParsedHtmlFromApiJson(body)
                    ?: throw IOException("未能获取${lang.displayLabel}音乐名目录内容")

                val parsed = MusicTemplateCatalogParser.parseFromHtml(html, lang)
                    ?: throw IOException("解析${lang.displayLabel}音乐名目录结构失败")

                seedCache(parsed)
                parsed
            }
        }
    }

    internal fun extractParsedHtmlFromApiJson(jsonText: String): String? {
        if (jsonText.isBlank()) return null
        val root = runCatching { json.parseToJsonElement(jsonText) as? JsonObject }.getOrNull()
            ?: return null
        return root["parse"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
    }

    private fun indexCanonicalTargets(data: MusicTemplateCatalogData) {
        if (data.language == MusicTemplateLang.EN) return
        val preferOverwrite = data.language == MusicTemplateLang.ZH
        data.sections.forEach { sec ->
            sec.groups.forEach { grp ->
                grp.tracks.forEach { tr ->
                    if (tr.displayTitle.isNotBlank()) {
                        if (preferOverwrite || !canonicalTrackTargetBySlot.containsKey(tr.slotKey)) {
                            canonicalTrackTargetBySlot[tr.slotKey] = tr.displayTitle
                        }
                    }
                }
            }
        }
    }
}
