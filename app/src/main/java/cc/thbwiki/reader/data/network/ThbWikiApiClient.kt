package cc.thbwiki.reader.data.network

import cc.thbwiki.reader.data.model.CategoryMembersPage
import cc.thbwiki.reader.data.model.ChartDataPoint
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.RecentChangeItem
import cc.thbwiki.reader.data.model.SearchResultItem
import cc.thbwiki.reader.data.model.SmwProperty
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.model.WikiSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.parser.Parser
import java.io.IOException

class ThbWikiApiClient(
    private val okHttpClient: OkHttpClient,
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true }
) {
    companion object {
        const val API_BASE = "https://thwiki.cc/api.php"
        const val SITE_BASE = "https://thwiki.cc"
        const val USER_AGENT = "THBWikiNativeAndroid/1.2.0 (Personal Pure-Native Reader)"
    }

    data class ParseBootstrapResponse(
        val pageId: Int,
        val title: String,
        val displayTitle: String,
        val sections: List<WikiSection>,
        val leadHtml: String,
        val categories: List<String>,
        val redirectFragment: String? = null
    )

    private suspend fun getJson(params: Map<String, String>): JsonObject = withContext(Dispatchers.IO) {
        val urlBuilder = API_BASE.toHttpUrl().newBuilder()
            .addQueryParameter("format", "json")
            .addQueryParameter("formatversion", "2")
        params.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }

        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", USER_AGENT)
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
        val url = "$SITE_BASE/index.php".toHttpUrl().newBuilder()
            .addQueryParameter("title", title)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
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
        return pages.mapNotNull { elem ->
            val obj = elem.jsonObject
            if (obj["missing"]?.jsonPrimitive?.contentOrNull == "true") return@mapNotNull null
            val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0
            val ns = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0
            val rawDesc = obj["pagedesc"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val desc = cleanPageDescription(unescapeHtml(rawDesc))
            val thumb = obj["thumbnail"]?.jsonObject?.get("source")?.jsonPrimitive?.contentOrNull
            val orig = obj["original"]?.jsonObject?.get("source")?.jsonPrimitive?.contentOrNull
            val iiUrl = obj["imageinfo"]?.jsonArray?.firstOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            val shortPath = obj["shorturl"]?.jsonPrimitive?.contentOrNull
            val fullShortUrl = shortPath?.let {
                if (it.startsWith("http")) it else "$SITE_BASE$it"
            }
            val cats = obj["categories"]?.jsonArray?.mapNotNull {
                it.jsonObject["title"]?.jsonPrimitive?.contentOrNull
                    ?.removePrefix("分类:")
                    ?.removePrefix("Category:")
            }.orEmpty()
            val revId = obj["lastrevid"]?.jsonPrimitive?.longOrNull ?: 0L
            WikiPageSummary(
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
            )
        }
    }

    /**
     * MediaWiki action=parse quirk: passing `section=0` alongside `prop=sections` returns
     * an EMPTY sections list because it only lists subsections inside section 0.
     * Therefore we concurrently fetch:
     *   1) Full page metadata & section tree (`prop=sections|displaytitle|categories`, NO `section`)
     *   2) Section 0 lead HTML (`section=0&prop=text`)
     */
    suspend fun fetchParseBootstrap(title: String): ParseBootstrapResponse = coroutineScope {
        val metaDef = async {
            getJson(
                mapOf(
                    "action" to "parse",
                    "page" to title,
                    "prop" to "sections|displaytitle|categories",
                    "redirects" to "1"
                )
            )
        }
        val leadDef = async {
            runCatching {
                getJson(
                    mapOf(
                        "action" to "parse",
                        "page" to title,
                        "section" to "0",
                        "prop" to "text",
                        "disablelimitreport" to "1",
                        "disableeditsection" to "1",
                        "disabletoc" to "1",
                        "redirects" to "1"
                    )
                )
            }.getOrNull()
        }

        val metaRoot = metaDef.await()
        val error = metaRoot["error"]?.jsonObject
        if (error != null) {
            throw IOException(error["info"]?.jsonPrimitive?.contentOrNull ?: "无法加载该词条")
        }
        val parse = metaRoot["parse"]?.jsonObject ?: throw IOException("解析数据为空")
        val pageId = parse["pageid"]?.jsonPrimitive?.intOrNull ?: 0
        val resolvedTitle = parse["title"]?.jsonPrimitive?.contentOrNull ?: title
        val rawDisplay = parse["displaytitle"]?.jsonPrimitive?.contentOrNull ?: resolvedTitle
        val cleanDisplay = unescapeHtml(rawDisplay.replace(Regex("<[^>]+>"), "")).ifBlank { resolvedTitle }

        val sections = parse["sections"]?.jsonArray?.mapNotNull { secElem ->
            val s = secElem.jsonObject
            val idx = s["index"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val line = s["line"]?.jsonPrimitive?.contentOrNull
                ?.replace(Regex("<[^>]+>"), "")
                ?.let { unescapeHtml(it) }
                ?.trim()
                ?: return@mapNotNull null
            val level = s["toclevel"]?.jsonPrimitive?.intOrNull
                ?: s["level"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: 1
            val number = s["number"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val anchor = s["anchor"]?.jsonPrimitive?.contentOrNull.orEmpty()
            WikiSection(
                index = idx,
                level = level,
                title = line,
                number = number,
                anchor = anchor
            )
        }.orEmpty()

        val categories = parse["categories"]?.jsonArray?.mapNotNull { catElem ->
            val c = catElem.jsonObject
            if (c["hidden"]?.jsonPrimitive?.contentOrNull == "true") return@mapNotNull null
            c["category"]?.jsonPrimitive?.contentOrNull?.replace("_", " ")
        }.orEmpty()

        val redirectFragment = parse["redirects"]?.jsonArray
            ?.lastOrNull()?.jsonObject
            ?.get("tofragment")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }

        val leadHtml = leadDef.await()?.get("parse")?.jsonObject
            ?.get("text")?.jsonPrimitive?.contentOrNull
            .orEmpty()

        ParseBootstrapResponse(
            pageId = pageId,
            title = resolvedTitle,
            displayTitle = cleanDisplay,
            sections = sections,
            leadHtml = leadHtml,
            categories = categories,
            redirectFragment = redirectFragment
        )
    }

    suspend fun fetchSectionHtml(title: String, sectionIndex: String): String {
        val params = mutableMapOf(
            "action" to "parse",
            "page" to title,
            "prop" to "text",
            "disablelimitreport" to "1",
            "disableeditsection" to "1",
            "disabletoc" to "1",
            "redirects" to "1"
        )
        if (sectionIndex.isNotBlank()) {
            params["section"] = sectionIndex
        }
        val root = getJson(params)
        val parse = root["parse"]?.jsonObject ?: return ""
        return parse["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
    }

    suspend fun fetchSectionHeadHtml(title: String, sectionIndex: String): String {
        val params = mutableMapOf(
            "action" to "parse",
            "page" to title,
            "prop" to "headhtml",
            "redirects" to "1"
        )
        if (sectionIndex.isNotBlank()) {
            params["section"] = sectionIndex
        }
        val root = getJson(params)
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

    suspend fun fetchSmwProperties(title: String): List<SmwProperty> {
        return runCatching {
            val root = getJson(
                mapOf(
                    "action" to "browsebysubject",
                    "subject" to title
                )
            )
            val dataArr = root["query"]?.jsonObject?.get("data")?.jsonArray ?: return@runCatching emptyList()
            dataArr.mapNotNull { elem ->
                val obj = elem.jsonObject
                val propName = obj["property"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                if (propName.startsWith("_")) return@mapNotNull null
                val items = obj["dataitem"]?.jsonArray?.mapNotNull { di ->
                    val raw = di.jsonObject["item"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    cleanSmwItem(raw)
                }?.filter { it.isNotBlank() }.orEmpty()
                if (items.isEmpty()) return@mapNotNull null
                SmwProperty(key = propName.replace("_", " "), values = items.distinct().take(6))
            }.take(14)
        }.getOrDefault(emptyList())
    }

    private fun cleanSmwItem(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.contains("#0#")) {
            return trimmed.substringBefore("#0#").replace("_", " ").trim()
        }
        // SMW date: 1/2002/8/11 -> 2002-08-11
        if (trimmed.startsWith("1/") && trimmed.count { it == '/' } >= 2) {
            val parts = trimmed.removePrefix("1/").split("/")
            if (parts.size >= 3) {
                return "${parts[0]}-${parts[1].padStart(2, '0')}-${parts[2].padStart(2, '0')}"
            }
        }
        // SMW currency/quantity padding: "CNY 00000069.00" -> "¥69", "JPY 00001000.00" -> "1000 JPY"
        val currMatch = Regex("""^([A-Z]{3})\s+0*(\d+(?:\.\d+)?)$""").find(trimmed)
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
        // Skip internal SMW sortkeys like "J 0 0000000..."
        if (Regex("""^[A-Z]\s+\d+\s+0{4,}""").containsMatchIn(trimmed)) {
            return ""
        }
        return trimmed.replace("_", " ").trim()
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
        val catTitle = if (category.startsWith("分类:") || category.startsWith("Category:")) {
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
        val root = getJson(
            mapOf(
                "action" to "browsebysubject",
                "subject" to cleanSubject
            )
        )
        val dataArr = root["query"]?.jsonObject?.get("data")?.jsonArray ?: return emptyList()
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
        limit: Int = 30
    ): Pair<List<FlowThreadComment>, List<FlowThreadComment>> {
        if (pageId <= 0) return emptyList<FlowThreadComment>() to emptyList()
        return runCatching {
            val root = getJson(
                mapOf(
                    "action" to "flowthread",
                    "type" to "list",
                    "pageid" to pageId.toString(),
                    "offset" to offset.toString(),
                    "limit" to limit.toString()
                )
            )
            val ft = root["flowthread"]?.jsonObject ?: return@runCatching emptyList<FlowThreadComment>() to emptyList()
            val popular = parseFlowThreadList(ft["popular"], isPopular = true)
            val posts = parseFlowThreadList(ft["posts"], isPopular = false)
            popular to posts
        }.getOrDefault(emptyList<FlowThreadComment>() to emptyList())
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
}
