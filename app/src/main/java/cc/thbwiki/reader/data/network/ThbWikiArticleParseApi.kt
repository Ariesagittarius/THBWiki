package cc.thbwiki.reader.data.network

import cc.thbwiki.reader.data.model.ChartDataPoint
import cc.thbwiki.reader.data.model.RemoteRevisionHead
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.model.WikiQueryParams
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.settings.ContentRatingLevel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.IOException

/**
 * Cohesive MediaWiki article fetching, full-page `action=parse`, section-level degradation fallback,
 * page summaries, server-side file content-rating lookup, jqPlot chart parsing, and raw wikitext API.
 */
internal class ThbWikiArticleParseApi(
    private val transport: ThbWikiApiTransport
) {
    suspend fun fetchPageSummaries(
        titles: List<String>,
        thumbSize: Int = 420
    ): List<WikiPageSummary> {
        if (titles.isEmpty()) return emptyList()
        val root = transport.getJson(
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
            val desc = transport.cleanPageDescription(transport.unescapeHtml(rawDesc))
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
            val root = transport.getJson(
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
    ): ThbWikiApiClient.FullPageParseResponse {
        val sanitizedExtra = WikiQueryParams.sanitizeApiParseExtraParams(extraQueryParams)
        val root = transport.getJson(
            params = ThbWikiApiTransport.buildFullPageParseParams(title = title, extraQueryParams = sanitizedExtra),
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
    ): ThbWikiApiClient.FullPageParseResponse {
        require(oldId > 0L) { "无效的修订版本号" }
        val root = transport.getJson(
            mapOf(
                "action" to "parse",
                "oldid" to oldId.toString(),
                "uselang" to ThbWikiApiTransport.DEFAULT_API_USELANG,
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
    ): ThbWikiApiClient.FullPageParseResponse {
        val pageId = parse["pageid"]?.jsonPrimitive?.intOrNull ?: 0
        val revId = parse["revid"]?.jsonPrimitive?.longOrNull ?: 0L
        val resolvedTitle = parse["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: fallbackTitle
        val rawDisplay = parse["displaytitle"]?.jsonPrimitive?.contentOrNull ?: resolvedTitle
        val cleanDisplay = transport.unescapeHtml(rawDisplay.replace(Regex("<[^>]+>"), "")).ifBlank { resolvedTitle }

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
                ?.let { transport.unescapeHtml(it) }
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

        return ThbWikiApiClient.FullPageParseResponse(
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
    ): ThbWikiApiClient.FullPageParseResponse? = coroutineScope {
        val metaRoot = transport.getJson(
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
                val secRoot = transport.getJson(
                    params = ThbWikiApiTransport.buildFullPageParseParams(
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

        ThbWikiApiClient.FullPageParseResponse(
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
        val root = transport.getJson(
            mapOf(
                "action" to "parse",
                "page" to title,
                "uselang" to ThbWikiApiTransport.DEFAULT_API_USELANG,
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
        val root = transport.getJson(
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
                val innerJsonStr = transport.json.parseToJsonElement(rawQuoted).jsonPrimitive.content
                val obj = transport.json.parseToJsonElement(innerJsonStr).jsonObject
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

    suspend fun fetchRawWikitext(title: String): Pair<String, String> {
        val root = transport.getJson(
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

    suspend fun fetchRandomTitles(limit: Int = 5): List<String> {
        val root = transport.getJson(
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

    /**
     * Batch-checks latest revision IDs (`action=query&prop=revisions&rvprop=ids`) in chunks of at
     * most 50 titles per MediaWiki query limit, mapping both canonical and requested normalized keys.
     */
    suspend fun fetchLatestRevisionIds(titles: List<String>): Map<String, RemoteRevisionHead> {
        val cleaned = titles.map { WikiTargetRef.normalizePageTitle(it) }
            .filter { it.isNotBlank() }
            .distinct()
        if (cleaned.isEmpty()) return emptyMap()

        val result = LinkedHashMap<String, RemoteRevisionHead>()
        for (chunk in cleaned.chunked(50)) {
            val root = transport.getJson(
                params = mapOf(
                    "action" to "query",
                    "titles" to chunk.joinToString("|"),
                    "prop" to "revisions",
                    "rvprop" to "ids",
                    "redirects" to "1",
                    "converttitles" to "1"
                ),
                bypassCache = true
            )
            val queryObj = root["query"]?.jsonObject ?: continue
            val normalizedAlias = HashMap<String, String>()
            queryObj["normalized"]?.jsonArray?.forEach { elem ->
                val obj = elem.jsonObject
                val from = obj["from"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val to = obj["to"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                normalizedAlias[WikiTargetRef.normalizePageTitle(to)] = WikiTargetRef.normalizePageTitle(from)
            }
            val redirectAlias = HashMap<String, MutableList<String>>()
            queryObj["redirects"]?.jsonArray?.forEach { elem ->
                val obj = elem.jsonObject
                val from = obj["from"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val to = obj["to"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val normTo = WikiTargetRef.normalizePageTitle(to)
                val normFrom = WikiTargetRef.normalizePageTitle(from)
                redirectAlias.getOrPut(normTo) { mutableListOf() }.add(normFrom)
                normalizedAlias[normFrom]?.let { orig ->
                    redirectAlias.getOrPut(normTo) { mutableListOf() }.add(orig)
                }
            }
            val pages = queryObj["pages"]?.jsonArray ?: continue
            for (elem in pages) {
                val pageObj = elem.jsonObject
                val rawTitle = pageObj["title"]?.jsonPrimitive?.contentOrNull ?: continue
                val canonical = WikiTargetRef.normalizePageTitle(rawTitle)
                val missing = pageObj["missing"]?.jsonPrimitive?.contentOrNull == "true" ||
                    pageObj["missing"] != null
                val pageId = pageObj["pageid"]?.jsonPrimitive?.intOrNull ?: 0
                val revId = pageObj["revisions"]?.jsonArray
                    ?.firstOrNull()?.jsonObject
                    ?.get("revid")?.jsonPrimitive?.longOrNull ?: 0L
                val head = RemoteRevisionHead(
                    pageId = pageId,
                    canonicalTitle = canonical,
                    revId = revId,
                    missing = missing
                )
                result[canonical] = head
                normalizedAlias[canonical]?.let { result[it] = head }
                redirectAlias[canonical]?.forEach { alias -> result[alias] = head }
            }
        }
        return result
    }
}
