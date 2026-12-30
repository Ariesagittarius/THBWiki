package cc.thbwiki.reader.data.special

import cc.thbwiki.reader.data.model.WikiNamespaceMapper
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Domain repository covering THBWiki directory & index Special pages:
 * - `特殊:链入页面` (`list=backlinks` + `list=embeddedin` + `list=imageusage`)
 * - `特殊:前缀索引` (`generator=allpages&gapprefix=...&prop=info`)
 * - `特殊:所有页面` (`generator=allpages&gapfrom=...&prop=info`)
 * - `特殊:分类` (`list=allcategories&acprop=size|hidden`)
 *
 * All JSON parsers live in [Companion] as pure JVM-testable functions.
 */
class SpecialDirectoryRepository(
    private val apiClient: ThbWikiApiClient
) {

    /**
     * Fetches a page of incoming references for [filter.targetTitle].
     * On initial load (`cursor == null`), concurrently queries all enabled lists (`backlinks`,
     * `embeddedin`, and `imageusage` when targeting a `文件:` page). On subsequent loads, only
     * lists with a non-null continuation cursor advance, guaranteeing idempotent pagination.
     */
    suspend fun fetchWhatLinksHere(
        filter: WhatLinksHereFilter,
        cursor: WhatLinksHereCursor? = null,
        limit: Int = 35
    ): WhatLinksHerePage = coroutineScope {
        val cleanTarget = filter.targetTitle.trim().replace('_', ' ')
        val isFileTarget = WikiNamespaceMapper.resolveNamespaceId(cleanTarget) == 6
        if (cleanTarget.isBlank()) {
            return@coroutineScope WhatLinksHerePage(
                targetTitle = "",
                items = emptyList(),
                nextCursor = null,
                isTargetFileNamespace = false
            )
        }

        val cappedLimit = limit.coerceIn(10, 100)
        val isInitial = cursor == null
        val shouldQueryBacklinks = filter.includeLinks && (isInitial || !cursor?.blContinue.isNullOrBlank())
        val shouldQueryEmbeddedIn = filter.includeTransclusions && (isInitial || !cursor?.eiContinue.isNullOrBlank())
        val shouldQueryImageUsage = isFileTarget &&
            filter.includeImageUsage &&
            (isInitial || !cursor?.iuContinue.isNullOrBlank())

        if (!shouldQueryBacklinks && !shouldQueryEmbeddedIn && !shouldQueryImageUsage) {
            return@coroutineScope WhatLinksHerePage(
                targetTitle = cleanTarget,
                items = emptyList(),
                nextCursor = null,
                isTargetFileNamespace = isFileTarget
            )
        }

        val blDeferred = if (shouldQueryBacklinks) {
            async {
                val params = buildBacklinksParams(
                    targetTitle = cleanTarget,
                    namespaceId = filter.namespaceId,
                    includeRedirects = filter.includeRedirects,
                    continueToken = cursor?.blContinue,
                    limit = cappedLimit
                )
                val root = apiClient.getJson(params)
                checkApiError(root)
                parseBacklinksJson(root)
            }
        } else null

        val eiDeferred = if (shouldQueryEmbeddedIn) {
            async {
                val params = buildEmbeddedInParams(
                    targetTitle = cleanTarget,
                    namespaceId = filter.namespaceId,
                    includeRedirects = filter.includeRedirects,
                    continueToken = cursor?.eiContinue,
                    limit = cappedLimit
                )
                val root = apiClient.getJson(params)
                checkApiError(root)
                parseEmbeddedInJson(root)
            }
        } else null

        val iuDeferred = if (shouldQueryImageUsage) {
            async {
                val params = buildImageUsageParams(
                    targetTitle = cleanTarget,
                    namespaceId = filter.namespaceId,
                    includeRedirects = filter.includeRedirects,
                    continueToken = cursor?.iuContinue,
                    limit = cappedLimit
                )
                val root = apiClient.getJson(params)
                checkApiError(root)
                parseImageUsageJson(root)
            }
        } else null

        val blRes = blDeferred?.await()
        val eiRes = eiDeferred?.await()
        val iuRes = iuDeferred?.await()

        val merged = mergeWhatLinksHereItems(
            backlinks = blRes?.first.orEmpty(),
            embeddedIn = eiRes?.first.orEmpty(),
            imageUsage = iuRes?.first.orEmpty()
        )

        val nextBl = blRes?.second?.takeIf { it != cursor?.blContinue }
        val nextEi = eiRes?.second?.takeIf { it != cursor?.eiContinue }
        val nextIu = iuRes?.second?.takeIf { it != cursor?.iuContinue }
        val nextCursor = WhatLinksHereCursor(
            blContinue = nextBl,
            eiContinue = nextEi,
            iuContinue = nextIu
        ).takeIf { it.hasMore }

        WhatLinksHerePage(
            targetTitle = cleanTarget,
            items = merged,
            nextCursor = nextCursor,
            isTargetFileNamespace = isFileTarget
        )
    }

    /**
     * Fetches a page of titles matching [prefix] (`特殊:前缀索引`).
     */
    suspend fun fetchPrefixIndex(
        prefix: String,
        namespaceId: Int = 0,
        redirectFilter: AllPagesRedirectFilter = AllPagesRedirectFilter.ALL,
        continueToken: String? = null,
        limit: Int = 50
    ): SpecialPageIndexPage = fetchAllPagesInternal(
        namespaceId = namespaceId,
        fromTitle = "",
        prefix = prefix,
        redirectFilter = redirectFilter,
        continueToken = continueToken,
        limit = limit
    )

    /**
     * Fetches a page of titles alphabetically starting at [fromTitle] (`特殊:所有页面`).
     */
    suspend fun fetchAllPages(
        fromTitle: String = "",
        namespaceId: Int = 0,
        redirectFilter: AllPagesRedirectFilter = AllPagesRedirectFilter.ALL,
        continueToken: String? = null,
        limit: Int = 50
    ): SpecialPageIndexPage = fetchAllPagesInternal(
        namespaceId = namespaceId,
        fromTitle = fromTitle,
        prefix = "",
        redirectFilter = redirectFilter,
        continueToken = continueToken,
        limit = limit
    )

    private suspend fun fetchAllPagesInternal(
        namespaceId: Int,
        fromTitle: String,
        prefix: String,
        redirectFilter: AllPagesRedirectFilter,
        continueToken: String?,
        limit: Int
    ): SpecialPageIndexPage {
        val params = buildAllPagesParams(
            namespaceId = namespaceId,
            fromTitle = fromTitle,
            prefix = prefix,
            redirectFilter = redirectFilter,
            continueToken = continueToken,
            limit = limit
        )
        val root = apiClient.getJson(params)
        checkApiError(root)
        return parseAllPagesJson(root)
    }

    /**
     * Fetches site categories (`特殊:分类`) via `list=allcategories&acprop=size|hidden`.
     * When [hideHidden] is enabled, filters out hidden categories and automatically advances up to
     * 2 extra batches if an entire page consists solely of hidden maintenance categories.
     */
    suspend fun fetchCategories(
        from: String = "",
        prefix: String = "",
        hideEmpty: Boolean = false,
        hideHidden: Boolean = false,
        continueToken: String? = null,
        limit: Int = 50
    ): SpecialCategoriesPage {
        val collected = ArrayList<SpecialCategoryItem>()
        var cursor = continueToken
        var attempts = 0
        val maxAttempts = if (hideHidden) 3 else 1

        while (attempts < maxAttempts) {
            attempts++
            val params = buildCategoriesParams(
                from = from,
                prefix = prefix,
                hideEmpty = hideEmpty,
                continueToken = cursor,
                limit = limit
            )
            val root = apiClient.getJson(params)
            checkApiError(root)
            val page = parseAllCategoriesJson(root)
            val filtered = if (hideHidden) page.items.filterNot { it.isHidden } else page.items
            collected.addAll(filtered)
            val next = page.nextContinue?.takeIf { it != cursor }
            cursor = next
            if (collected.isNotEmpty() || next == null) {
                break
            }
        }

        return SpecialCategoriesPage(
            items = collected.distinctBy { it.name },
            nextContinue = cursor
        )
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

        fun buildBacklinksParams(
            targetTitle: String,
            namespaceId: Int?,
            includeRedirects: Boolean,
            continueToken: String?,
            limit: Int
        ): Map<String, String> = buildMap {
            put("action", "query")
            put("list", "backlinks")
            put("bltitle", targetTitle.trim())
            put("bllimit", limit.coerceIn(1, 100).toString())
            if (namespaceId != null && namespaceId >= 0) {
                put("blnamespace", namespaceId.toString())
            }
            if (includeRedirects) {
                put("blredirect", "1")
                put("blfilterredir", "all")
            } else {
                put("blfilterredir", "nonredirects")
            }
            if (!continueToken.isNullOrBlank()) {
                put("blcontinue", continueToken)
            }
        }

        fun buildEmbeddedInParams(
            targetTitle: String,
            namespaceId: Int?,
            includeRedirects: Boolean,
            continueToken: String?,
            limit: Int
        ): Map<String, String> = buildMap {
            put("action", "query")
            put("list", "embeddedin")
            put("eititle", targetTitle.trim())
            put("eilimit", limit.coerceIn(1, 100).toString())
            if (namespaceId != null && namespaceId >= 0) {
                put("einamespace", namespaceId.toString())
            }
            put("eifilterredir", if (includeRedirects) "all" else "nonredirects")
            if (!continueToken.isNullOrBlank()) {
                put("eicontinue", continueToken)
            }
        }

        fun buildImageUsageParams(
            targetTitle: String,
            namespaceId: Int?,
            includeRedirects: Boolean,
            continueToken: String?,
            limit: Int
        ): Map<String, String> = buildMap {
            put("action", "query")
            put("list", "imageusage")
            put("iutitle", targetTitle.trim())
            put("iulimit", limit.coerceIn(1, 100).toString())
            if (namespaceId != null && namespaceId >= 0) {
                put("iunamespace", namespaceId.toString())
            }
            if (includeRedirects) {
                put("iuredirect", "1")
                put("iufilterredir", "all")
            } else {
                put("iufilterredir", "nonredirects")
            }
            if (!continueToken.isNullOrBlank()) {
                put("iucontinue", continueToken)
            }
        }

        fun buildAllPagesParams(
            namespaceId: Int = 0,
            fromTitle: String = "",
            prefix: String = "",
            redirectFilter: AllPagesRedirectFilter = AllPagesRedirectFilter.ALL,
            continueToken: String? = null,
            limit: Int = 50
        ): Map<String, String> = buildMap {
            put("action", "query")
            put("generator", "allpages")
            put("prop", "info")
            put("gapnamespace", namespaceId.coerceAtLeast(0).toString())
            put("gaplimit", limit.coerceIn(1, 100).toString())
            put("gapfilterredir", redirectFilter.apiValue)
            val cleanPrefix = prefix.trim()
            val cleanFrom = fromTitle.trim()
            if (cleanPrefix.isNotEmpty()) {
                put("gapprefix", cleanPrefix)
            } else if (cleanFrom.isNotEmpty() && continueToken.isNullOrBlank()) {
                put("gapfrom", cleanFrom)
            }
            if (!continueToken.isNullOrBlank()) {
                put("gapcontinue", continueToken)
            }
        }

        fun buildCategoriesParams(
            from: String = "",
            prefix: String = "",
            hideEmpty: Boolean = false,
            continueToken: String? = null,
            limit: Int = 50
        ): Map<String, String> = buildMap {
            put("action", "query")
            put("list", "allcategories")
            put("acprop", "size|hidden")
            put("aclimit", limit.coerceIn(1, 100).toString())
            if (hideEmpty) {
                put("acmin", "1")
            }
            val cleanPrefix = prefix.trim()
            val cleanFrom = from.trim()
            if (cleanPrefix.isNotEmpty()) {
                put("acprefix", cleanPrefix)
            } else if (cleanFrom.isNotEmpty() && continueToken.isNullOrBlank()) {
                put("acfrom", cleanFrom)
            }
            if (!continueToken.isNullOrBlank()) {
                put("accontinue", continueToken)
            }
        }

        fun parseBacklinksJson(root: JsonObject): Pair<List<WhatLinksHereItem>, String?> {
            val arr = root["query"]?.jsonObject?.get("backlinks") as? JsonArray
                ?: return emptyList<WhatLinksHereItem>() to null
            val items = arr.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isBlank()) return@mapNotNull null
                val isRedirect = obj["redirect"]?.jsonPrimitive?.booleanOrNull == true ||
                    obj["redirect"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
                val redirChildren = (obj["redirlinks"] as? JsonArray)?.mapNotNull { childElem ->
                    val childObj = childElem as? JsonObject ?: return@mapNotNull null
                    val childTitle = childObj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (childTitle.isBlank()) return@mapNotNull null
                    RedirectChildLink(
                        pageId = childObj["pageid"]?.jsonPrimitive?.intOrNull ?: 0,
                        namespace = childObj["ns"]?.jsonPrimitive?.intOrNull ?: 0,
                        title = childTitle
                    )
                }.orEmpty()
                val relations = buildSet {
                    add(BacklinkRelationKind.LINK)
                    if (isRedirect) add(BacklinkRelationKind.REDIRECT)
                }
                WhatLinksHereItem(
                    pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0,
                    namespace = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0,
                    title = title,
                    relations = relations,
                    isRedirect = isRedirect,
                    redirectLinks = redirChildren
                )
            }
            val next = root["continue"]?.jsonObject
                ?.get("blcontinue")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
            return items to next
        }

        fun parseEmbeddedInJson(root: JsonObject): Pair<List<WhatLinksHereItem>, String?> {
            val arr = root["query"]?.jsonObject?.get("embeddedin") as? JsonArray
                ?: return emptyList<WhatLinksHereItem>() to null
            val items = arr.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isBlank()) return@mapNotNull null
                val isRedirect = obj["redirect"]?.jsonPrimitive?.booleanOrNull == true ||
                    obj["redirect"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
                val relations = buildSet {
                    add(BacklinkRelationKind.EMBED)
                    if (isRedirect) add(BacklinkRelationKind.REDIRECT)
                }
                WhatLinksHereItem(
                    pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0,
                    namespace = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0,
                    title = title,
                    relations = relations,
                    isRedirect = isRedirect
                )
            }
            val next = root["continue"]?.jsonObject
                ?.get("eicontinue")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
            return items to next
        }

        fun parseImageUsageJson(root: JsonObject): Pair<List<WhatLinksHereItem>, String?> {
            val arr = root["query"]?.jsonObject?.get("imageusage") as? JsonArray
                ?: return emptyList<WhatLinksHereItem>() to null
            val items = arr.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isBlank()) return@mapNotNull null
                val isRedirect = obj["redirect"]?.jsonPrimitive?.booleanOrNull == true ||
                    obj["redirect"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
                val redirChildren = (obj["redirlinks"] as? JsonArray)?.mapNotNull { childElem ->
                    val childObj = childElem as? JsonObject ?: return@mapNotNull null
                    val childTitle = childObj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (childTitle.isBlank()) return@mapNotNull null
                    RedirectChildLink(
                        pageId = childObj["pageid"]?.jsonPrimitive?.intOrNull ?: 0,
                        namespace = childObj["ns"]?.jsonPrimitive?.intOrNull ?: 0,
                        title = childTitle
                    )
                }.orEmpty()
                val relations = buildSet {
                    add(BacklinkRelationKind.IMAGE_USAGE)
                    if (isRedirect) add(BacklinkRelationKind.REDIRECT)
                }
                WhatLinksHereItem(
                    pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0,
                    namespace = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0,
                    title = title,
                    relations = relations,
                    isRedirect = isRedirect,
                    redirectLinks = redirChildren
                )
            }
            val next = root["continue"]?.jsonObject
                ?.get("iucontinue")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
            return items to next
        }

        /**
         * Coalesces items across `backlinks`, `embeddedin`, and `imageusage` by `(namespace, title)`,
         * merging their relation badges and secondary redirect links without losing order.
         */
        fun mergeWhatLinksHereItems(
            backlinks: List<WhatLinksHereItem>,
            embeddedIn: List<WhatLinksHereItem>,
            imageUsage: List<WhatLinksHereItem>
        ): List<WhatLinksHereItem> {
            val merged = LinkedHashMap<String, WhatLinksHereItem>()
            fun ingest(list: List<WhatLinksHereItem>) {
                for (item in list) {
                    val key = "${item.namespace}:${item.title}"
                    val existing = merged[key]
                    if (existing == null) {
                        merged[key] = item
                    } else {
                        val combinedChildren = (existing.redirectLinks + item.redirectLinks)
                            .distinctBy { "${it.namespace}:${it.title}" }
                        merged[key] = existing.copy(
                            pageId = existing.pageId.takeIf { it > 0 } ?: item.pageId,
                            relations = existing.relations + item.relations,
                            isRedirect = existing.isRedirect || item.isRedirect,
                            redirectLinks = combinedChildren
                        )
                    }
                }
            }
            ingest(backlinks)
            ingest(embeddedIn)
            ingest(imageUsage)
            return merged.values.toList()
        }

        /**
         * Pure JVM-testable parser supporting both `generator=allpages&prop=info` (`query.pages` +
         * `gapcontinue`, with `redirect` & `length`) and classic `list=allpages` (`query.allpages` + `apcontinue`).
         * Sorts `generator=allpages` batches by MediaWiki `ap_title` collation (`title.replace(' ', '_')`)
         * because `action=query&generator=...` orders `pages` by `pageid`.
         */
        fun parseAllPagesJson(root: JsonObject): SpecialPageIndexPage {
            val queryObj = root["query"]?.jsonObject
                ?: return SpecialPageIndexPage()
            val continueObj = root["continue"]?.jsonObject

            val pagesArr = queryObj["pages"] as? JsonArray
            if (pagesArr != null) {
                val items = pagesArr.mapNotNull { elem ->
                    val obj = elem as? JsonObject ?: return@mapNotNull null
                    val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (title.isBlank()) return@mapNotNull null
                    val isRedirect = obj["redirect"]?.jsonPrimitive?.booleanOrNull == true ||
                        obj["redirect"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
                    SpecialPageIndexItem(
                        pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0,
                        namespace = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0,
                        title = title,
                        isRedirect = isRedirect,
                        lengthBytes = obj["length"]?.jsonPrimitive?.intOrNull,
                        touchedIso = obj["touched"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    )
                }.sortedBy { it.title.replace(' ', '_') }
                val next = continueObj?.get("gapcontinue")?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                return SpecialPageIndexPage(items = items, nextContinue = next)
            }

            val allPagesArr = queryObj["allpages"] as? JsonArray
                ?: return SpecialPageIndexPage()
            val items = allPagesArr.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isBlank()) return@mapNotNull null
                SpecialPageIndexItem(
                    pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0,
                    namespace = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0,
                    title = title
                )
            }
            val next = continueObj?.get("apcontinue")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
            return SpecialPageIndexPage(items = items, nextContinue = next)
        }

        fun parseAllCategoriesJson(root: JsonObject): SpecialCategoriesPage {
            val arr = root["query"]?.jsonObject?.get("allcategories") as? JsonArray
                ?: return SpecialCategoriesPage()
            val items = arr.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val name = obj["category"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    .ifBlank { obj["*"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty() }
                if (name.isBlank()) return@mapNotNull null
                val pages = obj["pages"]?.jsonPrimitive?.intOrNull ?: 0
                val subcats = obj["subcats"]?.jsonPrimitive?.intOrNull ?: 0
                val files = obj["files"]?.jsonPrimitive?.intOrNull ?: 0
                val size = obj["size"]?.jsonPrimitive?.intOrNull ?: (pages + subcats + files)
                val isHidden = obj["hidden"]?.jsonPrimitive?.booleanOrNull == true ||
                    obj["hidden"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
                SpecialCategoryItem(
                    name = name,
                    totalSize = size.coerceAtLeast(0),
                    pageCount = pages.coerceAtLeast(0),
                    subcatCount = subcats.coerceAtLeast(0),
                    fileCount = files.coerceAtLeast(0),
                    isHidden = isHidden
                )
            }
            val next = root["continue"]?.jsonObject
                ?.get("accontinue")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
            return SpecialCategoriesPage(items = items, nextContinue = next)
        }
    }
}
