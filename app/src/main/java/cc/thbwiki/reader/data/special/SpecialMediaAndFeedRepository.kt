package cc.thbwiki.reader.data.special

import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.settings.ContentRatingLevel
import cc.thbwiki.reader.data.settings.ThbContentRatingHtmlPreprocessor
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Domain repository covering:
 * - `特殊:文件列表` / `特殊:新建文件` (`generator=allimages` + `prop=imageinfo|pageprops&ppprop=content-rating`)
 * - `特殊:最新页面` (`list=recentchanges&rctype=new`)
 * - `特殊:分类树` (`generator=categorymembers` + `prop=categoryinfo`)
 *
 * All parameter builders and JSON parsers live in [Companion] as pure JVM-testable functions.
 */
class SpecialMediaAndFeedRepository(
    private val apiClient: ThbWikiApiClient
) {

    suspend fun fetchFileList(
        filter: SpecialFileListFilter = SpecialFileListFilter(),
        continueToken: String? = null,
        limit: Int = 24,
        thumbWidthPx: Int = 480
    ): SpecialFileListPage {
        val params = buildFileListParams(
            filter = filter,
            continueToken = continueToken,
            limit = limit,
            thumbWidthPx = thumbWidthPx
        )
        val root = apiClient.getJson(params = params, bypassCache = continueToken == null)
        checkApiError(root)
        return parseFileListJson(root, sortMode = effectiveSortMode(filter), descending = filter.descending)
    }

    suspend fun fetchNewPages(
        filter: SpecialNewPagesFilter = SpecialNewPagesFilter(),
        continueToken: String? = null,
        limit: Int = 35
    ): SpecialNewPagesPage {
        val params = buildNewPagesParams(
            filter = filter,
            continueToken = continueToken,
            limit = limit
        )
        val root = apiClient.getJson(params = params, bypassCache = true)
        checkApiError(root)
        return parseNewPagesJson(root)
    }

    suspend fun fetchCategoryRootInfo(rawCategoryName: String): CategoryTreeMemberInfo? {
        val cleanName = normalizeCategoryName(rawCategoryName)
        if (cleanName.isBlank()) return null
        val root = apiClient.getJson(buildCategoryInfoParams(cleanName))
        checkApiError(root)
        return parseCategoryRootInfoJson(root, requestedName = cleanName)
    }

    suspend fun fetchCategoryTreeChildren(
        categoryName: String,
        includePages: Boolean = false,
        continueToken: String? = null,
        limit: Int = 45
    ): CategoryTreeChildrenPage {
        val cleanName = normalizeCategoryName(categoryName)
        if (cleanName.isBlank()) {
            return CategoryTreeChildrenPage(parentCategoryName = "")
        }
        val params = buildCategoryTreeChildrenParams(
            categoryName = cleanName,
            includePages = includePages,
            continueToken = continueToken,
            limit = limit
        )
        val root = apiClient.getJson(params = params)
        checkApiError(root)
        return parseCategoryTreeChildrenJson(root, parentCategoryName = cleanName)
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

        /**
         * MediaWiki `ApiQueryAllImages` strictly forbids combining `aiuser` with `aisort=name`
         * (`invalidparammix: The "aiuser" parameter may only be used with "aisort=timestamp"`).
         * Whenever an uploader filter is active, enforce `TIMESTAMP` sorting automatically.
         */
        fun effectiveSortMode(filter: SpecialFileListFilter): SpecialFileSortMode =
            if (filter.uploader.isNotBlank()) SpecialFileSortMode.TIMESTAMP else filter.sortMode

        fun buildFileListParams(
            filter: SpecialFileListFilter = SpecialFileListFilter(),
            continueToken: String? = null,
            limit: Int = 24,
            thumbWidthPx: Int = 480
        ): Map<String, String> = buildMap {
            val mode = effectiveSortMode(filter)
            put("action", "query")
            put("generator", "allimages")
            put("gaisort", mode.apiSort)
            put("gaidir", if (filter.descending) "descending" else "ascending")
            put("gailimit", limit.coerceIn(1, 50).toString())
            put("prop", "imageinfo|pageprops")
            put("ppprop", "content-rating")
            put("iiprop", "timestamp|user|url|size|mime|mediatype|comment")
            put("iiurlwidth", thumbWidthPx.coerceIn(160, 1280).toString())

            val cleanUser = filter.uploader.trim()
            val cleanPrefix = filter.prefix.trim()
            if (mode == SpecialFileSortMode.TIMESTAMP && cleanUser.isNotEmpty()) {
                put("gaiuser", WikiUserIdentity.normalizeUsername(cleanUser))
            }
            if (mode == SpecialFileSortMode.NAME && cleanPrefix.isNotEmpty()) {
                put("gaiprefix", cleanPrefix)
            }
            filter.mimeFilter.apiMimeParam?.takeIf { it.isNotBlank() }?.let { mime ->
                put("gaimime", mime)
            }
            if (!continueToken.isNullOrBlank()) {
                put("gaicontinue", continueToken)
            }
        }

        /**
         * Pure JVM-testable parser for `generator=allimages&prop=imageinfo|pageprops`.
         *
         * Because MediaWiki `action=query&generator=...` orders `query.pages` by `pageid`,
         * each batch is explicitly re-sorted according to [sortMode] and [descending].
         */
        fun parseFileListJson(
            root: JsonObject,
            sortMode: SpecialFileSortMode = SpecialFileSortMode.TIMESTAMP,
            descending: Boolean = true
        ): SpecialFileListPage {
            val pages = root["query"]?.jsonObject?.get("pages") as? JsonArray
            val rawItems = pages?.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isBlank()) return@mapNotNull null
                val info = (obj["imageinfo"] as? JsonArray)?.firstOrNull() as? JsonObject
                    ?: return@mapNotNull null
                val fileName = SpecialRedirectResolver.normalizeFileName(title)
                val comment = info["comment"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val ratingFromProp = obj["pageprops"]?.jsonObject
                    ?.get("content-rating")?.jsonPrimitive?.contentOrNull
                val rating = ContentRatingLevel.fromToken(ratingFromProp).takeIf { it.isRestricted }
                    ?: ThbContentRatingHtmlPreprocessor.extractRatingFromText(comment)

                SpecialMediaFileItem(
                    pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0,
                    canonicalTitle = title,
                    fileName = fileName,
                    url = info["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    thumbUrl = info["thumburl"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() },
                    mime = info["mime"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    mediaType = info["mediatype"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    width = info["width"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 },
                    height = info["height"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 },
                    sizeBytes = info["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
                    user = info["user"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    timestampIso = info["timestamp"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    comment = comment,
                    contentRating = rating
                )
            }.orEmpty()

            val sortedItems = when (sortMode) {
                SpecialFileSortMode.TIMESTAMP -> if (descending) {
                    rawItems.sortedWith(
                        compareByDescending<SpecialMediaFileItem> { it.timestampIso }
                            .thenByDescending { it.pageId }
                    )
                } else {
                    rawItems.sortedWith(
                        compareBy<SpecialMediaFileItem> { it.timestampIso }
                            .thenBy { it.pageId }
                    )
                }

                SpecialFileSortMode.NAME -> if (descending) {
                    rawItems.sortedByDescending { it.fileName.replace(' ', '_') }
                } else {
                    rawItems.sortedBy { it.fileName.replace(' ', '_') }
                }
            }

            val next = root["continue"]?.jsonObject
                ?.get("gaicontinue")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }

            return SpecialFileListPage(
                items = sortedItems,
                nextContinue = next
            )
        }

        fun buildNewPagesParams(
            filter: SpecialNewPagesFilter = SpecialNewPagesFilter(),
            continueToken: String? = null,
            limit: Int = 35
        ): Map<String, String> = buildMap {
            put("action", "query")
            put("list", "recentchanges")
            put("rctype", "new")
            put("rcprop", "title|ids|sizes|flags|user|userid|timestamp|comment|parsedcomment|tags")
            put("rclimit", limit.coerceIn(1, 100).toString())
            if (filter.namespaceId != null && filter.namespaceId >= 0) {
                put("rcnamespace", filter.namespaceId.toString())
            }
            if (filter.excludeRedirects) {
                put("rcshow", "!redirect")
            }
            val cleanCreator = filter.creator.trim()
            if (cleanCreator.isNotEmpty()) {
                put("rcuser", WikiUserIdentity.normalizeUsername(cleanCreator))
            }
            if (!continueToken.isNullOrBlank()) {
                put("rccontinue", continueToken)
            }
        }

        fun parseNewPagesJson(root: JsonObject): SpecialNewPagesPage {
            val arr = root["query"]?.jsonObject?.get("recentchanges") as? JsonArray
                ?: return SpecialNewPagesPage()
            val items = arr.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isBlank()) return@mapNotNull null
                val user = obj["user"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val userId = obj["userid"]?.jsonPrimitive?.intOrNull ?: 0
                val isRedirect = obj["redirect"]?.jsonPrimitive?.booleanOrNull == true ||
                    obj["redirect"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
                val isBot = obj["bot"]?.jsonPrimitive?.booleanOrNull == true ||
                    obj["bot"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
                val isAnon = obj["anon"]?.jsonPrimitive?.booleanOrNull == true ||
                    obj["anon"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true) ||
                    (userId <= 0 && WikiUserIdentity.isIpAddress(user))
                val tags = (obj["tags"] as? JsonArray)
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
                    .orEmpty()

                SpecialNewPageItem(
                    rcId = obj["rcid"]?.jsonPrimitive?.longOrNull ?: 0L,
                    pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0,
                    revId = obj["revid"]?.jsonPrimitive?.longOrNull ?: 0L,
                    namespace = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0,
                    title = title,
                    user = user,
                    userId = userId,
                    timestampIso = obj["timestamp"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    sizeBytes = obj["newlen"]?.jsonPrimitive?.intOrNull ?: 0,
                    comment = obj["comment"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    parsedCommentHtml = obj["parsedcomment"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    isRedirect = isRedirect,
                    isBot = isBot,
                    isAnon = isAnon,
                    tags = tags
                )
            }
            val next = root["continue"]?.jsonObject
                ?.get("rccontinue")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
            return SpecialNewPagesPage(
                items = items,
                nextContinue = next
            )
        }

        fun buildCategoryInfoParams(categoryName: String): Map<String, String> = linkedMapOf(
            "action" to "query",
            "titles" to "分类:${normalizeCategoryName(categoryName)}",
            "prop" to "categoryinfo"
        )

        fun parseCategoryRootInfoJson(
            root: JsonObject,
            requestedName: String
        ): CategoryTreeMemberInfo? {
            val pages = root["query"]?.jsonObject?.get("pages") as? JsonArray ?: return null
            val obj = pages.firstOrNull() as? JsonObject ?: return null
            val isMissing = obj["missing"]?.jsonPrimitive?.booleanOrNull == true ||
                obj["missing"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            val catInfo = obj["categoryinfo"]?.jsonObject
            // A category page may not have wikitext yet (`missing: true`) while still having members (`categoryinfo.size > 0`)
            val size = catInfo?.get("size")?.jsonPrimitive?.intOrNull ?: 0
            if (isMissing && size <= 0) return null

            val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                .ifBlank { "分类:${normalizeCategoryName(requestedName)}" }
            val subcats = catInfo?.get("subcats")?.jsonPrimitive?.intOrNull ?: 0
            val pagesCount = catInfo?.get("pages")?.jsonPrimitive?.intOrNull ?: 0
            val files = catInfo?.get("files")?.jsonPrimitive?.intOrNull ?: 0
            val hidden = catInfo?.get("hidden")?.jsonPrimitive?.booleanOrNull == true ||
                catInfo?.get("hidden")?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)

            return CategoryTreeMemberInfo(
                pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0,
                namespace = obj["ns"]?.jsonPrimitive?.intOrNull ?: 14,
                title = title,
                displayName = normalizeCategoryName(title),
                isSubcategory = true,
                subcatCount = subcats.coerceAtLeast(0),
                pageCount = pagesCount.coerceAtLeast(0),
                fileCount = files.coerceAtLeast(0),
                totalSize = size.coerceAtLeast(0),
                isHidden = hidden
            )
        }

        fun buildCategoryTreeChildrenParams(
            categoryName: String,
            includePages: Boolean = false,
            continueToken: String? = null,
            limit: Int = 45
        ): Map<String, String> = buildMap {
            put("action", "query")
            put("generator", "categorymembers")
            put("gcmtitle", "分类:${normalizeCategoryName(categoryName)}")
            put("gcmtype", if (includePages) "subcat|page" else "subcat")
            put("gcmlimit", limit.coerceIn(1, 100).toString())
            put("prop", "categoryinfo")
            if (!continueToken.isNullOrBlank()) {
                put("gcmcontinue", continueToken)
            }
        }

        /**
         * Pure JVM-testable parser for `generator=categorymembers&prop=categoryinfo`.
         * Sorts subcategories ahead of regular pages and alphabetically within each group.
         */
        fun parseCategoryTreeChildrenJson(
            root: JsonObject,
            parentCategoryName: String
        ): CategoryTreeChildrenPage {
            val pages = root["query"]?.jsonObject?.get("pages") as? JsonArray
            val items = pages?.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isBlank()) return@mapNotNull null
                val ns = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0
                val isSubcat = ns == 14
                val catInfo = obj["categoryinfo"]?.jsonObject
                val subcats = catInfo?.get("subcats")?.jsonPrimitive?.intOrNull ?: 0
                val pageCount = catInfo?.get("pages")?.jsonPrimitive?.intOrNull ?: 0
                val files = catInfo?.get("files")?.jsonPrimitive?.intOrNull ?: 0
                val totalSize = catInfo?.get("size")?.jsonPrimitive?.intOrNull ?: (subcats + pageCount + files)
                val isHidden = catInfo?.get("hidden")?.jsonPrimitive?.booleanOrNull == true ||
                    catInfo?.get("hidden")?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)

                CategoryTreeMemberInfo(
                    pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0,
                    namespace = ns,
                    title = title,
                    displayName = if (isSubcat) normalizeCategoryName(title) else title,
                    isSubcategory = isSubcat,
                    subcatCount = subcats.coerceAtLeast(0),
                    pageCount = pageCount.coerceAtLeast(0),
                    fileCount = files.coerceAtLeast(0),
                    totalSize = totalSize.coerceAtLeast(0),
                    isHidden = isHidden
                )
            }.orEmpty().sortedWith(
                compareByDescending<CategoryTreeMemberInfo> { it.isSubcategory }
                    .thenBy { it.displayName.lowercase() }
            )

            val next = root["continue"]?.jsonObject
                ?.get("gcmcontinue")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }

            return CategoryTreeChildrenPage(
                parentCategoryName = normalizeCategoryName(parentCategoryName),
                items = items,
                nextContinue = next
            )
        }
    }
}
