package cc.thbwiki.reader.data.network

import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.CategoryMembersPage
import cc.thbwiki.reader.data.model.ChartDataPoint
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.PageRevisionItem
import cc.thbwiki.reader.data.model.PageRevisionsPage
import cc.thbwiki.reader.data.model.RecentChangeEntry
import cc.thbwiki.reader.data.model.RecentChangeItem
import cc.thbwiki.reader.data.model.RecentChangesFilter
import cc.thbwiki.reader.data.model.RecentChangesPage
import cc.thbwiki.reader.data.model.SearchResultItem
import cc.thbwiki.reader.data.model.SmwProperty
import cc.thbwiki.reader.data.model.UserContributionItem
import cc.thbwiki.reader.data.model.UserContributionsPage
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiMemberDirectoryPage
import cc.thbwiki.reader.data.model.WikiMemberItem
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.settings.ContentRatingLevel
import cc.thbwiki.reader.data.model.WikiQueryParams
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.model.WikiSiteUserStats
import cc.thbwiki.reader.data.model.WikiUserAccountKind
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.model.WikiUserInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.CacheControl
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.parser.Parser
import java.io.IOException

class MediaWikiApiException(
    val code: String,
    val info: String
) : IOException("MediaWiki API [$code]: $info")

class ThbWikiApiClient(
    internal val okHttpClient: OkHttpClient,
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
    private val apiBaseUrlProvider: () -> String = { ThbWikiSiteConfig.API_BASE }
) {
    companion object {
        val API_BASE: String get() = ThbWikiSiteConfig.API_BASE
        val SITE_BASE: String get() = ThbWikiSiteConfig.SITE_BASE
        val USER_AGENT: String get() = ThbWikiSiteConfig.USER_AGENT

        /**
         * Builds the `GET api.php?action=parse` query map for a full-page parse, safely merging
         * any custom `#urlget` [extraQueryParams] through [WikiQueryParams.sanitizeApiParseExtraParams]
         * so arbitrary wiki links can never tamper with MediaWiki API reserved parameters.
         */
        fun buildFullPageParseParams(
            title: String,
            extraQueryParams: Map<String, String> = emptyMap(),
            section: String? = null
        ): Map<String, String> {
            val sanitizedExtra = WikiQueryParams.sanitizeApiParseExtraParams(extraQueryParams)
            return buildMap {
                put("action", "parse")
                put("page", title)
                if (!section.isNullOrBlank()) {
                    put("section", section)
                    put("prop", "text")
                } else {
                    put("prop", "text|sections|displaytitle|categories|revid")
                }
                put("disablelimitreport", "1")
                put("disableeditsection", "1")
                put("disabletoc", "1")
                put("redirects", "1")
                putAll(sanitizedExtra)
            }
        }

        /**
         * Builds the exact MediaWiki `action=flowthread` form parameters for posting a new comment
         * or replying to an existing comment ([parentPostId]).
         */
        fun buildFlowThreadPostParams(
            pageId: Int,
            content: String,
            parentPostId: String? = null,
            useWikitext: Boolean = false
        ): Map<String, String> {
            require(pageId > 0) { "无效的页面 ID，无法发表评论" }
            val cleanContent = content.trim()
            require(cleanContent.isNotEmpty()) { "评论内容不能为空" }
            return buildMap {
                put("action", "flowthread")
                put("type", "post")
                put("pageid", pageId.toString())
                put("content", cleanContent)
                val cleanParent = parentPostId?.trim().orEmpty()
                if (cleanParent.isNotEmpty()) {
                    put("postid", cleanParent)
                }
                if (useWikitext) {
                    put("wikitext", "1")
                }
            }
        }
    }

    data class FullPageParseResponse(
        val pageId: Int,
        val revId: Long,
        val title: String,
        val displayTitle: String,
        val sections: List<WikiSection>,
        val html: String,
        val categories: List<String>,
        val hiddenCategories: List<String> = emptyList(),
        val redirectFragment: String? = null
    )

    internal suspend fun getJson(
        params: Map<String, String>,
        bypassCache: Boolean = false
    ): JsonObject = withContext(Dispatchers.IO) {
        val urlBuilder = apiBaseUrlProvider().toHttpUrl().newBuilder()
            .addQueryParameter("format", "json")
            .addQueryParameter("formatversion", "2")
        params.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }

        val requestBuilder = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", USER_AGENT)
            .header("Referer", ThbWikiSiteConfig.REFERER)
            .header("Accept", "application/json")
        if (bypassCache) {
            requestBuilder.cacheControl(CacheControl.FORCE_NETWORK)
        }

        okHttpClient.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${response.message}")
            }
            val bodyStr = response.body?.string().orEmpty()
            if (bodyStr.isBlank()) throw IOException("Empty response from THBWiki API")
            json.parseToJsonElement(bodyStr).jsonObject
        }
    }

    /**
     * Executes a standard MediaWiki API `POST` (`application/x-www-form-urlencoded`) request,
     * always bypassing HTTP cache and encoding `format=json&formatversion=2`.
     */
    suspend fun postFormJson(
        params: Map<String, String>,
        queryParams: Map<String, String> = emptyMap()
    ): JsonObject = withContext(Dispatchers.IO) {
        val urlBuilder = apiBaseUrlProvider().toHttpUrl().newBuilder()
            .addQueryParameter("format", "json")
            .addQueryParameter("formatversion", "2")
        queryParams.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }

        val formBuilder = FormBody.Builder()
        params.forEach { (k, v) -> formBuilder.add(k, v) }

        val request = Request.Builder()
            .url(urlBuilder.build())
            .post(formBuilder.build())
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("User-Agent", USER_AGENT)
            .header("Referer", ThbWikiSiteConfig.REFERER)
            .header("Accept", "application/json")
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${response.message}")
            }
            val bodyStr = response.body?.string().orEmpty()
            if (bodyStr.isBlank()) throw IOException("Empty response from THBWiki API")
            json.parseToJsonElement(bodyStr).jsonObject
        }
    }

    /**
     * Fetches the full server-rendered MediaWiki HTML for a page (used for THBWiki Collision /
     * Disambiguation pages where the entry list is injected outside `.mw-parser-output`).
     */
    suspend fun fetchRenderedPageHtml(title: String): String = withContext(Dispatchers.IO) {
        val url = ThbWikiSiteConfig.INDEX_URL.toHttpUrl().newBuilder()
            .addQueryParameter("title", title)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", ThbWikiSiteConfig.REFERER)
            .header("Accept", "text/html,application/xhtml+xml")
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${response.message}")
            }
            response.body?.string().orEmpty()
        }
    }

    suspend fun fetchPageSummaries(
        titles: List<String>,
        thumbSize: Int = 420
    ): List<WikiPageSummary> {
        if (titles.isEmpty()) return emptyList()
        val root = getJson(
            mapOf(
                "action" to "query",
                "titles" to titles.joinToString("|"),
                "prop" to "pagedesc|pageimages|imageinfo|shorturl|categories|info",
                "piprop" to "thumbnail|original|name",
                "pithumbsize" to thumbSize.toString(),
                "iiprop" to "url",
                "cllimit" to "20",
                "clshow" to "!hidden",
                "redirects" to "1",
                "converttitles" to "1"
            )
        )
        val queryObj = root["query"]?.jsonObject
        val redirectFragmentByTarget = queryObj?.get("redirects")?.jsonArray
            ?.mapNotNull { r ->
                val ro = r.jsonObject
                val toTitle = ro["to"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val toFrag = ro["tofragment"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                toTitle to toFrag
            }?.toMap().orEmpty()
        val pages = queryObj?.get("pages")?.jsonArray ?: return emptyList()
        data class RawPageSummary(
            val summary: WikiPageSummary,
            val pageImageName: String?
        )
        val rawItems = pages.mapNotNull { elem ->
            val obj = elem.jsonObject
            if (obj["missing"]?.jsonPrimitive?.contentOrNull == "true") return@mapNotNull null
            val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0
            val ns = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0
            val rawDesc = obj["pagedesc"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val desc = cleanPageDescription(unescapeHtml(rawDesc))
            val thumb = obj["thumbnail"]?.jsonObject?.get("source")?.jsonPrimitive?.contentOrNull
                ?.let { ThbWikiSiteConfig.resolveSiteUrl(it) ?: it }
            val orig = obj["original"]?.jsonObject?.get("source")?.jsonPrimitive?.contentOrNull
                ?.let { ThbWikiSiteConfig.resolveSiteUrl(it) ?: it }
            val pageImageName = obj["pageimage"]?.jsonPrimitive?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() }
            val iiUrl = obj["imageinfo"]?.jsonArray?.firstOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
                ?.let { ThbWikiSiteConfig.resolveSiteUrl(it) ?: it }
            val shortPath = obj["shorturl"]?.jsonPrimitive?.contentOrNull
            val fullShortUrl = shortPath?.let { ThbWikiSiteConfig.resolveSiteUrl(it) }
            val cats = obj["categories"]?.jsonArray?.mapNotNull {
                it.jsonObject["title"]?.jsonPrimitive?.contentOrNull
                    ?.removePrefix("分类:")
                    ?.removePrefix("Category:")
            }.orEmpty()
            val revId = obj["lastrevid"]?.jsonPrimitive?.longOrNull ?: 0L
            RawPageSummary(
                summary = WikiPageSummary(
                    pageId = pageId,
                    title = title,
                    displayTitle = title,
                    namespace = ns,
                    description = desc,
                    thumbnailUrl = thumb,
                    originalImageUrl = orig ?: iiUrl,
                    shortUrl = fullShortUrl,
                    categories = cats,
                    revId = revId,
                    redirectFragment = redirectFragmentByTarget[title]
                ),
                pageImageName = pageImageName
            )
        }
        val imageNames = rawItems.mapNotNull { it.pageImageName }.distinct()
        val fileRatings = if (imageNames.isNotEmpty()) {
            runCatching { fetchFileContentRatings(imageNames) }.getOrDefault(emptyMap())
        } else {
            emptyMap()
        }
        return rawItems.map { raw ->
            val rating = raw.pageImageName
                ?.let { fileRatings[normalizeFileRatingKey(it)] }
                ?: ContentRatingLevel.NONE
            if (rating.isRestricted) {
                raw.summary.copy(thumbnailContentRating = rating)
            } else {
                raw.summary
            }
        }
    }

    /**
     * Batch-queries THBWiki's native `MediaContentRating` `pageprops["content-rating"]`
     * on `File:` (`ns=6`) pages so thumbnail/hero ratings strictly follow server-side file tags.
     */
    suspend fun fetchFileContentRatings(
        fileNames: Collection<String>
    ): Map<String, ContentRatingLevel> {
        val normalizedNames = fileNames
            .map { normalizeFileRatingKey(it) }
            .filter { it.isNotEmpty() }
            .distinct()
        if (normalizedNames.isEmpty()) return emptyMap()

        val result = HashMap<String, ContentRatingLevel>()
        for (chunk in normalizedNames.chunked(50)) {
            val fileTitles = chunk.joinToString("|") { "文件:$it" }
            val root = getJson(
                mapOf(
                    "action" to "query",
                    "titles" to fileTitles,
                    "prop" to "pageprops",
                    "ppprop" to "content-rating",
                    "redirects" to "1"
                )
            )
            val pages = root["query"]?.jsonObject?.get("pages")?.jsonArray ?: continue
            for (elem in pages) {
                val obj = elem.jsonObject
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isBlank()) continue
                val ratingRaw = obj["pageprops"]?.jsonObject
                    ?.get("content-rating")?.jsonPrimitive?.contentOrNull
                val rating = ContentRatingLevel.fromToken(ratingRaw)
                if (rating.isRestricted) {
                    result[normalizeFileRatingKey(title)] = rating
                }
            }
        }
        return result
    }

    private fun normalizeFileRatingKey(raw: String): String =
        raw.trim()
            .removePrefix("文件:")
            .removePrefix("File:")
            .removePrefix("file:")
            .replace(' ', '_')
            .lowercase()

    /**
     * Fetches the complete parsed page in a single `action=parse` request (without `section`),
     * returning full rendered `.mw-parser-output` HTML alongside the section tree, displaytitle,
     * visible categories, revision ID, and any redirect fragment.
     *
     * Optional [extraQueryParams] are strictly filtered via [WikiQueryParams.sanitizeApiParseExtraParams]
     * and forwarded on the GET query string so MediaWiki `{{#urlget:...}}` pages render dynamically;
     * HTTP disk cache is bypassed whenever [extraQueryParams] are active.
     */
    suspend fun fetchFullPageParse(
        title: String,
        extraQueryParams: Map<String, String> = emptyMap()
    ): FullPageParseResponse {
        val sanitizedExtra = WikiQueryParams.sanitizeApiParseExtraParams(extraQueryParams)
        val root = getJson(
            params = buildFullPageParseParams(title = title, extraQueryParams = sanitizedExtra),
            bypassCache = sanitizedExtra.isNotEmpty()
        )
        val error = root["error"]?.jsonObject
        if (error != null) {
            val code = error["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val info = error["info"]?.jsonPrimitive?.contentOrNull ?: "无法加载该词条"
            if (code.startsWith("internal_api_error", ignoreCase = true)) {
                val recovered = runCatching {
                    fetchFullPageParseSectionFallback(
                        title = title,
                        apiErrorCode = code,
                        apiErrorInfo = info,
                        extraQueryParams = sanitizedExtra
                    )
                }.getOrNull()
                if (recovered != null) return recovered
            }
            throw MediaWikiApiException(code = code.ifBlank { "api_error" }, info = info)
        }
        val parse = root["parse"]?.jsonObject ?: throw IOException("解析数据为空")
        return parseFullPageParseResponse(parse = parse, fallbackTitle = title)
    }

    /**
     * Fetches the rendered HTML, sections, displaytitle, and categories for a specific historical
     * revision (`action=parse&oldid=<revId>`) so any historical revision renders through the exact
     * same zero-WebView `WikiHtmlParser` + `WikiBlockView` pipeline.
     */
    suspend fun fetchFullPageParseByOldId(
        oldId: Long,
        fallbackTitle: String = ""
    ): FullPageParseResponse {
        require(oldId > 0L) { "无效的修订版本号" }
        val root = getJson(
            mapOf(
                "action" to "parse",
                "oldid" to oldId.toString(),
                "prop" to "text|sections|displaytitle|categories|revid",
                "disablelimitreport" to "1",
                "disableeditsection" to "1",
                "disabletoc" to "1"
            )
        )
        val error = root["error"]?.jsonObject
        if (error != null) {
            val code = error["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val info = error["info"]?.jsonPrimitive?.contentOrNull ?: "无法加载历史修订 #$oldId"
            throw MediaWikiApiException(code = code.ifBlank { "api_error" }, info = info)
        }
        val parse = root["parse"]?.jsonObject ?: throw IOException("历史修订解析数据为空")
        return parseFullPageParseResponse(parse = parse, fallbackTitle = fallbackTitle)
    }

    private fun parseFullPageParseResponse(
        parse: JsonObject,
        fallbackTitle: String
    ): FullPageParseResponse {
        val pageId = parse["pageid"]?.jsonPrimitive?.intOrNull ?: 0
        val revId = parse["revid"]?.jsonPrimitive?.longOrNull ?: 0L
        val resolvedTitle = parse["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: fallbackTitle
        val rawDisplay = parse["displaytitle"]?.jsonPrimitive?.contentOrNull ?: resolvedTitle
        val cleanDisplay = unescapeHtml(rawDisplay.replace(Regex("<[^>]+>"), "")).ifBlank { resolvedTitle }

        val usedIndices = HashSet<String>()
        val sections = parse["sections"]?.jsonArray?.mapIndexedNotNull { secPos, secElem ->
            val s = secElem.jsonObject
            val rawIdx = s["index"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val idx = if (rawIdx.isNotBlank() && usedIndices.add(rawIdx)) {
                rawIdx
            } else {
                var fallback = "sec_${secPos + 1}"
                while (!usedIndices.add(fallback)) {
                    fallback += "_dup"
                }
                fallback
            }
            val line = s["line"]?.jsonPrimitive?.contentOrNull
                ?.replace(Regex("<[^>]+>"), "")
                ?.let { unescapeHtml(it) }
                ?.trim()
                ?: return@mapIndexedNotNull null
            val htmlLevel = s["level"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            val tocLevel = s["toclevel"]?.jsonPrimitive?.intOrNull
                ?: htmlLevel
                ?: 1
            val number = s["number"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val anchor = s["anchor"]?.jsonPrimitive?.contentOrNull.orEmpty()
            WikiSection(
                index = idx,
                level = tocLevel,
                title = line,
                number = number,
                anchor = anchor,
                htmlLevel = htmlLevel ?: (tocLevel + 1)
            )
        }.orEmpty()

        val categories = mutableListOf<String>()
        val hiddenCategories = mutableListOf<String>()
        parse["categories"]?.jsonArray?.forEach { catElem ->
            val c = catElem.jsonObject
            val name = c["category"]?.jsonPrimitive?.contentOrNull
                ?.replace("_", " ")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: return@forEach
            val isHidden = c["hidden"]?.jsonPrimitive?.booleanOrNull == true ||
                c["hidden"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            if (isHidden) {
                hiddenCategories += name
            } else {
                categories += name
            }
        }

        val redirectFragment = parse["redirects"]?.jsonArray
            ?.lastOrNull()?.jsonObject
            ?.get("tofragment")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }

        val html = parse["text"]?.jsonPrimitive?.contentOrNull.orEmpty()

        return FullPageParseResponse(
            pageId = pageId,
            revId = revId,
            title = resolvedTitle,
            displayTitle = cleanDisplay,
            sections = sections,
            html = html,
            categories = categories,
            hiddenCategories = hiddenCategories,
            redirectFragment = redirectFragment
        )
    }

    private data class WikitextHeadingEntry(
        val sectionIndex: Int,
        val htmlLevel: Int,
        val title: String
    )

    /**
     * Graceful degradation when MediaWiki full-page `action=parse` fails with `internal_api_error_*`
     * (e.g. MediaWiki 1.47.0 + SemanticResultFormats 6.0.2 crashing on `srf-jqplot` pages).
     *
     * Fetches raw wikitext + metadata once, maps MediaWiki 1-based section numbers, parses each
     * top-level section (drilling down to direct subsections if a top-level section crashes)
     * with bounded concurrency, and substitutes only the failing subsection with a clean notice.
     */
    private suspend fun fetchFullPageParseSectionFallback(
        title: String,
        apiErrorCode: String,
        apiErrorInfo: String,
        extraQueryParams: Map<String, String> = emptyMap()
    ): FullPageParseResponse? = coroutineScope {
        val metaRoot = getJson(
            mapOf(
                "action" to "query",
                "titles" to title,
                "prop" to "revisions|info|categories",
                "rvprop" to "content",
                "rvslots" to "main",
                "cllimit" to "50",
                "clprop" to "hidden",
                "redirects" to "1",
                "converttitles" to "1"
            )
        )
        val queryObj = metaRoot["query"]?.jsonObject ?: return@coroutineScope null
        val pageObj = queryObj["pages"]?.jsonArray?.firstOrNull()?.jsonObject ?: return@coroutineScope null
        if (pageObj["missing"]?.jsonPrimitive?.contentOrNull == "true") return@coroutineScope null

        val pageId = pageObj["pageid"]?.jsonPrimitive?.intOrNull ?: 0
        val revId = pageObj["lastrevid"]?.jsonPrimitive?.longOrNull ?: 0L
        val resolvedTitle = pageObj["title"]?.jsonPrimitive?.contentOrNull?.ifBlank { title } ?: title
        val categories = mutableListOf<String>()
        val hiddenCategories = mutableListOf<String>()
        pageObj["categories"]?.jsonArray?.forEach { elem ->
            val obj = elem.jsonObject
            val name = obj["title"]?.jsonPrimitive?.contentOrNull
                ?.removePrefix("分类:")
                ?.removePrefix("Category:")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: return@forEach
            val isHidden = obj["hidden"]?.jsonPrimitive?.booleanOrNull == true ||
                obj["hidden"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            if (isHidden) {
                hiddenCategories += name
            } else {
                categories += name
            }
        }
        val redirectFragment = queryObj["redirects"]?.jsonArray
            ?.lastOrNull()?.jsonObject
            ?.get("tofragment")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }

        val rawWikitext = pageObj["revisions"]?.jsonArray
            ?.firstOrNull()?.jsonObject
            ?.get("slots")?.jsonObject
            ?.get("main")?.jsonObject
            ?.get("content")?.jsonPrimitive?.contentOrNull
            .orEmpty()

        val headings = extractWikitextHeadings(rawWikitext)
        val minLevel = headings.minOfOrNull { it.htmlLevel } ?: 2

        val levelCounters = IntArray(7)
        val wikiSections = headings.map { h ->
            val depth = (h.htmlLevel - minLevel).coerceIn(0, 5)
            levelCounters[depth]++
            for (d in (depth + 1)..6) levelCounters[d] = 0
            val number = (0..depth).joinToString(".") { d -> levelCounters[d].coerceAtLeast(1).toString() }
            WikiSection(
                index = h.sectionIndex.toString(),
                level = depth + 1,
                title = h.title,
                number = number,
                anchor = h.title,
                htmlLevel = h.htmlLevel
            )
        }

        val semaphore = Semaphore(4)
        val sanitizedExtra = WikiQueryParams.sanitizeApiParseExtraParams(extraQueryParams)
        suspend fun fetchSectionHtml(secIndex: Int): Result<String> = semaphore.withPermit {
            runCatching {
                val secRoot = getJson(
                    params = buildFullPageParseParams(
                        title = resolvedTitle,
                        extraQueryParams = sanitizedExtra,
                        section = secIndex.toString()
                    ),
                    bypassCache = sanitizedExtra.isNotEmpty()
                )
                val secErr = secRoot["error"]?.jsonObject
                if (secErr != null) {
                    throw MediaWikiApiException(
                        code = secErr["code"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        info = secErr["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    )
                }
                val rawHtml = secRoot["parse"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty()
                unwrapParserOutputInnerHtml(rawHtml)
            }
        }

        data class TopSectionRange(
            val parent: WikitextHeadingEntry,
            val directChildren: List<WikitextHeadingEntry>
        )

        val topIndices = headings.mapIndexedNotNull { idx, h -> if (h.htmlLevel <= minLevel) idx else null }
        val topRanges = topIndices.mapIndexed { rangePos, startIdx ->
            val endExclusive = if (rangePos + 1 < topIndices.size) topIndices[rangePos + 1] else headings.size
            val parent = headings[startIdx]
            val subEntries = headings.subList(startIdx + 1, endExclusive)
            val childLevel = subEntries.minOfOrNull { it.htmlLevel }
            val directChildren = if (childLevel != null) {
                subEntries.filter { it.htmlLevel == childLevel }
            } else emptyList()
            TopSectionRange(parent = parent, directChildren = directChildren)
        }

        val leadDeferred = async { fetchSectionHtml(0) }
        val sectionDeferreds = topRanges.map { range ->
            async {
                val fullSec = fetchSectionHtml(range.parent.sectionIndex)
                if (fullSec.isSuccess) {
                    fullSec.getOrThrow()
                } else if (range.directChildren.isNotEmpty()) {
                    val childResults = range.directChildren.map { child ->
                        async { child to fetchSectionHtml(child.sectionIndex) }
                    }.awaitAll()
                    buildString {
                        append(buildHeadingHtml(range.parent.htmlLevel, range.parent.title))
                        for ((child, res) in childResults) {
                            if (res.isSuccess) {
                                append(res.getOrThrow())
                            } else {
                                append(buildHeadingHtml(child.htmlLevel, child.title))
                                append(buildDegradedSectionNoticeHtml(child.title, apiErrorCode))
                            }
                        }
                    }
                } else {
                    buildString {
                        append(buildHeadingHtml(range.parent.htmlLevel, range.parent.title))
                        append(buildDegradedSectionNoticeHtml(range.parent.title, apiErrorCode))
                    }
                }
            }
        }

        val leadHtml = leadDeferred.await().getOrDefault("")
        val sectionHtmls = sectionDeferreds.awaitAll()
        val combinedBody = buildString {
            append("<div class=\"mw-parser-output\">")
            append(leadHtml)
            sectionHtmls.forEach { append(it) }
            append("</div>")
        }

        if (leadHtml.isBlank() && sectionHtmls.all { it.contains("thb-degraded-section") }) {
            return@coroutineScope null
        }

        FullPageParseResponse(
            pageId = pageId,
            revId = revId,
            title = resolvedTitle,
            displayTitle = resolvedTitle,
            sections = wikiSections,
            html = combinedBody,
            categories = categories,
            hiddenCategories = hiddenCategories,
            redirectFragment = redirectFragment
        )
    }

    private fun extractWikitextHeadings(wikitext: String): List<WikitextHeadingEntry> {
        if (wikitext.isBlank()) return emptyList()
        val stripped = wikitext
            .replace(Regex("<!--([\\s\\S]*?)-->"), "")
            .replace(Regex("<nowiki>[\\s\\S]*?</nowiki>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<pre\\b[^>]*>[\\s\\S]*?</pre>", RegexOption.IGNORE_CASE), "")
        val headingRegex = Regex("""^(={2,6})\s*(.+?)\s*\1\s*$""", RegexOption.MULTILINE)
        var secIdx = 0
        return headingRegex.findAll(stripped).mapNotNull { match ->
            val level = match.groupValues[1].length
            val rawTitle = match.groupValues[2]
                .replace(Regex("""\[\[(?:[^|\]]*\|)?([^\]]+)\]\]"""), "$1")
                .replace(Regex("<[^>]+>"), "")
                .trim()
            if (rawTitle.isBlank()) return@mapNotNull null
            secIdx++
            WikitextHeadingEntry(sectionIndex = secIdx, htmlLevel = level, title = rawTitle)
        }.toList()
    }

    private fun unwrapParserOutputInnerHtml(html: String): String {
        if (html.isBlank()) return ""
        val doc = org.jsoup.Jsoup.parseBodyFragment(html)
        return doc.selectFirst(".mw-parser-output")?.html() ?: doc.body().html()
    }

    private fun escapeHtmlAttr(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun buildHeadingHtml(level: Int, title: String): String {
        val clamped = level.coerceIn(2, 6)
        val escaped = escapeHtmlAttr(title)
        return "<div class=\"mw-heading mw-heading$clamped\"><h$clamped id=\"$escaped\"><span class=\"mw-headline\">$escaped</span></h$clamped></div>"
    }

    private fun buildDegradedSectionNoticeHtml(sectionTitle: String, errorCode: String): String {
        val escapedTitle = escapeHtmlAttr(sectionTitle)
        val escapedCode = escapeHtmlAttr(errorCode.ifBlank { "internal_api_error" })
        return "<div class=\"mbox thb-degraded-section\"><b>部分内容降级提示</b>：章节「$escapedTitle」因服务端扩展在 ${escapeHtmlAttr(ThbWikiSiteConfig.PRIMARY_HOST)} 当前环境下抛出内部异常（$escapedCode）暂无法渲染，其余章节已正常加载。</div>"
    }

    /**
     * Fetches full-page parsed HTML without section splitting (used e.g. for 首页 portal parsing).
     */
    suspend fun fetchPageHtml(title: String): String {
        val root = getJson(
            mapOf(
                "action" to "parse",
                "page" to title,
                "prop" to "text",
                "disablelimitreport" to "1",
                "disableeditsection" to "1",
                "disabletoc" to "1",
                "redirects" to "1"
            )
        )
        val parse = root["parse"]?.jsonObject ?: return ""
        return parse["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
    }

    /**
     * Fetches full-page `headhtml` (only invoked lazily when parsed page HTML contains `srf-jqplot`).
     */
    suspend fun fetchPageHeadHtml(title: String): String {
        val root = getJson(
            mapOf(
                "action" to "parse",
                "page" to title,
                "prop" to "headhtml",
                "redirects" to "1"
            )
        )
        val parse = root["parse"]?.jsonObject ?: return ""
        return parse["headhtml"]?.jsonPrimitive?.contentOrNull.orEmpty()
    }

    fun parseJqPlotCharts(headHtml: String): List<WikiBlock.StatChart> {
        if (!headHtml.contains("jqplot-")) return emptyList()
        val charts = mutableListOf<WikiBlock.StatChart>()
        val regex = Regex("""mw\.config\.set\(\{"(jqplot-[^"]+)":("(?:[^"\\]|\\.)*")\}\);""")
        regex.findAll(headHtml).forEach { match ->
            val chartId = match.groupValues[1]
            val rawQuoted = match.groupValues[2]
            runCatching {
                val innerJsonStr = json.parseToJsonElement(rawQuoted).jsonPrimitive.content
                val obj = json.parseToJsonElement(innerJsonStr).jsonObject
                val renderer = obj["renderer"]?.jsonPrimitive?.contentOrNull
                    ?: if (chartId.contains("bar")) "bar" else "line"
                val params = obj["parameters"]?.jsonObject
                val chartTitle = params?.get("charttitle")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    .ifBlank { if (renderer == "bar") "数据统计" else "趋势统计" }
                val yAxisLabel = params?.get("numbersaxislabel")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val maxVal = obj["max"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                val totalVal = obj["total"]?.jsonPrimitive?.doubleOrNull ?: 0.0

                val pairsArray = obj["numbers"]?.jsonArray
                    ?: obj["data"]?.jsonArray?.firstOrNull()?.jsonArray
                    ?: return@runCatching
                val points = pairsArray.mapNotNull { item ->
                    val arr = item.jsonArray
                    if (arr.size < 2) return@mapNotNull null
                    val label = arr[0].jsonPrimitive.contentOrNull?.trim().orEmpty()
                    val value = arr[1].jsonPrimitive.doubleOrNull ?: return@mapNotNull null
                    if (label.isBlank()) null else ChartDataPoint(label = label, value = value)
                }
                if (points.isNotEmpty()) {
                    charts += WikiBlock.StatChart(
                        chartId = chartId,
                        title = chartTitle,
                        chartType = renderer,
                        yAxisLabel = yAxisLabel,
                        maxValue = maxVal.takeIf { it > 0.0 } ?: points.maxOf { it.value },
                        totalValue = totalVal.takeIf { it > 0.0 } ?: points.sumOf { it.value },
                        points = points
                    )
                }
            }
        }
        return charts
    }

    private fun unescapeHtml(text: String): String =
        if (text.contains('&')) Parser.unescapeEntities(text, false) else text

    suspend fun fetchCategoryMembersDetailed(
        categoryTitle: String,
        limit: Int = 80,
        continueToken: String? = null
    ): CategoryMembersPage {
        val normalized = if (categoryTitle.startsWith("分类:") || categoryTitle.startsWith("Category:", true)) {
            categoryTitle
        } else {
            "分类:$categoryTitle"
        }
        val params = mutableMapOf(
            "action" to "query",
            "list" to "categorymembers",
            "cmtitle" to normalized,
            "cmprop" to "title|type",
            "cmlimit" to limit.coerceIn(10, 200).toString()
        )
        if (!continueToken.isNullOrBlank()) {
            params["cmcontinue"] = continueToken
        }
        val root = getJson(params)
        val members = root["query"]?.jsonObject?.get("categorymembers")?.jsonArray.orEmpty()
        val subcats = mutableListOf<String>()
        val pages = mutableListOf<String>()
        val fileTitles = mutableListOf<String>()
        members.forEach { elem ->
            val obj = elem.jsonObject
            val t = obj["title"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@forEach
            val type = obj["type"]?.jsonPrimitive?.contentOrNull.orEmpty()
            when (type) {
                "subcat" -> subcats += t
                "file" -> fileTitles += t
                else -> pages += t
            }
        }
        val fileSummaries = if (fileTitles.isNotEmpty()) {
            runCatching {
                fetchPageSummaries(fileTitles.take(24), thumbSize = 360)
            }.getOrDefault(emptyList())
        } else emptyList()

        val nextCont = root["continue"]?.jsonObject?.get("cmcontinue")?.jsonPrimitive?.contentOrNull
        return CategoryMembersPage(
            subcategories = subcats,
            pages = pages,
            files = fileSummaries,
            nextContinue = nextCont
        )
    }

    private fun cleanPageDescription(desc: String): String {
        if (desc.isBlank()) return ""
        if (!desc.contains("|")) return desc.trim()
        val parts = desc.split("|").map { it.trim() }.filter { part ->
            part.isNotBlank() &&
                !part.contains("解析器标签") &&
                !part.contains("引用了") &&
                !part.contains("带") &&
                !part.endsWith("的页面")
        }
        return parts.joinToString(" · ")
    }

    suspend fun fetchRawWikitext(title: String): Pair<String, String> {
        val root = getJson(
            mapOf(
                "action" to "query",
                "titles" to title,
                "prop" to "revisions",
                "rvprop" to "content",
                "rvslots" to "main",
                "redirects" to "1",
                "converttitles" to "1"
            )
        )
        val pages = root["query"]?.jsonObject?.get("pages")?.jsonArray
            ?: throw IOException("未找到该页面")
        val page = pages.firstOrNull()?.jsonObject ?: throw IOException("页面内容为空")
        if (page["missing"]?.jsonPrimitive?.contentOrNull == "true") {
            throw IOException("页面「$title」不存在")
        }
        val resolvedTitle = page["title"]?.jsonPrimitive?.contentOrNull ?: title
        val content = page["revisions"]?.jsonArray
            ?.firstOrNull()?.jsonObject
            ?.get("slots")?.jsonObject
            ?.get("main")?.jsonObject
            ?.get("content")?.jsonPrimitive?.contentOrNull
            .orEmpty()
        return resolvedTitle to content
    }

    /**
     * Fetches SMW semantic properties for [title].
     * Prefers `action=smwbrowse&browse=subject` (required on SMW 7.x / MW 1.47 where
     * `action=browsebysubject` was removed, and also supported on SMW 4.x / `thwiki.cc`),
     * falling back to `action=browsebysubject` if needed.
     */
    private suspend fun fetchSubjectSmwDataArray(title: String): JsonArray? {
        val cleanTitle = title.trim().substringBefore("#")
        if (cleanTitle.isBlank()) return null

        val (subjectName, nsId) = splitSubjectNamespace(cleanTitle)
        val smwBrowseRoot = runCatching {
            val paramsJson = buildJsonObject {
                put("subject", JsonPrimitive(subjectName))
                put("ns", JsonPrimitive(nsId))
            }.toString()
            getJson(
                mapOf(
                    "action" to "smwbrowse",
                    "browse" to "subject",
                    "params" to paramsJson
                )
            )
        }.getOrNull()

        val browseData = smwBrowseRoot?.get("query")?.jsonObject?.get("data")?.jsonArray
        if (browseData != null) return browseData

        val legacyRoot = runCatching {
            getJson(
                mapOf(
                    "action" to "browsebysubject",
                    "subject" to cleanTitle
                )
            )
        }.getOrNull()
        return legacyRoot?.get("query")?.jsonObject?.get("data")?.jsonArray
    }

    private fun splitSubjectNamespace(title: String): Pair<String, Int> {
        val prefixMap = listOf(
            "文件:" to 6,
            "File:" to 6,
            "分类:" to 14,
            "Category:" to 14,
            "属性:" to 102,
            "Property:" to 102,
            "附带文档:" to 506,
            "游戏对话:" to 508,
            "歌词:" to 512
        )
        for ((prefix, ns) in prefixMap) {
            if (title.startsWith(prefix, ignoreCase = true)) {
                return title.substring(prefix.length).trim() to ns
            }
        }
        return title to 0
    }

    suspend fun fetchSmwProperties(title: String): List<SmwProperty> {
        return runCatching {
            val dataArr = fetchSubjectSmwDataArray(title) ?: return@runCatching emptyList()
            dataArr.mapNotNull { elem ->
                val obj = elem.jsonObject
                val propName = obj["property"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                if (propName.startsWith("_")) return@mapNotNull null
                val items = obj["dataitem"]?.jsonArray?.mapNotNull { di ->
                    val itemObj = di.jsonObject
                    val type = itemObj["type"]?.jsonPrimitive?.intOrNull
                    val raw = itemObj["item"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    cleanSmwItem(raw = raw, type = type)
                }?.filter { it.isNotBlank() }.orEmpty()
                if (items.isEmpty()) return@mapNotNull null
                SmwProperty(key = propName.replace("_", " "), values = items.distinct().take(6))
            }.take(14)
        }.getOrDefault(emptyList())
    }

    /**
     * Normalizes a single SMW `dataitem` value according to its canonical SMW DataItem `type`:
     * - `9` (`TYPE_WIKIPAGE`): `<Title>#<ns>#<interwiki>#<subobject>` — only WikiPage titles encode spaces as `_`.
     * - `6` (`TYPE_TIME`): `<calendar>/<year>[/<month>[/<day>...]]` — normalized to `YYYY[-MM[-DD]]`.
     * - `23` (THBWiki quantity/currency) or padded currency string — normalized to human-readable currency.
     * - All other types (`1` number, `2` blob/text, `4` boolean, `5` URI, `21` external URL+label, etc.)
     *   preserve underscores verbatim so URLs, handles, and identifiers are never corrupted.
     */
    private fun cleanSmwItem(raw: String, type: Int? = null): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""

        // Skip internal SMW sortkeys like "J 0 0000000..."
        if (SmwItemPatterns.SORTKEY_REGEX.containsMatchIn(trimmed)) {
            return ""
        }

        // SMW WikiPage (type == 9) or untyped legacy WikiPage serialization ("Title#<ns>#...")
        if (type == 9 || (type == null && SmwItemPatterns.WIKIPAGE_SERIALIZATION_REGEX.containsMatchIn(trimmed))) {
            return trimmed.substringBefore('#').replace('_', ' ').trim()
        }

        // SMW Time (type == 6): "1/2002/8/11" or "2/2024/10" -> "2002-08-11"
        if (type == 6 || (type == null && (trimmed.startsWith("1/") || trimmed.startsWith("2/")) && trimmed.count { it == '/' } >= 2)) {
            val parts = trimmed.split("/")
            if (parts.size >= 2 && (parts[0] == "1" || parts[0] == "2")) {
                val y = parts[1].takeIf { it.isNotBlank() }
                val m = parts.getOrNull(2)?.takeIf { it.isNotBlank() && it != "0" }?.padStart(2, '0')
                val d = parts.getOrNull(3)?.takeIf { it.isNotBlank() && it != "0" }?.padStart(2, '0')
                if (y != null) {
                    return listOfNotNull(y, m, d).joinToString("-")
                }
            }
        }

        // SMW currency/quantity padding: "CNY 00000069.00" -> "¥69", "JPY 00001000.00" -> "1000 円"
        if (type == 23 || type == null || type == 1 || type == 2) {
            val currMatch = SmwItemPatterns.CURRENCY_REGEX.find(trimmed)
            if (currMatch != null) {
                val unit = currMatch.groupValues[1]
                val num = currMatch.groupValues[2].removeSuffix(".00").removeSuffix(".0")
                return when (unit) {
                    "CNY" -> "¥$num"
                    "JPY" -> "$num 円"
                    "USD" -> "$$num"
                    else -> "$num $unit"
                }
            }
        }

        return trimmed
    }

    private object SmwItemPatterns {
        val WIKIPAGE_SERIALIZATION_REGEX = Regex("""#\d+#""")
        val CURRENCY_REGEX = Regex("""^([A-Z]{3})\s+0*(\d+(?:\.\d+)?)$""")
        val SORTKEY_REGEX = Regex("""^[A-Z]\s+\d+\s+0{4,}""")
    }

    suspend fun querySmwTitles(smwQuery: String, limit: Int = 24): List<String> {
        return runCatching {
            val root = getJson(
                mapOf(
                    "action" to "ask",
                    "query" to "$smwQuery|limit=$limit"
                )
            )
            val results = root["query"]?.jsonObject?.get("results") ?: return@runCatching emptyList()
            when (results) {
                is JsonObject -> results.keys.toList()
                is JsonArray -> results.mapNotNull { elem ->
                    elem.jsonObject.keys.firstOrNull()
                }
                else -> emptyList()
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchCategoryMembers(category: String, limit: Int = 24): List<String> {
        return fetchCategoryMembersPaged(category, limit = limit, continueToken = null).first
    }

    suspend fun fetchCategoryMembersPaged(
        category: String,
        limit: Int = 24,
        continueToken: String? = null
    ): Pair<List<String>, String?> {
        val catTitle = if (category.startsWith("分类:") || category.startsWith("Category:", ignoreCase = true)) {
            category
        } else {
            "分类:$category"
        }
        val params = mutableMapOf(
            "action" to "query",
            "list" to "categorymembers",
            "cmtitle" to catTitle,
            "cmlimit" to limit.toString(),
            "cmtype" to "page"
        )
        if (!continueToken.isNullOrBlank()) params["cmcontinue"] = continueToken
        val root = getJson(params)
        val members = root["query"]?.jsonObject?.get("categorymembers")?.jsonArray ?: return emptyList<String>() to null
        val titles = members.mapNotNull { it.jsonObject["title"]?.jsonPrimitive?.contentOrNull }
        val next = root["continue"]?.jsonObject?.get("cmcontinue")?.jsonPrimitive?.contentOrNull
        return titles to next
    }

    /**
     * Single-request Explore category member fetch via `generator=categorymembers`:
     * merges title pagination, `collision-state` description, `collision-rules` tags, `displaytitle`,
     * and 320px thumbnail into one MediaWiki query round-trip with `gcmcontinue` pagination.
     */
    suspend fun fetchCategoryMembersWithSummaries(
        category: String,
        limit: Int = 24,
        continueToken: String? = null,
        thumbSize: Int = 320
    ): Pair<List<WikiPageSummary>, String?> {
        val catTitle = if (category.startsWith("分类:") || category.startsWith("Category:", ignoreCase = true)) {
            category
        } else {
            "分类:$category"
        }
        val params = mutableMapOf(
            "action" to "query",
            "generator" to "categorymembers",
            "gcmtitle" to catTitle,
            "gcmtype" to "page",
            "gcmlimit" to limit.coerceIn(1, 50).toString(),
            "prop" to "pageprops|pageimages",
            "ppprop" to "collision-state|collision-rules|displaytitle",
            "piprop" to "thumbnail",
            "pithumbsize" to thumbSize.toString(),
            "pilimit" to "max"
        )
        if (!continueToken.isNullOrBlank()) {
            params["gcmcontinue"] = continueToken
        }
        val root = getJson(params)
        val items = parseGeneratorPageSummaries(root)
        val nextContinue = root["continue"]?.jsonObject
            ?.get("gcmcontinue")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
        return items to nextContinue
    }

    /**
     * Single-request namespace page fetch via `generator=allpages` (used for NS 508 / NS 512 Explore tabs),
     * reading `collision-state`, `collision-rules`, `displaytitle`, and 320px thumbnails in one RTT.
     */
    suspend fun fetchNamespacePagesWithSummaries(
        namespaceId: Int,
        prefix: String = "",
        limit: Int = 24,
        continueToken: String? = null,
        thumbSize: Int = 320
    ): Pair<List<WikiPageSummary>, String?> {
        val params = mutableMapOf(
            "action" to "query",
            "generator" to "allpages",
            "gapnamespace" to namespaceId.toString(),
            "gapfilterredir" to "nonredirects",
            "gaplimit" to limit.coerceIn(1, 50).toString(),
            "prop" to "pageprops|pageimages",
            "ppprop" to "collision-state|collision-rules|displaytitle",
            "piprop" to "thumbnail",
            "pithumbsize" to thumbSize.toString(),
            "pilimit" to "max"
        )
        if (prefix.isNotBlank()) params["gapprefix"] = prefix.trim()
        if (!continueToken.isNullOrBlank()) params["gapcontinue"] = continueToken
        val root = getJson(params)
        val items = parseGeneratorPageSummaries(root)
        val nextContinue = root["continue"]?.jsonObject
            ?.get("gapcontinue")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
        return items to nextContinue
    }

    internal fun parseGeneratorPageSummaries(root: JsonObject): List<WikiPageSummary> {
        val pages = root["query"]?.jsonObject?.get("pages") as? JsonArray ?: return emptyList()
        return pages.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            if (obj["missing"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)) {
                return@mapNotNull null
            }
            val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (title.isBlank()) return@mapNotNull null
            val pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0
            val ns = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0
            val pageProps = obj["pageprops"] as? JsonObject

            val rawDisplay = pageProps?.get("displaytitle")?.jsonPrimitive?.contentOrNull
            val displayTitle = rawDisplay
                ?.replace(Regex("<[^>]+>"), "")
                ?.let { unescapeHtml(it) }
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: title

            val rawCollisionState = pageProps?.get("collision-state")?.jsonPrimitive?.contentOrNull.orEmpty()
            val description = cleanPageDescription(
                unescapeHtml(rawCollisionState.replace(Regex("<[^>]+>"), ""))
            )

            val rawCollisionRules = pageProps?.get("collision-rules")?.jsonPrimitive?.contentOrNull.orEmpty()
            val ruleTags = parseCollisionRuleTags(rawCollisionRules)

            val thumb = (obj["thumbnail"] as? JsonObject)
                ?.get("source")?.jsonPrimitive?.contentOrNull
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { ThbWikiSiteConfig.resolveSiteUrl(it) ?: it }

            WikiPageSummary(
                pageId = pageId,
                title = title,
                displayTitle = displayTitle,
                namespace = ns,
                description = description,
                thumbnailUrl = thumb,
                categories = ruleTags
            )
        }
    }

    private fun parseCollisionRuleTags(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        val cleaned = unescapeHtml(raw.replace(Regex("<[^>]+>"), ""))
        return cleaned.split(Regex("[|｜,，;；\\n]+"))
            .map { it.trim() }
            .filter { tag ->
                tag.isNotBlank() &&
                    !tag.contains("解析器标签") &&
                    !tag.contains("引用了") &&
                    !tag.endsWith("的页面")
            }
            .distinct()
    }

    suspend fun fetchNamespacePages(namespaceId: Int, prefix: String = "", limit: Int = 24): List<String> {
        return fetchNamespacePagesPaged(namespaceId, prefix = prefix, limit = limit, continueToken = null).first
    }

    suspend fun fetchNamespacePagesPaged(
        namespaceId: Int,
        prefix: String = "",
        limit: Int = 24,
        continueToken: String? = null
    ): Pair<List<String>, String?> {
        val params = mutableMapOf(
            "action" to "query",
            "list" to "allpages",
            "apnamespace" to namespaceId.toString(),
            "apfilterredir" to "nonredirects",
            "aplimit" to limit.toString()
        )
        if (prefix.isNotBlank()) params["apprefix"] = prefix
        if (!continueToken.isNullOrBlank()) params["apcontinue"] = continueToken
        val root = getJson(params)
        val arr = root["query"]?.jsonObject?.get("allpages")?.jsonArray ?: return emptyList<String>() to null
        val titles = arr.mapNotNull { it.jsonObject["title"]?.jsonPrimitive?.contentOrNull }
        val next = root["continue"]?.jsonObject?.get("apcontinue")?.jsonPrimitive?.contentOrNull
        return titles to next
    }

    suspend fun searchInScope(
        query: String,
        categoryName: String? = null,
        namespaceId: Int? = null,
        limit: Int = 24
    ): List<String> {
        val clean = query.trim()
        if (clean.isBlank()) return emptyList()
        val srsearch = if (!categoryName.isNullOrBlank()) {
            "incategory:\"$categoryName\" $clean"
        } else {
            clean
        }
        val params = mutableMapOf(
            "action" to "query",
            "list" to "search",
            "srsearch" to srsearch,
            "srlimit" to limit.toString(),
            "srprop" to "timestamp"
        )
        if (namespaceId != null) {
            params["srnamespace"] = namespaceId.toString()
        } else {
            params["srnamespace"] = "0"
        }
        val root = getJson(params)
        val arr = root["query"]?.jsonObject?.get("search")?.jsonArray ?: return emptyList()
        return arr.mapNotNull { it.jsonObject["title"]?.jsonPrimitive?.contentOrNull }
    }

    suspend fun searchPrefix(prefix: String, limit: Int = 10): List<String> {
        if (prefix.isBlank()) return emptyList()
        val root = getJson(
            mapOf(
                "action" to "query",
                "list" to "prefixsearch",
                "pssearch" to prefix.trim(),
                "pslimit" to limit.toString()
            )
        )
        val arr = root["query"]?.jsonObject?.get("prefixsearch")?.jsonArray ?: return emptyList()
        return arr.mapNotNull { it.jsonObject["title"]?.jsonPrimitive?.contentOrNull }
    }

    suspend fun searchFullText(
        query: String,
        offset: Int = 0,
        limit: Int = 20,
        namespaces: String = "0|506|508|512",
        titleOnly: Boolean = false
    ): List<SearchResultItem> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return emptyList()
        val effectiveQuery = if (titleOnly && !trimmed.contains("intitle:", ignoreCase = true)) {
            "intitle:$trimmed"
        } else {
            trimmed
        }
        val root = getJson(
            mapOf(
                "action" to "query",
                "list" to "search",
                "srsearch" to effectiveQuery,
                "sroffset" to offset.toString(),
                "srlimit" to limit.toString(),
                "srnamespace" to namespaces.ifBlank { "0|506|508|512" },
                "srprop" to "snippet|wordcount|timestamp"
            )
        )
        val arr = root["query"]?.jsonObject?.get("search")?.jsonArray ?: return emptyList()
        return arr.mapNotNull { elem ->
            val obj = elem.jsonObject
            val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            SearchResultItem(
                pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0,
                title = title,
                namespace = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0,
                snippetHtml = obj["snippet"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                wordCount = obj["wordcount"]?.jsonPrimitive?.intOrNull ?: 0,
                timestamp = obj["timestamp"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
        }
    }

    suspend fun executeSmwAsk(query: String): cc.thbwiki.reader.data.model.SmwQueryResponse {
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            return cc.thbwiki.reader.data.model.SmwQueryResponse(
                items = emptyList(),
                nextOffset = null,
                queryTimeSec = null,
                rawAskQuery = ""
            )
        }
        val root = getJson(
            mapOf(
                "action" to "ask",
                "query" to trimmed,
                "api_version" to "3"
            )
        )
        val queryObj = root["query"]?.jsonObject
        val resultsArr = queryObj?.get("results")?.jsonArray
        val nextOffset = root["query-continue-offset"]?.jsonPrimitive?.intOrNull
        val queryTime = queryObj?.get("meta")?.jsonObject?.get("time")?.jsonPrimitive?.contentOrNull?.toFloatOrNull()

        val items = resultsArr?.mapNotNull { entryElem ->
            val wrapper = entryElem.jsonObject
            val fullKey = wrapper.keys.firstOrNull() ?: return@mapNotNull null
            val body = wrapper[fullKey]?.jsonObject ?: return@mapNotNull null
            val fullText = body["fulltext"]?.jsonPrimitive?.contentOrNull ?: fullKey
            val pageTitle = fullText.substringBefore("#").ifBlank { fullKey.substringBefore("#") }
            val subAnchor = fullText.substringAfter("#", "").takeIf { it.isNotBlank() }
            val displayTitle = body["displaytitle"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: fullKey
            val fullUrl = body["fullurl"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val printoutsObj = body["printouts"]?.jsonObject
            val parsedPrintouts = linkedMapOf<String, List<String>>()
            printoutsObj?.forEach { (propName, propValElem) ->
                val arr = propValElem as? kotlinx.serialization.json.JsonArray ?: return@forEach
                val values = arr.mapNotNull { v -> parseSmwPrintoutValue(v) }.distinct()
                if (values.isNotEmpty()) {
                    parsedPrintouts[propName] = values
                }
            }
            cc.thbwiki.reader.data.model.SmwResultItem(
                fullKey = fullKey,
                pageTitle = pageTitle,
                subobjectAnchor = subAnchor,
                displayTitle = displayTitle,
                fullUrl = fullUrl,
                printouts = parsedPrintouts
            )
        }.orEmpty()

        return cc.thbwiki.reader.data.model.SmwQueryResponse(
            items = items,
            nextOffset = nextOffset,
            queryTimeSec = queryTime,
            rawAskQuery = trimmed
        )
    }

    private fun parseSmwPrintoutValue(elem: kotlinx.serialization.json.JsonElement): String? {
        if (elem is kotlinx.serialization.json.JsonPrimitive) {
            return elem.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
        }
        val obj = elem as? kotlinx.serialization.json.JsonObject ?: return null
        val rawDate = obj["raw"]?.jsonPrimitive?.contentOrNull
        if (!rawDate.isNullOrBlank()) {
            // SMW date raw format: "1/2026/12/30" or "1/2026/5" or "1/2026"
            val parts = rawDate.split("/")
            if (parts.size >= 2 && (parts[0] == "1" || parts[0] == "2")) {
                val y = parts[1]
                val m = parts.getOrNull(2)?.padStart(2, '0')
                val d = parts.getOrNull(3)?.padStart(2, '0')
                return listOfNotNull(y, m, d).joinToString("-")
            }
            return rawDate
        }
        val display = obj["displaytitle"]?.jsonPrimitive?.contentOrNull?.trim()
        val full = obj["fulltext"]?.jsonPrimitive?.contentOrNull?.trim()
        return full?.takeIf { it.isNotBlank() } ?: display?.takeIf { it.isNotBlank() }
    }

    suspend fun browseSmwProperties(search: String = "", limit: Int = 40): List<String> {
        val paramsJson = kotlinx.serialization.json.buildJsonObject {
            put("limit", kotlinx.serialization.json.JsonPrimitive(limit.coerceIn(1, 100)))
            put("search", kotlinx.serialization.json.JsonPrimitive(search.trim()))
        }.toString()
        val root = getJson(
            mapOf(
                "action" to "smwbrowse",
                "browse" to "property",
                "params" to paramsJson
            )
        )
        val queryObj = root["query"] as? kotlinx.serialization.json.JsonObject ?: return emptyList()
        return queryObj.entries.mapNotNull { (k, v) ->
            val label = (v as? kotlinx.serialization.json.JsonObject)
                ?.get("label")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() } ?: k
            label.takeIf { !it.startsWith("_") && !it.startsWith("测试") }
        }
    }

    suspend fun browseSmwPropertyValues(
        property: String,
        search: String = "",
        limit: Int = 24
    ): List<String> {
        val prop = property.trim()
        if (prop.isBlank()) return emptyList()
        val paramsJson = kotlinx.serialization.json.buildJsonObject {
            put("property", kotlinx.serialization.json.JsonPrimitive(prop))
            put("limit", kotlinx.serialization.json.JsonPrimitive(limit.coerceIn(1, 50)))
            put("search", kotlinx.serialization.json.JsonPrimitive(search.trim()))
        }.toString()
        val root = getJson(
            mapOf(
                "action" to "smwbrowse",
                "browse" to "pvalue",
                "params" to paramsJson
            )
        )
        val arr = root["query"] as? kotlinx.serialization.json.JsonArray ?: return emptyList()
        return arr.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotBlank() } }
            .distinct()
    }

    suspend fun fetchSubjectSemanticProperties(
        subject: String
    ): List<cc.thbwiki.reader.data.model.SubjectSemanticProperty> {
        val cleanSubject = subject.trim().substringBefore("#")
        if (cleanSubject.isBlank()) return emptyList()
        val dataArr = fetchSubjectSmwDataArray(cleanSubject) ?: return emptyList()
        val ignoredProps = setOf(
            "搜索键", "有无子对象", "处理时间", "封面图片", "重定向标题",
            "属性分隔符", "属性定义", "序号"
        )
        return dataArr.mapNotNull { elem ->
            val obj = elem.jsonObject
            val prop = obj["property"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (prop.isBlank() || prop.startsWith("_") || prop in ignoredProps) return@mapNotNull null
            val itemsArr = obj["dataitem"]?.jsonArray ?: return@mapNotNull null
            val values = itemsArr.mapNotNull { itemElem ->
                val itemObj = itemElem.jsonObject
                val type = itemObj["type"]?.jsonPrimitive?.intOrNull ?: 0
                val raw = itemObj["item"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (raw.isBlank()) return@mapNotNull null
                when (type) {
                    9 -> raw.substringBefore("#").replace('_', ' ').trim().takeIf { it.isNotBlank() }
                    6 -> {
                        val parts = raw.split("/")
                        if (parts.size >= 2 && (parts[0] == "1" || parts[0] == "2")) {
                            val y = parts[1]
                            val m = parts.getOrNull(2)?.takeIf { it != "0" }?.padStart(2, '0')
                            val d = parts.getOrNull(3)?.takeIf { it != "0" }?.padStart(2, '0')
                            listOfNotNull(y, m, d).joinToString("-")
                        } else raw
                    }
                    else -> raw
                }
            }.distinct()
            if (values.isEmpty()) null
            else cc.thbwiki.reader.data.model.SubjectSemanticProperty(property = prop, values = values)
        }
    }

    suspend fun fetchRecentChanges(limit: Int = 18): List<RecentChangeItem> {
        val root = getJson(
            mapOf(
                "action" to "query",
                "list" to "recentchanges",
                "rcnamespace" to "0|506|508|512",
                "rctype" to "edit|new",
                "rcprop" to "title|user|comment|timestamp|sizes",
                "rclimit" to limit.toString(),
                "rcshow" to "!bot"
            )
        )
        val arr = root["query"]?.jsonObject?.get("recentchanges")?.jsonArray ?: return emptyList()
        return arr.mapNotNull { elem ->
            val obj = elem.jsonObject
            val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val oldLen = obj["oldlen"]?.jsonPrimitive?.intOrNull ?: 0
            val newLen = obj["newlen"]?.jsonPrimitive?.intOrNull ?: 0
            RecentChangeItem(
                title = title,
                namespace = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0,
                user = obj["user"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                comment = obj["comment"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                timestamp = obj["timestamp"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                diffBytes = newLen - oldLen
            )
        }.distinctBy { it.title }
    }

    /**
     * Fetches a full-fidelity page of site-wide recent changes (`action=query&list=recentchanges`)
     * with `rccontinue` cursor pagination and lightweight namespace/bot/type filters.
     */
    suspend fun fetchRecentChangesPage(
        filter: RecentChangesFilter = RecentChangesFilter(),
        limit: Int = filter.effectiveLimit,
        continueToken: String? = null,
        bypassCache: Boolean = true
    ): RecentChangesPage {
        val params = linkedMapOf(
            "action" to "query",
            "list" to "recentchanges",
            "rcprop" to "title|ids|sizes|flags|user|userid|timestamp|comment|parsedcomment|tags",
            "rclimit" to limit.coerceIn(1, 500).toString(),
            "rcend" to filter.computeRcEndIso()
        )
        filter.rcNamespaceParam?.let { params["rcnamespace"] = it }
        filter.rcShowParam?.let { params["rcshow"] = it }
        filter.rcTypeParam?.let { params["rctype"] = it }
        if (!continueToken.isNullOrBlank()) {
            params["rccontinue"] = continueToken
        }

        val root = getJson(params = params, bypassCache = bypassCache)
        val err = root["error"]?.jsonObject
        if (err != null) {
            val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
            throw MediaWikiApiException(code = code.ifBlank { "api_error" }, info = info)
        }
        return parseRecentChangesPageJson(root)
    }

    internal fun parseRecentChangesPageJson(root: JsonObject): RecentChangesPage {
        val arr = root["query"]?.jsonObject?.get("recentchanges") as? JsonArray
            ?: return RecentChangesPage()
        val items = arr.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (title.isBlank()) return@mapNotNull null
            val rcId = obj["rcid"]?.jsonPrimitive?.longOrNull ?: 0L
            val type = obj["type"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "edit" }
            val ns = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0
            val pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0
            val revId = obj["revid"]?.jsonPrimitive?.longOrNull ?: 0L
            val oldRevId = obj["old_revid"]?.jsonPrimitive?.longOrNull ?: 0L
            val user = obj["user"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val userId = obj["userid"]?.jsonPrimitive?.intOrNull ?: 0
            val timestamp = obj["timestamp"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val oldLen = obj["oldlen"]?.jsonPrimitive?.intOrNull ?: 0
            val newLen = obj["newlen"]?.jsonPrimitive?.intOrNull ?: 0
            val comment = obj["comment"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val parsedComment = obj["parsedcomment"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val isMinor = obj["minor"]?.jsonPrimitive?.booleanOrNull == true ||
                obj["minor"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            val isNew = obj["new"]?.jsonPrimitive?.booleanOrNull == true ||
                obj["new"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true) ||
                type == "new"
            val isBot = obj["bot"]?.jsonPrimitive?.booleanOrNull == true ||
                obj["bot"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            val isAnon = obj["anon"]?.jsonPrimitive?.booleanOrNull == true ||
                obj["anon"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true) ||
                (userId <= 0 && WikiUserIdentity.isIpAddress(user))
            val tags = (obj["tags"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
                .orEmpty()

            RecentChangeEntry(
                rcId = rcId,
                type = type,
                namespace = ns,
                title = title,
                pageId = pageId,
                revId = revId,
                oldRevId = oldRevId,
                user = user,
                userId = userId,
                timestampIso = timestamp,
                oldLen = oldLen,
                newLen = newLen,
                comment = comment,
                parsedCommentHtml = parsedComment,
                isMinor = isMinor,
                isNew = isNew,
                isBot = isBot,
                isAnon = isAnon,
                tags = tags
            )
        }
        val nextContinue = root["continue"]?.jsonObject
            ?.get("rccontinue")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
        return RecentChangesPage(
            items = items,
            nextContinue = nextContinue
        )
    }

    /**
     * Fetches paginated revision history for a specific article (`action=query&prop=revisions`)
     * with `rvcontinue` streaming pagination.
     */
    suspend fun fetchPageRevisions(
        title: String,
        limit: Int = 30,
        continueToken: String? = null,
        bypassCache: Boolean = true
    ): PageRevisionsPage {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty()) { "词条标题不能为空" }
        val params = linkedMapOf(
            "action" to "query",
            "prop" to "revisions",
            "titles" to cleanTitle,
            "rvprop" to "ids|timestamp|flags|user|userid|size|comment|parsedcomment|tags",
            "rvlimit" to limit.coerceIn(1, 50).toString(),
            "redirects" to "1",
            "converttitles" to "1"
        )
        if (!continueToken.isNullOrBlank()) {
            params["rvcontinue"] = continueToken
        }
        val root = getJson(params = params, bypassCache = bypassCache)
        val err = root["error"]?.jsonObject
        if (err != null) {
            val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
            throw MediaWikiApiException(code = code.ifBlank { "api_error" }, info = info)
        }
        return parsePageRevisionsPageJson(root, fallbackTitle = cleanTitle)
    }

    internal fun parsePageRevisionsPageJson(
        root: JsonObject,
        fallbackTitle: String
    ): PageRevisionsPage {
        val pageObj = root["query"]?.jsonObject
            ?.get("pages")?.jsonArray
            ?.firstOrNull() as? JsonObject
            ?: return PageRevisionsPage(canonicalTitle = fallbackTitle)
        val canonicalTitle = pageObj["title"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() } ?: fallbackTitle
        val pageId = pageObj["pageid"]?.jsonPrimitive?.intOrNull ?: 0
        val ns = pageObj["ns"]?.jsonPrimitive?.intOrNull ?: 0
        val isMissing = pageObj["missing"]?.jsonPrimitive?.booleanOrNull == true ||
            pageObj["missing"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
        if (isMissing) {
            return PageRevisionsPage(canonicalTitle = canonicalTitle, pageId = 0, namespace = ns)
        }

        val revArr = pageObj["revisions"] as? JsonArray
            ?: return PageRevisionsPage(canonicalTitle = canonicalTitle, pageId = pageId, namespace = ns)
        val rawItems = revArr.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val revId = obj["revid"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            val parentId = obj["parentid"]?.jsonPrimitive?.longOrNull ?: 0L
            val user = obj["user"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val userId = obj["userid"]?.jsonPrimitive?.intOrNull ?: 0
            val timestamp = obj["timestamp"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val size = obj["size"]?.jsonPrimitive?.intOrNull
            val comment = obj["comment"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val parsedComment = obj["parsedcomment"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val isMinor = obj["minor"]?.jsonPrimitive?.booleanOrNull == true ||
                obj["minor"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            val isAnon = obj["anon"]?.jsonPrimitive?.booleanOrNull == true ||
                obj["anon"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true) ||
                (userId <= 0 && WikiUserIdentity.isIpAddress(user))
            val tags = (obj["tags"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
                .orEmpty()
            PageRevisionItem(
                revId = revId,
                parentId = parentId,
                title = canonicalTitle,
                namespace = ns,
                user = user,
                userId = userId,
                timestampIso = timestamp,
                sizeBytes = size,
                sizeDiff = null,
                comment = comment,
                parsedCommentHtml = parsedComment,
                isMinor = isMinor,
                isAnon = isAnon,
                tags = tags
            )
        }
        val itemsWithDeltas = WikiRevisionFormatters.computeRevisionSizeDiffs(rawItems)
        val nextContinue = root["continue"]?.jsonObject
            ?.get("rvcontinue")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
        return PageRevisionsPage(
            canonicalTitle = canonicalTitle,
            pageId = pageId,
            namespace = ns,
            items = itemsWithDeltas,
            nextContinue = nextContinue
        )
    }

    /**
     * Fetches revision metadata (`parentid`, editor, timestamp, size, summary, tags) for a single `revId`
     * when rendering a historical snapshot whose metadata wasn't supplied by the caller.
     */
    suspend fun fetchRevisionSnapshotMeta(revId: Long): ArticleRevisionSnapshot? {
        if (revId <= 0L) return null
        val root = getJson(
            mapOf(
                "action" to "query",
                "prop" to "revisions",
                "revids" to revId.toString(),
                "rvprop" to "ids|timestamp|flags|user|userid|size|comment|parsedcomment|tags"
            )
        )
        val pageObj = root["query"]?.jsonObject
            ?.get("pages")?.jsonArray
            ?.firstOrNull() as? JsonObject ?: return null
        val title = pageObj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val ns = pageObj["ns"]?.jsonPrimitive?.intOrNull ?: 0
        val revObj = (pageObj["revisions"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
        val resolvedRevId = revObj["revid"]?.jsonPrimitive?.longOrNull ?: revId
        val parentId = revObj["parentid"]?.jsonPrimitive?.longOrNull ?: 0L
        val comment = revObj["comment"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val parsedComment = revObj["parsedcomment"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val tags = (revObj["tags"] as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
            .orEmpty()
        return ArticleRevisionSnapshot(
            title = title,
            revId = resolvedRevId,
            parentId = parentId,
            namespace = ns,
            user = revObj["user"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
            userId = revObj["userid"]?.jsonPrimitive?.intOrNull ?: 0,
            timestampIso = revObj["timestamp"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
            comment = comment.ifBlank { WikiRevisionFormatters.extractPlainSummary(parsedComment) },
            sizeBytes = revObj["size"]?.jsonPrimitive?.intOrNull,
            sizeDiff = null,
            isMinor = revObj["minor"]?.jsonPrimitive?.booleanOrNull == true ||
                revObj["minor"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true),
            isNewPage = parentId <= 0L,
            tags = tags
        )
    }

    suspend fun fetchRandomTitles(limit: Int = 5): List<String> {
        val root = getJson(
            mapOf(
                "action" to "query",
                "list" to "random",
                "rnnamespace" to "0",
                "rnlimit" to limit.toString()
            )
        )
        val arr = root["query"]?.jsonObject?.get("random")?.jsonArray ?: return emptyList()
        return arr.mapNotNull { it.jsonObject["title"]?.jsonPrimitive?.contentOrNull }
    }

    suspend fun fetchFlowThreadComments(
        pageId: Int,
        offset: Int = 0,
        limit: Int = 30,
        bypassCache: Boolean = false
    ): Pair<List<FlowThreadComment>, List<FlowThreadComment>> {
        if (pageId <= 0) return emptyList<FlowThreadComment>() to emptyList()
        return runCatching {
            val root = getJson(
                params = mapOf(
                    "action" to "flowthread",
                    "type" to "list",
                    "pageid" to pageId.toString(),
                    "offset" to offset.toString(),
                    "limit" to limit.toString()
                ),
                bypassCache = bypassCache
            )
            val ft = root["flowthread"]?.jsonObject ?: return@runCatching emptyList<FlowThreadComment>() to emptyList()
            val popular = parseFlowThreadList(ft["popular"], isPopular = true)
            val posts = parseFlowThreadList(ft["posts"], isPopular = false)
            popular to posts
        }.getOrDefault(emptyList<FlowThreadComment>() to emptyList())
    }

    /**
     * Submits a new FlowThread comment or replies to an existing post (`action=flowthread&type=post`)
     * via HTTP `POST`. Throws [MediaWikiApiException] when the server rejects the write.
     */
    suspend fun postFlowThreadComment(
        pageId: Int,
        content: String,
        parentPostId: String? = null,
        useWikitext: Boolean = false
    ) {
        val params = buildFlowThreadPostParams(
            pageId = pageId,
            content = content,
            parentPostId = parentPostId,
            useWikitext = useWikitext
        )
        val root = postFormJson(params)
        val err = root["error"]?.jsonObject
        if (err != null) {
            val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
            throw MediaWikiApiException(
                code = code.ifBlank { "flowthread_error" },
                info = info.ifBlank { "评论提交被服务器拒绝" }
            )
        }
        if (!root.containsKey("flowthread")) {
            throw IOException("评论接口返回了非预期的响应格式")
        }
    }

    /**
     * Replies to a MediaWiki StructuredDiscussions (`Extension:Flow`) topic or specific post
     * (`action=flow&submodule=reply`) via authenticated HTTP `POST` with CSRF token.
     */
    suspend fun postFlowReply(
        topicPage: String,
        replyToId: String,
        content: String,
        csrfToken: String
    ) {
        val params = linkedMapOf(
            "action" to "flow",
            "submodule" to "reply",
            "page" to topicPage,
            "repreplyTo" to replyToId,
            "repcontent" to content,
            "repformat" to "wikitext",
            "token" to csrfToken,
            "format" to "json"
        )
        val root = postFormJson(params)
        val err = root["error"]?.jsonObject
        if (err != null) {
            val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
            throw MediaWikiApiException(
                code = code.ifBlank { "flow_reply_error" },
                info = info.ifBlank { "回复提交被服务器拒绝" }
            )
        }
        val status = root["flow"]?.jsonObject
            ?.get("reply")?.jsonObject
            ?.get("status")?.jsonPrimitive?.contentOrNull
        if (status != null && !status.equals("ok", ignoreCase = true)) {
            throw MediaWikiApiException("flow_reply_failed", "回复未能成功提交（$status）")
        }
        if (!root.containsKey("flow")) {
            throw IOException("实时讨论回复接口返回了非预期的响应格式")
        }
    }

    /**
     * Creates a new topic on a MediaWiki StructuredDiscussions (`Extension:Flow`) board
     * (`action=flow&submodule=new-topic`) via authenticated HTTP `POST` with CSRF token.
     */
    suspend fun createFlowTopic(
        boardPage: String,
        topicTitle: String,
        content: String,
        csrfToken: String
    ) {
        val params = linkedMapOf(
            "action" to "flow",
            "submodule" to "new-topic",
            "page" to boardPage,
            "nttopic" to topicTitle,
            "ntcontent" to content,
            "ntformat" to "wikitext",
            "token" to csrfToken,
            "format" to "json"
        )
        val root = postFormJson(params)
        val err = root["error"]?.jsonObject
        if (err != null) {
            val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
            throw MediaWikiApiException(
                code = code.ifBlank { "flow_new_topic_error" },
                info = info.ifBlank { "新话题提交被服务器拒绝" }
            )
        }
        val status = root["flow"]?.jsonObject
            ?.get("new-topic")?.jsonObject
            ?.get("status")?.jsonPrimitive?.contentOrNull
        if (status != null && !status.equals("ok", ignoreCase = true)) {
            throw MediaWikiApiException("flow_new_topic_failed", "新话题未能成功发布（$status）")
        }
        if (!root.containsKey("flow")) {
            throw IOException("实时讨论发帖接口返回了非预期的响应格式")
        }
    }

    /**
     * Fetches the next page of topics on a StructuredDiscussions (`Extension:Flow`) board
     * (`action=flow&submodule=view-topiclist&vtlformat=html`) for streaming pagination.
     */
    suspend fun fetchFlowTopicListJson(
        boardPage: String,
        offset: String? = null,
        offsetId: String? = null,
        sortBy: String = "updated",
        limit: Int = 10
    ): JsonObject {
        val params = linkedMapOf(
            "action" to "flow",
            "submodule" to "view-topiclist",
            "page" to boardPage,
            "vtllimit" to limit.coerceIn(1, 25).toString(),
            "vtloffset-dir" to "fwd",
            "vtlsortby" to sortBy.ifBlank { "updated" },
            "vtlformat" to "html"
        )
        if (!offset.isNullOrBlank()) {
            params["vtloffset"] = offset
        }
        if (!offsetId.isNullOrBlank()) {
            params["vtloffset-id"] = offsetId
        }
        val root = getJson(params = params, bypassCache = true)
        val err = root["error"]?.jsonObject
        if (err != null) {
            val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
            throw MediaWikiApiException(
                code = code.ifBlank { "flow_topiclist_error" },
                info = info.ifBlank { "加载更多话题失败" }
            )
        }
        return root
    }

    /**
     * Batch-resolves THBWiki user avatars (`img.useravatar`) and achievement titles (`a.achievtitle`)
     * for Flow paginated authors in a single lightweight `action=parse` call.
     */
    suspend fun fetchFlowAuthorBadgesHtml(usernames: List<String>): String? {
        if (usernames.isEmpty()) return null
        val snippet = buildString {
            usernames.forEachIndexed { idx, rawName ->
                val safeName = rawName
                    .replace("[", "")
                    .replace("]", "")
                    .replace("|", "")
                    .trim()
                if (safeName.isNotEmpty()) {
                    append("<span id=\"flow-u-").append(idx).append("\">[[用户:")
                    append(safeName)
                    append("]]</span> ")
                }
            }
        }.trim()
        if (snippet.isEmpty()) return null
        val root = getJson(
            params = linkedMapOf(
                "action" to "parse",
                "contentmodel" to "wikitext",
                "prop" to "text",
                "disablelimitreport" to "1",
                "disableeditsection" to "1",
                "text" to snippet
            ),
            bypassCache = false
        )
        return root["parse"]?.jsonObject
            ?.get("text")?.jsonObject
            ?.get("*")?.jsonPrimitive?.contentOrNull
    }

    private fun parseFlowThreadList(element: JsonElement?, isPopular: Boolean): List<FlowThreadComment> {
        val arr = element as? JsonArray ?: return emptyList()
        return arr.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val rawText = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val cleanText = rawText
                .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("<[^>]+>"), "")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&nbsp;", " ")
                .replace("&#160;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace(Regex("\n{3,}"), "\n\n")
                .trim()
            if (cleanText.isBlank()) return@mapNotNull null
            FlowThreadComment(
                id = id,
                userId = obj["userid"]?.jsonPrimitive?.intOrNull ?: 0,
                username = obj["username"]?.jsonPrimitive?.contentOrNull ?: "匿名访客",
                text = cleanText,
                timestamp = obj["timestamp"]?.jsonPrimitive?.longOrNull ?: 0L,
                parentId = obj["parentid"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                likeCount = obj["like"]?.jsonPrimitive?.intOrNull ?: 0,
                isPopular = isPopular
            )
        }
    }

    /**
     * Fetches MediaWiki user metadata (`action=query&list=users&ususers=<name>&usprop=editcount|registration|groups|gender`).
     */
    suspend fun fetchUserInfo(username: String): WikiUserInfo {
        val normalized = WikiUserIdentity.normalizeUsername(username)
        if (WikiUserIdentity.isAnonymousPlaceholder(normalized)) {
            return WikiUserInfo(
                username = normalized.ifBlank { "匿名访客" },
                accountKind = WikiUserAccountKind.ANONYMOUS_GUEST
            )
        }
        val root = getJson(
            mapOf(
                "action" to "query",
                "list" to "users",
                "ususers" to normalized,
                "usprop" to "editcount|registration|groups|gender"
            )
        )
        return parseUserInfoJson(root, requestedUsername = normalized)
    }

    internal fun parseUserInfoJson(root: JsonObject, requestedUsername: String): WikiUserInfo {
        val fallbackName = WikiUserIdentity.normalizeUsername(requestedUsername).ifBlank { "匿名访客" }
        val userObj = root["query"]?.jsonObject
            ?.get("users")?.jsonArray
            ?.firstOrNull() as? JsonObject
            ?: return WikiUserInfo(
                username = fallbackName,
                accountKind = if (WikiUserIdentity.isIpAddress(fallbackName)) {
                    WikiUserAccountKind.IP_ADDRESS
                } else {
                    WikiUserAccountKind.MISSING
                }
            )

        val resolvedName = userObj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            .ifBlank { fallbackName }
        val isInvalid = userObj["invalid"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
        val isMissing = userObj["missing"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
        val userId = userObj["userid"]?.jsonPrimitive?.intOrNull ?: 0

        if (isInvalid || WikiUserIdentity.isIpAddress(resolvedName)) {
            val kind = if (WikiUserIdentity.isIpAddress(resolvedName)) {
                WikiUserAccountKind.IP_ADDRESS
            } else {
                WikiUserAccountKind.ANONYMOUS_GUEST
            }
            return WikiUserInfo(
                userId = 0,
                username = resolvedName,
                accountKind = kind
            )
        }

        if (isMissing || userId <= 0) {
            return WikiUserInfo(
                userId = 0,
                username = resolvedName,
                accountKind = WikiUserAccountKind.MISSING
            )
        }

        val editCount = userObj["editcount"]?.jsonPrimitive?.intOrNull
        val registration = userObj["registration"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val groups = (userObj["groups"] as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { g -> g.isNotEmpty() } }
            .orEmpty()
        val gender = userObj["gender"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "unknown" }

        return WikiUserInfo(
            userId = userId,
            username = resolvedName,
            editCount = editCount,
            registrationIso = registration,
            groups = groups,
            gender = gender,
            accountKind = WikiUserAccountKind.REGISTERED
        )
    }

    /**
     * Fetches recent user edits (`action=query&list=usercontribs&ucuser=<name>&uclimit=30&ucprop=title|timestamp|comment|sizediff`).
     * Supports both registered users and IP addresses, plus optional `uccontinue` pagination.
     */
    suspend fun fetchUserContributions(
        username: String,
        limit: Int = 30,
        continueToken: String? = null
    ): UserContributionsPage {
        val normalized = WikiUserIdentity.normalizeUsername(username)
        if (WikiUserIdentity.isAnonymousPlaceholder(normalized)) {
            return UserContributionsPage()
        }
        val params = mutableMapOf(
            "action" to "query",
            "list" to "usercontribs",
            "ucuser" to normalized,
            "uclimit" to limit.coerceIn(1, 50).toString(),
            "ucprop" to "ids|title|timestamp|comment|sizediff|flags"
        )
        if (!continueToken.isNullOrBlank()) {
            params["uccontinue"] = continueToken
        }
        val root = getJson(params)
        val err = root["error"]?.jsonObject
        if (err != null) {
            val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
            throw MediaWikiApiException(code = code.ifBlank { "api_error" }, info = info)
        }
        return parseUserContributionsJson(root)
    }

    internal fun parseUserContributionsJson(root: JsonObject): UserContributionsPage {
        val arr = root["query"]?.jsonObject?.get("usercontribs") as? JsonArray
            ?: return UserContributionsPage()
        val items = arr.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (title.isBlank()) return@mapNotNull null
            UserContributionItem(
                revId = obj["revid"]?.jsonPrimitive?.longOrNull ?: 0L,
                title = title,
                namespace = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0,
                timestampIso = obj["timestamp"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                comment = obj["comment"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                sizeDiff = obj["sizediff"]?.jsonPrimitive?.intOrNull,
                isNewPage = obj["new"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true),
                isMinor = obj["minor"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            )
        }
        val nextContinue = root["continue"]?.jsonObject
            ?.get("uccontinue")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
        return UserContributionsPage(
            items = items,
            nextContinue = nextContinue
        )
    }

    /**
     * Queries MediaWiki `list=allusers` with optional prefix search (`auprefix`), group filter
     * (`augroup`, e.g. `"sysop|bureaucrat"` or `"bot"`), recent activity (`auactiveusers`),
     * edits-only (`auwitheditsonly`), and cursor continuation (`aufrom`).
     */
    suspend fun fetchAllUsers(
        prefix: String = "",
        group: String? = null,
        activeOnly: Boolean = false,
        withEditsOnly: Boolean = false,
        continueFrom: String? = null,
        limit: Int = 30
    ): WikiMemberDirectoryPage {
        val params = mutableMapOf(
            "action" to "query",
            "list" to "allusers",
            "auprop" to "editcount|groups|registration",
            "aulimit" to limit.coerceIn(1, 100).toString()
        )
        val cleanPrefix = prefix.trim()
        if (cleanPrefix.isNotEmpty()) {
            params["auprefix"] = cleanPrefix
        }
        val cleanGroup = group?.trim().orEmpty()
        if (cleanGroup.isNotEmpty()) {
            params["augroup"] = cleanGroup
        }
        if (activeOnly) {
            params["auactiveusers"] = "1"
        }
        if (withEditsOnly) {
            params["auwitheditsonly"] = "1"
        }
        val cleanContinue = continueFrom?.trim().orEmpty()
        if (cleanContinue.isNotEmpty()) {
            params["aufrom"] = cleanContinue
        }

        val root = getJson(params)
        val err = root["error"]?.jsonObject
        if (err != null) {
            val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
            throw MediaWikiApiException(code = code.ifBlank { "api_error" }, info = info)
        }
        return parseAllUsersJson(root)
    }

    internal fun parseAllUsersJson(root: JsonObject): WikiMemberDirectoryPage {
        val arr = root["query"]?.jsonObject?.get("allusers") as? JsonArray
            ?: return WikiMemberDirectoryPage()
        val items = arr.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (name.isBlank()) return@mapNotNull null
            val userId = obj["userid"]?.jsonPrimitive?.intOrNull ?: 0
            val editCount = obj["editcount"]?.jsonPrimitive?.intOrNull ?: 0
            val registration = obj["registration"]?.jsonPrimitive?.contentOrNull
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            val groups = (obj["groups"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { g -> g.isNotEmpty() } }
                .orEmpty()
            val recentActions = obj["recentactions"]?.jsonPrimitive?.intOrNull
            WikiMemberItem(
                userId = userId,
                username = name,
                editCount = editCount,
                registrationIso = registration,
                groups = groups,
                recentActions = recentActions
            )
        }
        val nextContinueFrom = root["continue"]?.jsonObject
            ?.get("aufrom")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
        return WikiMemberDirectoryPage(
            items = items,
            nextContinueFrom = nextContinueFrom
        )
    }

    /**
     * Fetches live site user & wiki statistics (`action=query&meta=siteinfo&siprop=statistics`).
     */
    suspend fun fetchSiteUserStats(): WikiSiteUserStats {
        val root = getJson(
            mapOf(
                "action" to "query",
                "meta" to "siteinfo",
                "siprop" to "statistics"
            )
        )
        return parseSiteUserStatsJson(root)
    }

    internal fun parseSiteUserStatsJson(root: JsonObject): WikiSiteUserStats {
        val stats = root["query"]?.jsonObject?.get("statistics") as? JsonObject
            ?: return WikiSiteUserStats()
        return WikiSiteUserStats(
            totalUsers = stats["users"]?.jsonPrimitive?.intOrNull ?: 0,
            activeUsers = stats["activeusers"]?.jsonPrimitive?.intOrNull ?: 0,
            adminCount = stats["admins"]?.jsonPrimitive?.intOrNull ?: 0,
            totalArticles = stats["articles"]?.jsonPrimitive?.intOrNull ?: 0,
            totalEdits = stats["edits"]?.jsonPrimitive?.intOrNull ?: 0
        )
    }
}
