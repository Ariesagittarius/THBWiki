package cc.thbwiki.reader.data.special

import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.jsoup.parser.Parser

/**
 * Pure-native MediaWiki API repository for `特殊:页面信息` (`Special:PageInfo` / `action=info`).
 *
 * Concurrently queries:
 * 1. `action=query&prop=info|revisions|pageprops|categories|contributors|redirects|templates|links|linkshere|transcludedin`
 *    with `inprop=protection|talkid|watched|watchers|visitingwatchers|displaytitle|url`
 * 2. `action=query&prop=revisions&rvdir=newer&rvlimit=1` to obtain exact page creator & creation timestamp.
 */
class SpecialPageInfoRepository(
    private val apiClient: ThbWikiApiClient
) {

    suspend fun fetchPageInfo(rawTitle: String): PageInfoData = coroutineScope {
        val cleanTitle = rawTitle.trim().replace('_', ' ')
        require(cleanTitle.isNotEmpty()) { "请输入要查询的词条标题" }

        val primaryDeferred = async {
            val root = apiClient.getJson(
                params = buildPrimaryQueryParams(cleanTitle),
                bypassCache = true
            )
            checkApiError(root)
            root
        }

        val firstRevDeferred = async {
            runCatching {
                val root = apiClient.getJson(
                    params = buildFirstRevisionParams(cleanTitle),
                    bypassCache = false
                )
                checkApiError(root)
                root
            }.getOrNull()
        }

        val primaryRoot = primaryDeferred.await()
        val firstRevRoot = firstRevDeferred.await()
        val parsed = parsePageInfoJson(
            primaryRoot = primaryRoot,
            firstRevRoot = firstRevRoot,
            requestedTitle = cleanTitle
        )

        if (parsed.isRedirect && parsed.redirectTarget.isNullOrBlank()) {
            val resolvedTarget = runCatching {
                val redirRoot = apiClient.getJson(
                    params = mapOf(
                        "action" to "query",
                        "titles" to parsed.title,
                        "redirects" to "1"
                    )
                )
                (redirRoot["query"]?.jsonObject?.get("redirects") as? JsonArray)
                    ?.firstOrNull()?.let { it as? JsonObject }
                    ?.get("to")?.jsonPrimitive?.contentOrNull?.trim()
                    ?.takeIf { it.isNotBlank() }
            }.getOrNull()
            if (!resolvedTarget.isNullOrBlank()) {
                return@coroutineScope parsed.copy(redirectTarget = resolvedTarget)
            }
        }
        parsed
    }

    private fun checkApiError(root: JsonObject) {
        val err = root["error"]?.jsonObject ?: return
        val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
        throw MediaWikiApiException(
            code = code.ifBlank { "api_error" },
            info = info.ifBlank { "MediaWiki API 返回错误" }
        )
    }

    companion object {
        private val HTML_TAG_REGEX = Regex("<[^>]+>")

        fun buildPrimaryQueryParams(title: String): Map<String, String> = linkedMapOf(
            "action" to "query",
            "titles" to title.trim(),
            "prop" to "info|revisions|pageprops|categories|contributors|redirects|templates|links|linkshere|transcludedin",
            "inprop" to "protection|talkid|watched|watchers|visitingwatchers|displaytitle|url",
            "rvprop" to "ids|timestamp|user|userid|size|comment",
            "rvlimit" to "1",
            "clprop" to "hidden",
            "cllimit" to "50",
            "pclimit" to "10",
            "rdlimit" to "50",
            "tllimit" to "50",
            "pllimit" to "50",
            "lhlimit" to "50",
            "tilimit" to "50"
        )

        fun buildFirstRevisionParams(title: String): Map<String, String> = linkedMapOf(
            "action" to "query",
            "titles" to title.trim(),
            "prop" to "revisions",
            "rvprop" to "ids|timestamp|user|userid|size",
            "rvdir" to "newer",
            "rvlimit" to "1"
        )

        fun parsePageInfoJson(
            primaryRoot: JsonObject,
            firstRevRoot: JsonObject?,
            requestedTitle: String
        ): PageInfoData {
            val pagesArr = primaryRoot["query"]?.jsonObject?.get("pages") as? JsonArray
            val pageObj = pagesArr?.firstOrNull() as? JsonObject
                ?: throw MediaWikiApiException("missingtitle", "未找到词条「$requestedTitle」")

            val isMissing = pageObj.boolFlag("missing")
            val isInvalid = pageObj.boolFlag("invalid")
            if (isMissing || isInvalid) {
                val invalidReason = pageObj["invalidreason"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                throw MediaWikiApiException(
                    code = if (isInvalid) "invalidtitle" else "missingtitle",
                    info = invalidReason.ifBlank { "页面「$requestedTitle」不存在" }
                )
            }

            val canonicalTitle = pageObj["title"]?.jsonPrimitive?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() } ?: requestedTitle
            val rawDisplay = pageObj["displaytitle"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val displayTitle = stripHtml(rawDisplay).ifBlank { canonicalTitle }
            val pageId = pageObj["pageid"]?.jsonPrimitive?.intOrNull ?: 0
            val ns = pageObj["ns"]?.jsonPrimitive?.intOrNull ?: 0
            val contentModel = pageObj["contentmodel"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                .ifBlank { "wikitext" }
            val pageLang = pageObj["pagelanguage"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                .ifBlank { "zh" }
            val pageDir = pageObj["pagelanguagedir"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                .ifBlank { "ltr" }
            val lengthBytes = pageObj["length"]?.jsonPrimitive?.intOrNull ?: 0
            val canonicalUrl = pageObj["canonicalurl"]?.jsonPrimitive?.contentOrNull?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: pageObj["fullurl"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?.takeIf { it.isNotBlank() }
                ?: ThbWikiSiteConfig.articleUrl(canonicalTitle)
            val talkId = pageObj["talkid"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
            val isRedirect = pageObj.boolFlag("redirect")
            val touched = pageObj["touched"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val lastRevIdFromInfo = pageObj["lastrevid"]?.jsonPrimitive?.longOrNull ?: 0L
            val isWatched = pageObj.boolFlag("watched")
            val watchers = pageObj["watchers"]?.jsonPrimitive?.intOrNull
            val visitingWatchers = pageObj["visitingwatchers"]?.jsonPrimitive?.intOrNull

            val protections = (pageObj["protection"] as? JsonArray)?.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val type = obj["type"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val level = obj["level"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (type.isBlank() || level.isBlank()) return@mapNotNull null
                PageProtectionEntry(
                    type = type,
                    level = level,
                    expiry = obj["expiry"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    isCascading = obj.boolFlag("cascade")
                )
            }.orEmpty()

            val restrictionTypes = (pageObj["restrictiontypes"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
                .orEmpty()

            // Latest revision
            val latestRev = (pageObj["revisions"] as? JsonArray)?.firstOrNull() as? JsonObject
            val lastRevId = latestRev?.get("revid")?.jsonPrimitive?.longOrNull ?: lastRevIdFromInfo
            val lastEditorName = latestRev?.get("user")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val lastEditorUserId = latestRev?.get("userid")?.jsonPrimitive?.intOrNull ?: 0
            val lastEditedIso = latestRev?.get("timestamp")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val lastComment = latestRev?.get("comment")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()

            // First revision (creator & creation timestamp)
            val firstPageObj = (firstRevRoot?.get("query")?.jsonObject?.get("pages") as? JsonArray)
                ?.firstOrNull() as? JsonObject
            val firstRev = (firstPageObj?.get("revisions") as? JsonArray)?.firstOrNull() as? JsonObject
            val firstRevId = firstRev?.get("revid")?.jsonPrimitive?.longOrNull ?: 0L
            val creatorName = firstRev?.get("user")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val creatorUserId = firstRev?.get("userid")?.jsonPrimitive?.intOrNull ?: 0
            val createdAtIso = firstRev?.get("timestamp")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()

            // Categories
            val visibleCategories = mutableListOf<String>()
            val hiddenCategories = mutableListOf<String>()
            (pageObj["categories"] as? JsonArray)?.forEach { elem ->
                val c = elem as? JsonObject ?: return@forEach
                val catTitle = c["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (catTitle.isBlank()) return@forEach
                if (c.boolFlag("hidden")) {
                    hiddenCategories.add(catTitle)
                } else {
                    visibleCategories.add(catTitle)
                }
            }

            // Contributors sample
            val contributors = (pageObj["contributors"] as? JsonArray)?.mapNotNull { elem ->
                (elem as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.trim()
                    ?.takeIf(String::isNotEmpty)
            }.orEmpty()

            val continueObj = primaryRoot["continue"]?.jsonObject
            val redirectsArr = pageObj["redirects"] as? JsonArray
            val linksHereArr = pageObj["linkshere"] as? JsonArray
            val templatesArr = pageObj["templates"] as? JsonArray
            val linksArr = pageObj["links"] as? JsonArray
            val transcludedArr = pageObj["transcludedin"] as? JsonArray

            // PageProps (indexing, disambiguation, THBWiki collision/SMW/tablemapping metadata)
            val propsObj = pageObj["pageprops"]?.jsonObject
            val isDisambig = propsObj?.containsKey("disambiguation") == true
            val isNoIndex = propsObj?.containsKey("noindex") == true
            val isNoToc = propsObj?.containsKey("notoc") == true
            val defaultSort = propsObj?.get("defaultsort")?.jsonPrimitive?.contentOrNull?.trim()
                ?.takeIf { it.isNotBlank() }
            val description = propsObj?.get("collision-state")?.jsonPrimitive?.contentOrNull?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: propsObj?.get("description")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val pageImageName = propsObj?.get("page_image_free")?.jsonPrimitive?.contentOrNull?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: propsObj?.get("page_image")?.jsonPrimitive?.contentOrNull?.trim()
                    ?.takeIf { it.isNotBlank() }
            val smwActive = propsObj?.get("smw-semanticdata-status")?.jsonPrimitive?.contentOrNull == "1"
            val tableSchemes = propsObj?.get("tablemapping-usedscheme")?.jsonPrimitive?.contentOrNull
                ?.lineSequence()
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.distinct()
                ?.toList()
                .orEmpty()

            val reservedPropKeys = setOf(
                "disambiguation", "noindex", "notoc", "defaultsort",
                "collision-state", "collision-title", "collision-rules", "collision-relate",
                "page_image_free", "page_image", "smw-semanticdata-status",
                "tablemapping-usedscheme", "description", "displaytitle"
            )
            val extraProps = propsObj?.entries
                ?.filter { (k, _) -> k !in reservedPropKeys }
                ?.mapNotNull { (k, v) ->
                    val text = v.jsonPrimitive.contentOrNull?.trim().orEmpty()
                    if (text.length > 160) k to "${text.take(157)}…" else k to text
                }
                .orEmpty()

            return PageInfoData(
                title = canonicalTitle,
                displayTitle = displayTitle,
                pageId = pageId,
                namespace = ns,
                contentModel = contentModel,
                pageLanguage = pageLang,
                pageLanguageDir = pageDir,
                lengthBytes = lengthBytes,
                canonicalUrl = canonicalUrl,
                talkPageId = talkId,
                isRedirect = isRedirect,
                redirectTarget = null,
                isDisambiguation = isDisambig,
                description = description,
                pageImageName = pageImageName,
                creatorName = creatorName,
                creatorUserId = creatorUserId,
                createdAtIso = createdAtIso,
                firstRevId = firstRevId,
                lastEditorName = lastEditorName,
                lastEditorUserId = lastEditorUserId,
                lastEditedAtIso = lastEditedIso,
                lastRevId = lastRevId,
                lastEditComment = lastComment,
                touchedAtIso = touched,
                contributorSample = contributors,
                hasMoreContributors = continueObj?.containsKey("pccontinue") == true,
                protections = protections,
                restrictionTypes = restrictionTypes,
                isWatched = isWatched,
                watchersCount = watchers,
                visitingWatchersCount = visitingWatchers,
                categories = visibleCategories,
                hiddenCategories = hiddenCategories,
                redirectCount = redirectsArr?.size ?: 0,
                hasMoreRedirects = continueObj?.containsKey("rdcontinue") == true,
                linksHereCount = linksHereArr?.size ?: 0,
                hasMoreLinksHere = continueObj?.containsKey("lhcontinue") == true,
                templatesCount = templatesArr?.size ?: 0,
                hasMoreTemplates = continueObj?.containsKey("tlcontinue") == true,
                outgoingLinksCount = linksArr?.size ?: 0,
                hasMoreOutgoingLinks = continueObj?.containsKey("plcontinue") == true,
                transcludedInCount = transcludedArr?.size ?: 0,
                hasMoreTranscludedIn = continueObj?.containsKey("ticontinue") == true,
                isNoIndex = isNoIndex,
                isNoToc = isNoToc,
                defaultSort = defaultSort,
                smwSemanticActive = smwActive,
                tableMappingSchemes = tableSchemes,
                extraPageProps = extraProps
            )
        }

        private fun JsonObject.boolFlag(key: String): Boolean {
            val prim = this[key]?.jsonPrimitive ?: return false
            return prim.booleanOrNull == true || prim.contentOrNull.equals("true", ignoreCase = true)
        }

        private fun stripHtml(raw: String): String {
            if (raw.isBlank()) return ""
            val noTags = HTML_TAG_REGEX.replace(raw, "")
            return if (noTags.contains('&')) Parser.unescapeEntities(noTags, false).trim() else noTags.trim()
        }
    }
}
