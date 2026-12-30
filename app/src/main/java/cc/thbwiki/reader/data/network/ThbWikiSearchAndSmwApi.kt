package cc.thbwiki.reader.data.network

import cc.thbwiki.reader.data.model.CategoryMembersPage
import cc.thbwiki.reader.data.model.SearchResultItem
import cc.thbwiki.reader.data.model.SmwProperty
import cc.thbwiki.reader.data.model.SmwQueryResponse
import cc.thbwiki.reader.data.model.SmwResultItem
import cc.thbwiki.reader.data.model.SubjectSemanticProperty
import cc.thbwiki.reader.data.model.WikiPageSummary
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Cohesive MediaWiki category/namespace listings, scoped & full-text search, and Semantic MediaWiki (SMW)
 * query/browse API.
 */
internal class ThbWikiSearchAndSmwApi(
    private val transport: ThbWikiApiTransport,
    private val articleParseApi: ThbWikiArticleParseApi
) {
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
        val root = transport.getJson(params)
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
                articleParseApi.fetchPageSummaries(fileTitles.take(24), thumbSize = 360)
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
            transport.getJson(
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
            transport.getJson(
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
            val root = transport.getJson(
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
        val root = transport.getJson(params)
        val members = root["query"]?.jsonObject?.get("categorymembers")?.jsonArray ?: return emptyList<String>() to null
        val titles = members.mapNotNull { it.jsonObject["title"]?.jsonPrimitive?.contentOrNull }
        val next = root["continue"]?.jsonObject?.get("cmcontinue")?.jsonPrimitive?.contentOrNull
        return titles to next
    }

    /**
     * Single-request Explore category member fetch via `generator=categorymembers`:
     * merges title pagination, `collision-state` description, `collision-rules` tags, `displaytitle`,
     * and 320px thumbnail into one MediaWiki query round-trip with `gcmcontinue` pagination.
     *
     * When [randomizeStart] is true on the initial page ([continueToken] == null), picks a
     * category-calibrated `gcmstartsortkeyprefix` anchor so entries no longer cluster solely at
     * the leading symbols/letters, and shuffles each returned page locally to eliminate raw
     * `pageid` ordering artifacts.
     */
    suspend fun fetchCategoryMembersWithSummaries(
        category: String,
        limit: Int = 24,
        continueToken: String? = null,
        thumbSize: Int = 320,
        randomizeStart: Boolean = false
    ): Pair<List<WikiPageSummary>, String?> {
        val catTitle = if (category.startsWith("分类:") || category.startsWith("Category:", ignoreCase = true)) {
            category
        } else {
            "分类:$category"
        }
        val cleanName = catTitle.removePrefix("分类:").removePrefix("Category:").trim()
        val chosenPrefix = if (randomizeStart && continueToken.isNullOrBlank()) {
            pickRandomCategoryStartPrefix(cleanName)
        } else {
            null
        }

        suspend fun queryOnce(startPrefix: String?): Pair<List<WikiPageSummary>, String?> {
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
            } else if (!startPrefix.isNullOrEmpty()) {
                params["gcmstartsortkeyprefix"] = startPrefix
            }
            val root = transport.getJson(params)
            val parsed = parseGeneratorPageSummaries(root)
            val items = if (randomizeStart) parsed.shuffled() else parsed
            val nextContinue = root["continue"]?.jsonObject
                ?.get("gcmcontinue")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
            return items to nextContinue
        }

        val firstAttempt = queryOnce(chosenPrefix)
        if (!chosenPrefix.isNullOrEmpty() && firstAttempt.first.size < minOf(limit, 8)) {
            val fallback = queryOnce(startPrefix = null)
            if (fallback.first.size > firstAttempt.first.size) {
                return fallback
            }
        }
        return firstAttempt
    }

    /**
     * Single-request true-random namespace page fetch via `generator=random`
     * (used for NS 508 / NS 512 Explore tabs), merging summaries and 320px thumbnails in one RTT.
     */
    suspend fun fetchRandomNamespacePagesWithSummaries(
        namespaceId: Int,
        limit: Int = 24,
        continueToken: String? = null,
        thumbSize: Int = 320
    ): Pair<List<WikiPageSummary>, String?> {
        val params = mutableMapOf(
            "action" to "query",
            "generator" to "random",
            "grnnamespace" to namespaceId.toString(),
            "grnfilterredir" to "nonredirects",
            "grnlimit" to limit.coerceIn(1, 50).toString(),
            "prop" to "pageprops|pageimages",
            "ppprop" to "collision-state|collision-rules|displaytitle",
            "piprop" to "thumbnail",
            "pithumbsize" to thumbSize.toString(),
            "pilimit" to "max"
        )
        if (!continueToken.isNullOrBlank()) {
            params["grncontinue"] = continueToken
        }
        val root = transport.getJson(params)
        val items = parseGeneratorPageSummaries(root).shuffled()
        val nextContinue = root["continue"]?.jsonObject
            ?.get("grncontinue")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
        return items to nextContinue
    }

    private fun pickRandomCategoryStartPrefix(categoryName: String): String? {
        val pool = when (categoryName) {
            "官方游戏" -> listOf("", "^1997年^", "^2002年^", "^2005年^", "^2009年^", "^2013年^", "^2017年^")
            "官方出版物" -> listOf("")
            "官方角色" -> listOf(
                "", "一", "中", "八", "博", "古", "多", "姬", "射", "小",
                "幽", "星", "比", "火", "物", "米", "蓬", "西", "铃", "风"
            )
            "原曲" -> listOf(
                "", "A", "L", "S", "一", "不", "东", "人", "光", "十",
                "妖", "幻", "恋", "星", "月", "梦", "永", "神", "红", "花"
            )
            "同人社团", "同人专辑" -> listOf(
                "", "A", "C", "E", "G", "K", "M", "P", "S", "T", "W",
                "あ", "か", "さ", "た", "は", "ま", "ア", "カ", "サ", "タ",
                "一", "东", "幻", "星", "月", "红", "花", "风"
            )
            else -> listOf("", "A", "M", "一", "东", "幻", "星", "红")
        }
        return pool.random().ifBlank { null }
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
        val root = transport.getJson(params)
        val items = parseGeneratorPageSummaries(root)
        val nextContinue = root["continue"]?.jsonObject
            ?.get("gapcontinue")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
        return items to nextContinue
    }

    fun parseGeneratorPageSummaries(root: JsonObject): List<WikiPageSummary> {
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
                ?.let { transport.unescapeHtml(it) }
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: title

            val rawCollisionState = pageProps?.get("collision-state")?.jsonPrimitive?.contentOrNull.orEmpty()
            val description = transport.cleanPageDescription(
                transport.unescapeHtml(rawCollisionState.replace(Regex("<[^>]+>"), ""))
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
        val cleaned = transport.unescapeHtml(raw.replace(Regex("<[^>]+>"), ""))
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
        val root = transport.getJson(params)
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
        val root = transport.getJson(params)
        val arr = root["query"]?.jsonObject?.get("search")?.jsonArray ?: return emptyList()
        return arr.mapNotNull { it.jsonObject["title"]?.jsonPrimitive?.contentOrNull }
    }

    suspend fun searchPrefix(prefix: String, limit: Int = 10): List<String> {
        if (prefix.isBlank()) return emptyList()
        val root = transport.getJson(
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
        val root = transport.getJson(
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

    suspend fun executeSmwAsk(query: String): SmwQueryResponse {
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            return SmwQueryResponse(
                items = emptyList(),
                nextOffset = null,
                queryTimeSec = null,
                rawAskQuery = ""
            )
        }
        val root = transport.getJson(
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
                val arr = propValElem as? JsonArray ?: return@forEach
                val values = arr.mapNotNull { v -> parseSmwPrintoutValue(v) }.distinct()
                if (values.isNotEmpty()) {
                    parsedPrintouts[propName] = values
                }
            }
            SmwResultItem(
                fullKey = fullKey,
                pageTitle = pageTitle,
                subobjectAnchor = subAnchor,
                displayTitle = displayTitle,
                fullUrl = fullUrl,
                printouts = parsedPrintouts
            )
        }.orEmpty()

        return SmwQueryResponse(
            items = items,
            nextOffset = nextOffset,
            queryTimeSec = queryTime,
            rawAskQuery = trimmed
        )
    }

    private fun parseSmwPrintoutValue(elem: JsonElement): String? {
        if (elem is JsonPrimitive) {
            return elem.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
        }
        val obj = elem as? JsonObject ?: return null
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
        val paramsJson = buildJsonObject {
            put("limit", JsonPrimitive(limit.coerceIn(1, 100)))
            put("search", JsonPrimitive(search.trim()))
        }.toString()
        val root = transport.getJson(
            mapOf(
                "action" to "smwbrowse",
                "browse" to "property",
                "params" to paramsJson
            )
        )
        val queryObj = root["query"] as? JsonObject ?: return emptyList()
        return queryObj.entries.mapNotNull { (k, v) ->
            val label = (v as? JsonObject)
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
        val paramsJson = buildJsonObject {
            put("property", JsonPrimitive(prop))
            put("limit", JsonPrimitive(limit.coerceIn(1, 50)))
            put("search", JsonPrimitive(search.trim()))
        }.toString()
        val root = transport.getJson(
            mapOf(
                "action" to "smwbrowse",
                "browse" to "pvalue",
                "params" to paramsJson
            )
        )
        val arr = root["query"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotBlank() } }
            .distinct()
    }

    suspend fun fetchSubjectSemanticProperties(
        subject: String
    ): List<SubjectSemanticProperty> {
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
            else SubjectSemanticProperty(property = prop, values = values)
        }
    }
}
