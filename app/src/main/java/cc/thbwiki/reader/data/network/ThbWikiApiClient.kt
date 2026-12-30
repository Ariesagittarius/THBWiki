package cc.thbwiki.reader.data.network

import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.CategoryMembersPage
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.SitewideFlowThreadPage
import cc.thbwiki.reader.data.model.PageRevisionsPage
import cc.thbwiki.reader.data.model.RecentChangeItem
import cc.thbwiki.reader.data.model.RecentChangesFilter
import cc.thbwiki.reader.data.model.RecentChangesPage
import cc.thbwiki.reader.data.model.SearchResultItem
import cc.thbwiki.reader.data.model.SmwProperty
import cc.thbwiki.reader.data.model.SmwQueryResponse
import cc.thbwiki.reader.data.model.SubjectSemanticProperty
import cc.thbwiki.reader.data.model.UserContributionsPage
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiMemberDirectoryPage
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.model.WikiQueryParams
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.model.WikiSiteUserStats
import cc.thbwiki.reader.data.model.WikiUserInfo
import cc.thbwiki.reader.data.settings.ContentRatingLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.CacheControl
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.parser.Parser
import java.io.IOException

class MediaWikiApiException(
    val code: String,
    val info: String
) : IOException("MediaWiki API [$code]: $info")

/**
 * Low-level HTTP transport and shared MediaWiki text/parameter helpers used by domain API delegates.
 * Keeps the dependency graph strictly acyclic: domain APIs depend only on [ThbWikiApiTransport],
 * while [ThbWikiApiClient] acts as the stable public facade composing them.
 */
internal class ThbWikiApiTransport(
    val okHttpClient: OkHttpClient,
    val json: Json,
    private val apiBaseUrlProvider: () -> String
) {
    companion object {
        const val DEFAULT_API_USELANG = "zh-hans"

        fun buildFullPageParseParams(
            title: String,
            extraQueryParams: Map<String, String> = emptyMap(),
            section: String? = null
        ): Map<String, String> {
            val sanitizedExtra = WikiQueryParams.sanitizeApiParseExtraParams(extraQueryParams)
            return buildMap {
                put("action", "parse")
                put("page", title)
                put("uselang", DEFAULT_API_USELANG)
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

    suspend fun getJson(
        params: Map<String, String>,
        bypassCache: Boolean = false,
        readTimeoutSeconds: Long? = null
    ): JsonObject = getJsonElement(
        params = params,
        bypassCache = bypassCache,
        readTimeoutSeconds = readTimeoutSeconds
    ).jsonObject

    suspend fun getJsonElement(
        params: Map<String, String>,
        bypassCache: Boolean = false,
        readTimeoutSeconds: Long? = null
    ): kotlinx.serialization.json.JsonElement = withContext(Dispatchers.IO) {
        val urlBuilder = apiBaseUrlProvider().toHttpUrl().newBuilder()
            .addQueryParameter("format", "json")
            .addQueryParameter("formatversion", "2")
        params.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }

        val requestBuilder = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", ThbWikiSiteConfig.USER_AGENT)
            .header("Referer", ThbWikiSiteConfig.REFERER)
            .header("Accept", "application/json")
        if (bypassCache) {
            requestBuilder.cacheControl(CacheControl.FORCE_NETWORK)
        }

        val callClient = if (readTimeoutSeconds != null && readTimeoutSeconds > 0L) {
            okHttpClient.newBuilder()
                .readTimeout(readTimeoutSeconds, java.util.concurrent.TimeUnit.SECONDS)
                .build()
        } else {
            okHttpClient
        }

        callClient.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${response.message}")
            }
            val bodyStr = response.body?.string().orEmpty()
            if (bodyStr.isBlank()) throw IOException("Empty response from THBWiki API")
            json.parseToJsonElement(bodyStr)
        }
    }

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
            .header("User-Agent", ThbWikiSiteConfig.USER_AGENT)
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

    suspend fun postMultipartJson(
        fields: Map<String, String>,
        fileFieldName: String,
        fileName: String,
        mimeType: String,
        fileBytes: ByteArray,
        queryParams: Map<String, String> = emptyMap()
    ): JsonObject = withContext(Dispatchers.IO) {
        val urlBuilder = apiBaseUrlProvider().toHttpUrl().newBuilder()
            .addQueryParameter("format", "json")
            .addQueryParameter("formatversion", "2")
        queryParams.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }

        val multipartBuilder = MultipartBody.Builder().setType(MultipartBody.FORM)
        fields.forEach { (k, v) -> multipartBuilder.addFormDataPart(k, v) }
        val mediaType = mimeType.toMediaTypeOrNull() ?: "application/octet-stream".toMediaTypeOrNull()
        multipartBuilder.addFormDataPart(
            name = fileFieldName,
            filename = fileName,
            body = fileBytes.toRequestBody(mediaType)
        )

        val request = Request.Builder()
            .url(urlBuilder.build())
            .post(multipartBuilder.build())
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("User-Agent", ThbWikiSiteConfig.USER_AGENT)
            .header("Referer", ThbWikiSiteConfig.REFERER)
            .header("Accept", "application/json")
            .build()

        val uploadClient = okHttpClient.newBuilder()
            .writeTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
            .build()

        uploadClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${response.message}")
            }
            val bodyStr = response.body?.string().orEmpty()
            if (bodyStr.isBlank()) throw IOException("Empty response from THBWiki API")
            json.parseToJsonElement(bodyStr).jsonObject
        }
    }

    suspend fun fetchRenderedPageHtml(title: String): String = withContext(Dispatchers.IO) {
        val url = ThbWikiSiteConfig.INDEX_URL.toHttpUrl().newBuilder()
            .addQueryParameter("title", title)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", ThbWikiSiteConfig.USER_AGENT)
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

    fun unescapeHtml(text: String): String =
        if (text.contains('&')) Parser.unescapeEntities(text, false) else text

    fun cleanPageDescription(desc: String): String {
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
}

class ThbWikiApiClient(
    internal val okHttpClient: OkHttpClient,
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
    private val apiBaseUrlProvider: () -> String = { ThbWikiSiteConfig.API_BASE }
) {
    companion object {
        val API_BASE: String get() = ThbWikiSiteConfig.API_BASE
        val SITE_BASE: String get() = ThbWikiSiteConfig.SITE_BASE
        val USER_AGENT: String get() = ThbWikiSiteConfig.USER_AGENT
        const val DEFAULT_API_USELANG = ThbWikiApiTransport.DEFAULT_API_USELANG

        /**
         * Builds the `GET api.php?action=parse` query map for a full-page parse, safely merging
         * any custom `#urlget` [extraQueryParams] through [WikiQueryParams.sanitizeApiParseExtraParams]
         * so arbitrary wiki links can never tamper with MediaWiki API reserved parameters.
         */
        fun buildFullPageParseParams(
            title: String,
            extraQueryParams: Map<String, String> = emptyMap(),
            section: String? = null
        ): Map<String, String> = ThbWikiApiTransport.buildFullPageParseParams(
            title = title,
            extraQueryParams = extraQueryParams,
            section = section
        )

        /**
         * Builds the exact MediaWiki `action=flowthread` form parameters for posting a new comment
         * or replying to an existing comment ([parentPostId]).
         */
        fun buildFlowThreadPostParams(
            pageId: Int,
            content: String,
            parentPostId: String? = null,
            useWikitext: Boolean = false
        ): Map<String, String> = ThbWikiApiTransport.buildFlowThreadPostParams(
            pageId = pageId,
            content = content,
            parentPostId = parentPostId,
            useWikitext = useWikitext
        )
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

    private val transport = ThbWikiApiTransport(okHttpClient, json, apiBaseUrlProvider)
    private val articleParseApi = ThbWikiArticleParseApi(transport)
    private val searchAndSmwApi = ThbWikiSearchAndSmwApi(transport, articleParseApi)
    private val communityAndHistoryApi = ThbWikiCommunityAndHistoryApi(transport)

    // --- Core HTTP transport ---

    internal suspend fun getJson(
        params: Map<String, String>,
        bypassCache: Boolean = false,
        readTimeoutSeconds: Long? = null
    ): JsonObject = transport.getJson(
        params = params,
        bypassCache = bypassCache,
        readTimeoutSeconds = readTimeoutSeconds
    )

    internal suspend fun getJsonElement(
        params: Map<String, String>,
        bypassCache: Boolean = false,
        readTimeoutSeconds: Long? = null
    ): kotlinx.serialization.json.JsonElement = transport.getJsonElement(
        params = params,
        bypassCache = bypassCache,
        readTimeoutSeconds = readTimeoutSeconds
    )

    /**
     * Executes a standard MediaWiki API `POST` (`application/x-www-form-urlencoded`) request,
     * always bypassing HTTP cache and encoding `format=json&formatversion=2`.
     */
    suspend fun postFormJson(
        params: Map<String, String>,
        queryParams: Map<String, String> = emptyMap()
    ): JsonObject = transport.postFormJson(params = params, queryParams = queryParams)

    /**
     * Executes a multipart/form-data MediaWiki API `POST` (e.g., `action=upload`),
     * always bypassing HTTP cache and encoding `format=json&formatversion=2`.
     */
    suspend fun postMultipartJson(
        fields: Map<String, String>,
        fileFieldName: String,
        fileName: String,
        mimeType: String,
        fileBytes: ByteArray,
        queryParams: Map<String, String> = emptyMap()
    ): JsonObject = transport.postMultipartJson(
        fields = fields,
        fileFieldName = fileFieldName,
        fileName = fileName,
        mimeType = mimeType,
        fileBytes = fileBytes,
        queryParams = queryParams
    )

    /**
     * Fetches the full server-rendered MediaWiki HTML for a page (used for THBWiki Collision /
     * Disambiguation pages where the entry list is injected outside `.mw-parser-output`).
     */
    suspend fun fetchRenderedPageHtml(title: String): String = transport.fetchRenderedPageHtml(title)

    // --- Article fetching, parsing, summaries & charts ---

    suspend fun fetchPageSummaries(
        titles: List<String>,
        thumbSize: Int = 420
    ): List<WikiPageSummary> = articleParseApi.fetchPageSummaries(titles, thumbSize)

    suspend fun fetchFileContentRatings(
        fileNames: Collection<String>
    ): Map<String, ContentRatingLevel> = articleParseApi.fetchFileContentRatings(fileNames)

    suspend fun fetchFullPageParse(
        title: String,
        extraQueryParams: Map<String, String> = emptyMap()
    ): FullPageParseResponse = articleParseApi.fetchFullPageParse(title, extraQueryParams)

    suspend fun fetchFullPageParseByOldId(
        oldId: Long,
        fallbackTitle: String = ""
    ): FullPageParseResponse = articleParseApi.fetchFullPageParseByOldId(oldId, fallbackTitle)

    suspend fun fetchPageHtml(title: String): String = articleParseApi.fetchPageHtml(title)

    suspend fun fetchPageHeadHtml(title: String): String = articleParseApi.fetchPageHeadHtml(title)

    fun parseJqPlotCharts(headHtml: String): List<WikiBlock.StatChart> =
        articleParseApi.parseJqPlotCharts(headHtml)

    suspend fun fetchRawWikitext(title: String): Pair<String, String> =
        articleParseApi.fetchRawWikitext(title)

    suspend fun fetchRandomTitles(limit: Int = 5): List<String> =
        articleParseApi.fetchRandomTitles(limit)

    suspend fun fetchLatestRevisionIds(titles: List<String>): Map<String, cc.thbwiki.reader.data.model.RemoteRevisionHead> =
        articleParseApi.fetchLatestRevisionIds(titles)

    // --- Categories, namespaces, search & Semantic MediaWiki (SMW) ---

    suspend fun fetchCategoryMembersDetailed(
        categoryTitle: String,
        limit: Int = 80,
        continueToken: String? = null
    ): CategoryMembersPage = searchAndSmwApi.fetchCategoryMembersDetailed(categoryTitle, limit, continueToken)

    suspend fun fetchSmwProperties(title: String): List<SmwProperty> =
        searchAndSmwApi.fetchSmwProperties(title)

    suspend fun querySmwTitles(smwQuery: String, limit: Int = 24): List<String> =
        searchAndSmwApi.querySmwTitles(smwQuery, limit)

    suspend fun fetchCategoryMembers(category: String, limit: Int = 24): List<String> =
        searchAndSmwApi.fetchCategoryMembers(category, limit)

    suspend fun fetchCategoryMembersPaged(
        category: String,
        limit: Int = 24,
        continueToken: String? = null
    ): Pair<List<String>, String?> = searchAndSmwApi.fetchCategoryMembersPaged(category, limit, continueToken)

    suspend fun fetchCategoryMembersWithSummaries(
        category: String,
        limit: Int = 24,
        continueToken: String? = null,
        thumbSize: Int = 320,
        randomizeStart: Boolean = false
    ): Pair<List<WikiPageSummary>, String?> =
        searchAndSmwApi.fetchCategoryMembersWithSummaries(
            category = category,
            limit = limit,
            continueToken = continueToken,
            thumbSize = thumbSize,
            randomizeStart = randomizeStart
        )

    suspend fun fetchRandomNamespacePagesWithSummaries(
        namespaceId: Int,
        limit: Int = 24,
        continueToken: String? = null,
        thumbSize: Int = 320
    ): Pair<List<WikiPageSummary>, String?> =
        searchAndSmwApi.fetchRandomNamespacePagesWithSummaries(
            namespaceId = namespaceId,
            limit = limit,
            continueToken = continueToken,
            thumbSize = thumbSize
        )

    suspend fun fetchNamespacePagesWithSummaries(
        namespaceId: Int,
        prefix: String = "",
        limit: Int = 24,
        continueToken: String? = null,
        thumbSize: Int = 320
    ): Pair<List<WikiPageSummary>, String?> =
        searchAndSmwApi.fetchNamespacePagesWithSummaries(namespaceId, prefix, limit, continueToken, thumbSize)

    internal fun parseGeneratorPageSummaries(root: JsonObject): List<WikiPageSummary> =
        searchAndSmwApi.parseGeneratorPageSummaries(root)

    suspend fun fetchNamespacePages(namespaceId: Int, prefix: String = "", limit: Int = 24): List<String> =
        searchAndSmwApi.fetchNamespacePages(namespaceId, prefix, limit)

    suspend fun fetchNamespacePagesPaged(
        namespaceId: Int,
        prefix: String = "",
        limit: Int = 24,
        continueToken: String? = null
    ): Pair<List<String>, String?> =
        searchAndSmwApi.fetchNamespacePagesPaged(namespaceId, prefix, limit, continueToken)

    suspend fun searchInScope(
        query: String,
        categoryName: String? = null,
        namespaceId: Int? = null,
        limit: Int = 24
    ): List<String> = searchAndSmwApi.searchInScope(query, categoryName, namespaceId, limit)

    suspend fun searchPrefix(prefix: String, limit: Int = 10): List<String> =
        searchAndSmwApi.searchPrefix(prefix, limit)

    suspend fun searchFullText(
        query: String,
        offset: Int = 0,
        limit: Int = 20,
        namespaces: String = "0|506|508|512",
        titleOnly: Boolean = false
    ): List<SearchResultItem> = searchAndSmwApi.searchFullText(query, offset, limit, namespaces, titleOnly)

    suspend fun executeSmwAsk(query: String): SmwQueryResponse =
        searchAndSmwApi.executeSmwAsk(query)

    suspend fun browseSmwProperties(search: String = "", limit: Int = 40): List<String> =
        searchAndSmwApi.browseSmwProperties(search, limit)

    suspend fun browseSmwPropertyValues(
        property: String,
        search: String = "",
        limit: Int = 24
    ): List<String> = searchAndSmwApi.browseSmwPropertyValues(property, search, limit)

    suspend fun fetchSubjectSemanticProperties(subject: String): List<SubjectSemanticProperty> =
        searchAndSmwApi.fetchSubjectSemanticProperties(subject)

    // --- Recent changes, revisions, Flow/FlowThread discussions, users & site stats ---

    suspend fun fetchRecentChanges(limit: Int = 18): List<RecentChangeItem> =
        communityAndHistoryApi.fetchRecentChanges(limit)

    suspend fun fetchRecentChangesPage(
        filter: RecentChangesFilter = RecentChangesFilter(),
        limit: Int = filter.effectiveLimit,
        continueToken: String? = null,
        bypassCache: Boolean = true
    ): RecentChangesPage = communityAndHistoryApi.fetchRecentChangesPage(filter, limit, continueToken, bypassCache)

    internal fun parseRecentChangesPageJson(root: JsonObject): RecentChangesPage =
        communityAndHistoryApi.parseRecentChangesPageJson(root)

    suspend fun fetchPageRevisions(
        title: String,
        limit: Int = 30,
        continueToken: String? = null,
        bypassCache: Boolean = true
    ): PageRevisionsPage = communityAndHistoryApi.fetchPageRevisions(title, limit, continueToken, bypassCache)

    internal fun parsePageRevisionsPageJson(
        root: JsonObject,
        fallbackTitle: String
    ): PageRevisionsPage = communityAndHistoryApi.parsePageRevisionsPageJson(root, fallbackTitle)

    suspend fun fetchRevisionSnapshotMeta(revId: Long): ArticleRevisionSnapshot? =
        communityAndHistoryApi.fetchRevisionSnapshotMeta(revId)

    suspend fun fetchFlowThreadComments(
        pageId: Int,
        offset: Int = 0,
        limit: Int = 30,
        bypassCache: Boolean = false
    ): Pair<List<FlowThreadComment>, List<FlowThreadComment>> =
        communityAndHistoryApi.fetchFlowThreadComments(pageId, offset, limit, bypassCache)

    suspend fun fetchSitewideFlowThreadComments(
        limit: Int = 20,
        offset: Int = 0,
        bypassCache: Boolean = true
    ): SitewideFlowThreadPage =
        communityAndHistoryApi.fetchSitewideFlowThreadComments(limit, offset, bypassCache)

    suspend fun postFlowThreadComment(
        pageId: Int,
        content: String,
        parentPostId: String? = null,
        useWikitext: Boolean = false
    ) = communityAndHistoryApi.postFlowThreadComment(pageId, content, parentPostId, useWikitext)

    suspend fun postFlowReply(
        topicPage: String,
        replyToId: String,
        content: String,
        csrfToken: String
    ) = communityAndHistoryApi.postFlowReply(topicPage, replyToId, content, csrfToken)

    suspend fun createFlowTopic(
        boardPage: String,
        topicTitle: String,
        content: String,
        csrfToken: String
    ) = communityAndHistoryApi.createFlowTopic(boardPage, topicTitle, content, csrfToken)

    suspend fun fetchFlowTopicListJson(
        boardPage: String,
        offset: String? = null,
        offsetId: String? = null,
        sortBy: String = "updated",
        limit: Int = 10
    ): JsonObject = communityAndHistoryApi.fetchFlowTopicListJson(boardPage, offset, offsetId, sortBy, limit)

    suspend fun fetchFlowAuthorBadgesHtml(usernames: List<String>): String? =
        communityAndHistoryApi.fetchFlowAuthorBadgesHtml(usernames)

    suspend fun fetchUserInfo(username: String): WikiUserInfo =
        communityAndHistoryApi.fetchUserInfo(username)

    internal fun parseUserInfoJson(root: JsonObject, requestedUsername: String): WikiUserInfo =
        communityAndHistoryApi.parseUserInfoJson(root, requestedUsername)

    suspend fun fetchUserContributions(
        username: String,
        limit: Int = 30,
        continueToken: String? = null
    ): UserContributionsPage = communityAndHistoryApi.fetchUserContributions(username, limit, continueToken)

    internal fun parseUserContributionsJson(root: JsonObject): UserContributionsPage =
        communityAndHistoryApi.parseUserContributionsJson(root)

    suspend fun fetchAllUsers(
        prefix: String = "",
        group: String? = null,
        activeOnly: Boolean = false,
        withEditsOnly: Boolean = false,
        continueFrom: String? = null,
        limit: Int = 30
    ): WikiMemberDirectoryPage =
        communityAndHistoryApi.fetchAllUsers(prefix, group, activeOnly, withEditsOnly, continueFrom, limit)

    internal fun parseAllUsersJson(root: JsonObject): WikiMemberDirectoryPage =
        communityAndHistoryApi.parseAllUsersJson(root)

    suspend fun fetchSiteUserStats(): WikiSiteUserStats =
        communityAndHistoryApi.fetchSiteUserStats()

    internal fun parseSiteUserStatsJson(root: JsonObject): WikiSiteUserStats =
        communityAndHistoryApi.parseSiteUserStatsJson(root)
}
