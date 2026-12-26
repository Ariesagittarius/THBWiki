package cc.thbwiki.reader.data.network

import cc.thbwiki.reader.data.editor.DiffLineType
import cc.thbwiki.reader.data.editor.WikitextLineDiff
import cc.thbwiki.reader.data.model.RevisionDiffData
import cc.thbwiki.reader.data.model.RevisionDiffHunk
import cc.thbwiki.reader.data.model.RevisionDiffInlineSpan
import cc.thbwiki.reader.data.model.RevisionDiffLine
import cc.thbwiki.reader.data.model.RevisionDiffLineKind
import cc.thbwiki.reader.data.model.UserAchievementInfo
import cc.thbwiki.reader.data.model.UserPageContentState
import cc.thbwiki.reader.data.model.UserProfileExtras
import cc.thbwiki.reader.data.model.UserProfileInfoField
import cc.thbwiki.reader.data.model.UserSocialActivityItem
import cc.thbwiki.reader.data.model.UserSocialActivityKind
import cc.thbwiki.reader.data.model.UserSocialProfileData
import cc.thbwiki.reader.data.model.UserSocialRelationItem
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.CacheControl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Self-contained lightweight network & HTML parsing helper for User Profile enhancements:
 * 1. Fetches & parses THBWiki SocialProfile HTML (`https://thwiki.cc/用户:<name>`) into typed models
 * 2. Concurrently detects & parses `用户Wiki:<name>` (NS 200) via `action=parse` + [WikiHtmlParser]
 *    and discovers `用户:<name>` `pageid` for FlowThread visitor comments
 * 3. Fetches MediaWiki revision diffs (`action=compare` or new-page revision wikitext) and parses
 *    `compare.body` into unified mobile-friendly hunks with character-level `<del>`/`<ins>` spans.
 */
class UserProfileExtraApi(
    private val okHttpClient: OkHttpClient,
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
    private val apiBaseUrlProvider: () -> String = { ThbWikiSiteConfig.API_BASE },
    private val siteBaseUrlProvider: () -> String = { ThbWikiSiteConfig.SITE_BASE }
) {
    private data class CachedExtras(
        val data: UserProfileExtras,
        val cachedAtMs: Long
    )

    private data class CachedUserWiki(
        val state: UserPageContentState,
        val cachedAtMs: Long
    )

    private val extrasCacheLock = Any()
    private val extrasCache = object : LinkedHashMap<String, CachedExtras>(12, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedExtras>?): Boolean =
            size > MAX_CACHED_EXTRAS
    }

    private val userWikiCacheLock = Any()
    private val userWikiCache = object : LinkedHashMap<String, CachedUserWiki>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedUserWiki>?): Boolean =
            size > 8
    }

    private val diffCacheLock = Any()
    private val diffCache = object : LinkedHashMap<String, RevisionDiffData>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, RevisionDiffData>?): Boolean =
            size > MAX_CACHED_DIFFS
    }

    /**
     * Concurrently loads SocialProfile HTML and lightweight `用户:<name>` / `用户Wiki:<name>` page
     * metadata for [rawUsername]. The heavy `用户Wiki:<name>` (NS 200) HTML body is intentionally
     * NOT fetched here; call [loadUserWikiPage] on demand when the user explicitly requests it.
     */
    suspend fun loadUserExtras(
        rawUsername: String,
        forceRefresh: Boolean = false
    ): UserProfileExtras = coroutineScope {
        val normalized = WikiUserIdentity.normalizeUsername(rawUsername)
        if (normalized.isBlank() ||
            WikiUserIdentity.isAnonymousPlaceholder(normalized) ||
            WikiUserIdentity.isIpAddress(normalized)
        ) {
            return@coroutineScope UserProfileExtras()
        }

        val cacheKey = normalized.lowercase()
        if (forceRefresh) {
            synchronized(extrasCacheLock) { extrasCache.remove(cacheKey) }
            synchronized(userWikiCacheLock) { userWikiCache.remove(cacheKey) }
        } else {
            getCachedExtras(cacheKey)?.let { return@coroutineScope it }
        }

        val socialDeferred = async {
            runCatching {
                val html = fetchUserProfileHtml(normalized, bypassCache = forceRefresh)
                withContext(Dispatchers.Default) {
                    parseSocialProfileHtml(html)
                }
            }.getOrNull()
        }
        val pageIdsDeferred = async {
            runCatching {
                fetchUserNamespacePageIds(normalized, bypassCache = forceRefresh)
            }.getOrDefault(UserNamespacePageIds())
        }

        val social = socialDeferred.await()
        val pageIds = pageIdsDeferred.await()

        val resolvedPageId = pageIds.userPageId.takeIf { it > 0 }
            ?: social?.userPageId?.takeIf { it > 0 }
            ?: 0

        val result = UserProfileExtras(
            socialProfile = social,
            userWikiPageState = UserPageContentState.NotCreated,
            userPageId = resolvedPageId,
            userWikiPageTitle = pageIds.userWikiTitle
        )

        if (social != null || resolvedPageId > 0 || !pageIds.userWikiTitle.isNullOrBlank()) {
            putCachedExtras(cacheKey, result)
        }
        result
    }

    /**
     * On-demand loader for the heavy `用户Wiki:<name>` (NS 200) page body.
     * Parses HTML on [Dispatchers.Default] and caches results in memory per username.
     */
    suspend fun loadUserWikiPage(
        rawUsername: String,
        forceRefresh: Boolean = false
    ): UserPageContentState {
        val normalized = WikiUserIdentity.normalizeUsername(rawUsername)
        if (normalized.isBlank() ||
            WikiUserIdentity.isAnonymousPlaceholder(normalized) ||
            WikiUserIdentity.isIpAddress(normalized)
        ) {
            return UserPageContentState.NotCreated
        }

        val cacheKey = normalized.lowercase()
        if (forceRefresh) {
            synchronized(userWikiCacheLock) { userWikiCache.remove(cacheKey) }
        } else {
            val now = System.currentTimeMillis()
            val cached = synchronized(userWikiCacheLock) {
                val entry = userWikiCache[cacheKey]
                if (entry != null && now - entry.cachedAtMs <= EXTRAS_CACHE_TTL_MS) {
                    entry.state
                } else {
                    userWikiCache.remove(cacheKey)
                    null
                }
            }
            if (cached != null) return cached
        }

        val fetched = runCatching {
            fetchUserWikiPageState(normalized, bypassCache = forceRefresh)
        }.getOrElse { e ->
            return UserPageContentState.Error(e.message?.takeIf { it.isNotBlank() } ?: "加载用户Wiki失败")
        }

        synchronized(userWikiCacheLock) {
            userWikiCache[cacheKey] = CachedUserWiki(fetched, System.currentTimeMillis())
        }
        return fetched
    }

    /**
     * Fetches the revision diff for [revId] against [parentId] (or its preceding revision via
     * `torelative=prev` when [parentId] is unknown and [isNewPage] is false).
     * When [parentId] == 0 and the revision is a newly created page, fetches the revision's full
     * wikitext and marks every line as newly added.
     */
    suspend fun fetchRevisionDiff(
        revId: Long,
        parentId: Long = 0L,
        title: String = "",
        isNewPage: Boolean = false
    ): RevisionDiffData {
        require(revId > 0L) { "无效的修订版本号" }

        val cacheKey = "$revId:$parentId:$isNewPage"
        synchronized(diffCacheLock) {
            diffCache[cacheKey]?.let { return it }
        }

        val result = if (parentId <= 0L && isNewPage) {
            fetchNewPageRevisionDiff(revId = revId, fallbackTitle = title)
        } else {
            val compareAttempt = runCatching {
                val params = linkedMapOf(
                    "action" to "compare",
                    "prop" to "diff|title|ids|user|comment|size|timestamp"
                )
                if (parentId > 0L) {
                    params["fromrev"] = parentId.toString()
                    params["torev"] = revId.toString()
                } else {
                    // When parentId wasn't provided by list=usercontribs, MediaWiki's torelative=prev
                    // compares the preceding revision -> revId in a single round-trip.
                    params["fromrev"] = revId.toString()
                    params["torelative"] = "prev"
                }

                val root = getApiJson(params)
                checkApiError(root)
                val compareObj = root["compare"]?.jsonObject
                    ?: throw IOException("未返回修订对比数据")

                val resolvedParentId = compareObj["fromrevid"]?.jsonPrimitive?.longOrNull ?: parentId.coerceAtLeast(0L)
                val resolvedRevId = compareObj["torevid"]?.jsonPrimitive?.longOrNull ?: revId
                val resolvedTitle = compareObj["totitle"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: compareObj["fromtitle"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: title
                val user = compareObj["touser"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val timestamp = compareObj["totimestamp"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val comment = compareObj["tocomment"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val fromSize = compareObj["fromsize"]?.jsonPrimitive?.intOrNull
                val toSize = compareObj["tosize"]?.jsonPrimitive?.intOrNull
                val sizeDiff = when {
                    fromSize != null && toSize != null -> toSize - fromSize
                    resolvedParentId <= 0L && toSize != null -> toSize
                    else -> null
                }
                val bodyHtml = compareObj["body"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val actuallyNewPage = resolvedParentId <= 0L

                if (actuallyNewPage && (bodyHtml.isBlank() || (toSize ?: 0) > 0)) {
                    // For initial revisions, fetching raw revision content gives clean full-added lines
                    // without mixed blank-context markers from MediaWiki's compare table.
                    runCatching {
                        fetchNewPageRevisionDiff(revId = resolvedRevId, fallbackTitle = resolvedTitle)
                    }.getOrElse {
                        buildCompareDiffResult(
                            title = resolvedTitle,
                            revId = resolvedRevId,
                            parentId = 0L,
                            user = user,
                            timestampIso = timestamp,
                            comment = comment,
                            fromSize = fromSize,
                            toSize = toSize,
                            sizeDiff = sizeDiff,
                            isNewPage = true,
                            bodyHtml = bodyHtml
                        )
                    }
                } else if (bodyHtml.isBlank() && resolvedParentId > 0L && fromSize != null && toSize != null && fromSize != toSize) {
                    // Fallback to local WikitextLineDiff if server compare omitted HTML body despite size change
                    runCatching {
                        fetchTwoRevisionWikitextDiff(
                            oldRevId = resolvedParentId,
                            newRevId = resolvedRevId,
                            fallbackTitle = resolvedTitle
                        )
                    }.getOrElse {
                        buildCompareDiffResult(
                            title = resolvedTitle,
                            revId = resolvedRevId,
                            parentId = resolvedParentId,
                            user = user,
                            timestampIso = timestamp,
                            comment = comment,
                            fromSize = fromSize,
                            toSize = toSize,
                            sizeDiff = sizeDiff,
                            isNewPage = false,
                            bodyHtml = bodyHtml
                        )
                    }
                } else {
                    buildCompareDiffResult(
                        title = resolvedTitle,
                        revId = resolvedRevId,
                        parentId = resolvedParentId,
                        user = user,
                        timestampIso = timestamp,
                        comment = comment,
                        fromSize = fromSize,
                        toSize = toSize,
                        sizeDiff = sizeDiff,
                        isNewPage = actuallyNewPage,
                        bodyHtml = bodyHtml
                    )
                }
            }

            compareAttempt.getOrElse { compareError ->
                if (compareError is kotlinx.coroutines.CancellationException) throw compareError
                if (parentId > 0L) {
                    runCatching {
                        fetchTwoRevisionWikitextDiff(
                            oldRevId = parentId,
                            newRevId = revId,
                            fallbackTitle = title
                        )
                    }.getOrElse { throw compareError }
                } else {
                    throw compareError
                }
            }
        }

        synchronized(diffCacheLock) {
            diffCache[cacheKey] = result
        }
        return result
    }

    private suspend fun buildCompareDiffResult(
        title: String,
        revId: Long,
        parentId: Long,
        user: String,
        timestampIso: String,
        comment: String,
        fromSize: Int?,
        toSize: Int?,
        sizeDiff: Int?,
        isNewPage: Boolean,
        bodyHtml: String
    ): RevisionDiffData {
        val hunks = withContext(Dispatchers.Default) {
            parseCompareDiffBody(bodyHtml)
        }
        var addedLines = 0
        var deletedLines = 0
        for (hunk in hunks) {
            for (line in hunk.lines) {
                when (line.kind) {
                    RevisionDiffLineKind.ADDED -> addedLines++
                    RevisionDiffLineKind.DELETED -> deletedLines++
                    RevisionDiffLineKind.CONTEXT -> Unit
                }
            }
        }
        return RevisionDiffData(
            title = title,
            revId = revId,
            parentId = parentId,
            user = user,
            timestampIso = timestampIso,
            comment = comment,
            fromSize = fromSize,
            toSize = toSize,
            sizeDiff = sizeDiff,
            isNewPage = isNewPage,
            isEmptyDiff = hunks.isEmpty(),
            hunks = hunks,
            addedLineCount = addedLines,
            deletedLineCount = deletedLines
        )
    }

    private suspend fun fetchNewPageRevisionDiff(
        revId: Long,
        fallbackTitle: String
    ): RevisionDiffData {
        val root = getApiJson(
            mapOf(
                "action" to "query",
                "prop" to "revisions",
                "revids" to revId.toString(),
                "rvprop" to "ids|timestamp|user|comment|size|content",
                "rvslots" to "main"
            )
        )
        checkApiError(root)
        val pageObj = root["query"]?.jsonObject
            ?.get("pages")?.jsonArray
            ?.firstOrNull()?.jsonObject
            ?: throw IOException("未找到该修订版本")
        val resolvedTitle = pageObj["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: fallbackTitle
        val revObj = pageObj["revisions"]?.jsonArray?.firstOrNull()?.jsonObject
            ?: throw IOException("该修订内容不可访问")

        val resolvedRevId = revObj["revid"]?.jsonPrimitive?.longOrNull ?: revId
        val parentId = revObj["parentid"]?.jsonPrimitive?.longOrNull ?: 0L
        val user = revObj["user"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val timestamp = revObj["timestamp"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val comment = revObj["comment"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val size = revObj["size"]?.jsonPrimitive?.intOrNull
        val rawContent = revObj["slots"]?.jsonObject
            ?.get("main")?.jsonObject
            ?.get("content")?.jsonPrimitive?.contentOrNull
            ?: revObj["content"]?.jsonPrimitive?.contentOrNull
            ?: ""

        if (rawContent.isEmpty()) {
            return RevisionDiffData(
                title = resolvedTitle,
                revId = resolvedRevId,
                parentId = parentId,
                user = user,
                timestampIso = timestamp,
                comment = comment,
                fromSize = 0,
                toSize = size ?: 0,
                sizeDiff = size ?: 0,
                isNewPage = true,
                isEmptyDiff = true,
                hunks = emptyList(),
                addedLineCount = 0,
                deletedLineCount = 0
            )
        }

        val rawLines = rawContent.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val diffLines = rawLines.map { line ->
            RevisionDiffLine(
                kind = RevisionDiffLineKind.ADDED,
                spans = listOf(RevisionDiffInlineSpan(text = line, isEmphasized = false))
            )
        }
        val hunk = RevisionDiffHunk(
            header = "新建页面 · 全量新增（共 ${diffLines.size} 行）",
            oldLineLabel = "",
            newLineLabel = "第 1 行起",
            lines = diffLines
        )
        return RevisionDiffData(
            title = resolvedTitle,
            revId = resolvedRevId,
            parentId = parentId,
            user = user,
            timestampIso = timestamp,
            comment = comment,
            fromSize = 0,
            toSize = size,
            sizeDiff = size,
            isNewPage = true,
            isEmptyDiff = false,
            hunks = listOf(hunk),
            addedLineCount = diffLines.size,
            deletedLineCount = 0
        )
    }

    /**
     * Fallback diff engine fetching raw wikitext for `oldRevId|newRevId` via
     * `action=query&prop=revisions&revids=old|new&rvslots=main` and computing unified hunks locally
     * with [WikitextLineDiff].
     */
    private suspend fun fetchTwoRevisionWikitextDiff(
        oldRevId: Long,
        newRevId: Long,
        fallbackTitle: String
    ): RevisionDiffData {
        val root = getApiJson(
            mapOf(
                "action" to "query",
                "prop" to "revisions",
                "revids" to "$oldRevId|$newRevId",
                "rvprop" to "ids|timestamp|user|comment|size|content",
                "rvslots" to "main"
            )
        )
        checkApiError(root)
        val pages = root["query"]?.jsonObject?.get("pages")?.jsonArray
            ?: throw IOException("未找到修订原文数据")

        var resolvedTitle = fallbackTitle
        var oldObj: JsonObject? = null
        var newObj: JsonObject? = null
        for (pageElem in pages) {
            val page = pageElem.jsonObject
            val pageTitle = page["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            if (pageTitle != null && resolvedTitle.isBlank()) resolvedTitle = pageTitle
            val revs = page["revisions"]?.jsonArray ?: continue
            for (revElem in revs) {
                val r = revElem.jsonObject
                val id = r["revid"]?.jsonPrimitive?.longOrNull ?: continue
                if (id == oldRevId) oldObj = r
                if (id == newRevId) {
                    newObj = r
                    if (pageTitle != null) resolvedTitle = pageTitle
                }
            }
        }

        val targetRev = newObj ?: throw IOException("未找到目标修订 #$newRevId 原文")
        val oldText = oldObj?.get("slots")?.jsonObject?.get("main")?.jsonObject
            ?.get("content")?.jsonPrimitive?.contentOrNull
            ?: oldObj?.get("content")?.jsonPrimitive?.contentOrNull
            ?: ""
        val newText = targetRev["slots"]?.jsonObject?.get("main")?.jsonObject
            ?.get("content")?.jsonPrimitive?.contentOrNull
            ?: targetRev["content"]?.jsonPrimitive?.contentOrNull
            ?: ""

        val fromSize = oldObj?.get("size")?.jsonPrimitive?.intOrNull
        val toSize = targetRev["size"]?.jsonPrimitive?.intOrNull
        val sizeDiff = if (fromSize != null && toSize != null) toSize - fromSize else null
        val user = targetRev["user"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val timestamp = targetRev["timestamp"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val comment = targetRev["comment"]?.jsonPrimitive?.contentOrNull.orEmpty()

        return withContext(Dispatchers.Default) {
            buildDiffDataFromWikitext(
                title = resolvedTitle,
                oldRevId = oldRevId,
                newRevId = newRevId,
                user = user,
                timestampIso = timestamp,
                comment = comment,
                fromSize = fromSize,
                toSize = toSize,
                sizeDiff = sizeDiff,
                oldText = oldText,
                newText = newText
            )
        }
    }

    private data class UserNamespacePageIds(
        val userPageId: Int = 0,
        val userWikiPageId: Int = 0,
        val userWikiTitle: String? = null
    )

    private suspend fun fetchUserNamespacePageIds(
        normalizedUsername: String,
        bypassCache: Boolean
    ): UserNamespacePageIds {
        val userTitle = "用户:$normalizedUsername"
        val userWikiTitle = "用户Wiki:$normalizedUsername"
        val root = getApiJson(
            params = mapOf(
                "action" to "query",
                "titles" to "$userTitle|$userWikiTitle",
                "prop" to "info",
                "redirects" to "1"
            ),
            bypassCache = bypassCache
        )
        val pages = root["query"]?.jsonObject?.get("pages")?.jsonArray ?: return UserNamespacePageIds()
        var userPageId = 0
        var userWikiPageId = 0
        var resolvedWikiTitle: String? = null
        for (elem in pages) {
            val obj = elem.jsonObject
            val isMissing = obj["missing"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            if (isMissing) continue
            val ns = obj["ns"]?.jsonPrimitive?.intOrNull ?: -1
            val pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0
            val title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val length = obj["length"]?.jsonPrimitive?.intOrNull ?: 0
            if (ns == 2 && pageId > 0) {
                userPageId = pageId
            } else if (ns == 200 && pageId > 0) {
                userWikiPageId = pageId
                if (length > 0 && title.isNotBlank()) {
                    resolvedWikiTitle = title
                }
            }
        }
        return UserNamespacePageIds(
            userPageId = userPageId,
            userWikiPageId = userWikiPageId,
            userWikiTitle = resolvedWikiTitle
        )
    }

    private suspend fun fetchUserWikiPageState(
        normalizedUsername: String,
        bypassCache: Boolean
    ): UserPageContentState {
        val targetTitle = "用户Wiki:$normalizedUsername"
        val root = getApiJson(
            params = mapOf(
                "action" to "parse",
                "page" to targetTitle,
                "prop" to "text|sections|displaytitle|categories|revid",
                "disablelimitreport" to "1",
                "disableeditsection" to "1",
                "disabletoc" to "1",
                "redirects" to "1"
            ),
            bypassCache = bypassCache
        )
        val err = root["error"]?.jsonObject
        if (err != null) {
            val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (code.equals("missingtitle", ignoreCase = true) ||
                code.equals("invalidtitle", ignoreCase = true) ||
                code.equals("nosuchpageid", ignoreCase = true)
            ) {
                return UserPageContentState.NotCreated
            }
            return UserPageContentState.NotCreated
        }
        val parseObj = root["parse"]?.jsonObject ?: return UserPageContentState.NotCreated
        val resolvedTitle = parseObj["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: targetTitle
        val rawDisplay = parseObj["displaytitle"]?.jsonPrimitive?.contentOrNull ?: resolvedTitle
        val cleanDisplay = Parser.unescapeEntities(
            rawDisplay.replace(Regex("<[^>]+>"), ""),
            false
        ).trim().ifBlank { resolvedTitle }

        val usedIndices = HashSet<String>()
        val sections = parseObj["sections"]?.jsonArray?.mapIndexedNotNull { secPos, secElem ->
            val s = secElem.jsonObject
            val rawIdx = s["index"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val idx = if (rawIdx.isNotBlank() && usedIndices.add(rawIdx)) {
                rawIdx
            } else {
                var fallback = "sec_${secPos + 1}"
                while (!usedIndices.add(fallback)) fallback += "_dup"
                fallback
            }
            val line = s["line"]?.jsonPrimitive?.contentOrNull
                ?.replace(Regex("<[^>]+>"), "")
                ?.let { Parser.unescapeEntities(it, false) }
                ?.trim()
                ?: return@mapIndexedNotNull null
            val htmlLevel = s["level"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            val tocLevel = s["toclevel"]?.jsonPrimitive?.intOrNull ?: htmlLevel ?: 1
            WikiSection(
                index = idx,
                level = tocLevel,
                title = line,
                number = s["number"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                anchor = s["anchor"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                htmlLevel = htmlLevel ?: (tocLevel + 1)
            )
        }.orEmpty()

        val categories = parseObj["categories"]?.jsonArray?.mapNotNull { catElem ->
            val c = catElem.jsonObject
            if (c["hidden"]?.jsonPrimitive?.contentOrNull == "true") return@mapNotNull null
            c["category"]?.jsonPrimitive?.contentOrNull?.replace("_", " ")
        }.orEmpty()

        val html = parseObj["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (html.isBlank()) return UserPageContentState.NotCreated

        val parsed = withContext(Dispatchers.Default) {
            WikiHtmlParser.parse(html = html, apiSections = sections)
        }
        val loaded = UserPageContentState.Loaded(
            pageTitle = resolvedTitle,
            displayTitle = cleanDisplay,
            leadBlocks = parsed.leadBlocks,
            sections = parsed.sections,
            footnotes = parsed.footnotes,
            categories = categories
        )
        return if (loaded.hasRenderableContent) loaded else UserPageContentState.NotCreated
    }

    private suspend fun fetchUserProfileHtml(
        normalizedUsername: String,
        bypassCache: Boolean
    ): String = withContext(Dispatchers.IO) {
        val clean = normalizedUsername.trim().replace(' ', '_')
        val encodedName = runCatching {
            URLEncoder.encode(clean, "UTF-8").replace("+", "%20")
        }.getOrDefault(clean)
        val base = siteBaseUrlProvider().trimEnd('/')
        val url = "$base/%E7%94%A8%E6%88%B7:$encodedName"
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", ThbWikiSiteConfig.USER_AGENT)
            .header("Referer", ThbWikiSiteConfig.REFERER)
            .header("Accept", "text/html,application/xhtml+xml")
        if (bypassCache) {
            reqBuilder.cacheControl(CacheControl.FORCE_NETWORK)
        }
        okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${response.message}")
            }
            response.body?.string().orEmpty()
        }
    }

    private suspend fun getApiJson(
        params: Map<String, String>,
        bypassCache: Boolean = false
    ): JsonObject = withContext(Dispatchers.IO) {
        val urlBuilder = apiBaseUrlProvider().toHttpUrl().newBuilder()
            .addQueryParameter("format", "json")
            .addQueryParameter("formatversion", "2")
        params.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }

        val reqBuilder = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", ThbWikiSiteConfig.USER_AGENT)
            .header("Referer", ThbWikiSiteConfig.REFERER)
            .header("Accept", "application/json")
        if (bypassCache) {
            reqBuilder.cacheControl(CacheControl.FORCE_NETWORK)
        }
        okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${response.message}")
            }
            val bodyStr = response.body?.string().orEmpty()
            if (bodyStr.isBlank()) throw IOException("Empty response from THBWiki API")
            json.parseToJsonElement(bodyStr).jsonObject
        }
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

    private fun getCachedExtras(key: String): UserProfileExtras? = synchronized(extrasCacheLock) {
        val entry = extrasCache[key] ?: return null
        if (System.currentTimeMillis() - entry.cachedAtMs > EXTRAS_CACHE_TTL_MS) {
            extrasCache.remove(key)
            return null
        }
        entry.data
    }

    private fun putCachedExtras(key: String, data: UserProfileExtras) = synchronized(extrasCacheLock) {
        extrasCache[key] = CachedExtras(data = data, cachedAtMs = System.currentTimeMillis())
    }

    fun evictUserCache(rawUsername: String) {
        val normalized = WikiUserIdentity.normalizeUsername(rawUsername)
        if (normalized.isBlank()) return
        val key = normalized.lowercase()
        synchronized(extrasCacheLock) { extrasCache.remove(key) }
    }

    companion object {
        private const val MAX_CACHED_EXTRAS = 12
        private const val EXTRAS_CACHE_TTL_MS = 5L * 60L * 1000L
        private const val MAX_CACHED_DIFFS = 16

        private val WG_ARTICLE_ID_REGEX = Regex("""["']wgArticleId["']\s*:\s*(\d+)""")
        private val AVATAR_UID_REGEX = Regex("""thwikicc_wiki_(\d+)_""")
        private val SCORE_PROGRESS_REGEX = Regex("""(\d+)\s*/\s*(\d+)(?:\s*\(\s*(\d+)\s*%\s*\))?""")
        private val FIRST_INT_REGEX = Regex("""(\d+)""")
        private val RATIO_TOTAL_REGEX = Regex("""\d+\s*/\s*(\d+)""")
        private val MULTI_SPACE_REGEX = Regex("""[ \t\u00A0]+""")
        private val RELATIVE_TIME_SPACE_REGEX = Regex("""(\d+)\s*([天周月年小时分钟秒]+)\s*前""")

        /**
         * Pure JVM-testable parser for THBWiki SocialProfile user page HTML (`https://thwiki.cc/用户:<name>`).
         * Extracts achievements & titles, friends/foes, personal info, custom/other interests,
         * recent social activities, and `wgArticleId` for FlowThread comments.
         */
        fun parseSocialProfileHtml(html: String): UserSocialProfileData? {
            if (html.isBlank()) return null
            val doc = Jsoup.parse(html)
            val leftCol = doc.selectFirst("#user-page-left")
            val rightCol = doc.selectFirst("#user-page-right")

            val pageId = WG_ARTICLE_ID_REGEX.find(html)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val hasUserWikiLink = doc.select(".profile-actions a[href]").any { a ->
                val href = a.attr("href")
                val decoded = runCatching { URLDecoder.decode(href, "UTF-8") }.getOrDefault(href)
                decoded.contains("用户Wiki:", ignoreCase = true) ||
                    decoded.contains("UserWiki:", ignoreCase = true)
            }

            if (leftCol == null && rightCol == null) {
                return if (pageId > 0 || hasUserWikiLink) {
                    UserSocialProfileData(userPageId = pageId, hasUserWikiLink = hasUserWikiLink)
                } else {
                    null
                }
            }

            var achievement: UserAchievementInfo? = null
            val friends = mutableListOf<UserSocialRelationItem>()
            var totalFriendsCount: Int? = null
            var friendsAllUrl: String? = null
            val foes = mutableListOf<UserSocialRelationItem>()
            var totalFoesCount: Int? = null
            var foesAllUrl: String? = null
            var aboutMe: String? = null
            val personalInfo = mutableListOf<UserProfileInfoField>()
            val interestFields = mutableListOf<UserProfileInfoField>()
            val recentActivities = mutableListOf<UserSocialActivityItem>()

            for (column in listOfNotNull(leftCol, rightCol)) {
                var currentTitle = ""
                var currentActionLeft = ""
                var currentActionRightUrl: String? = null

                for (child in column.children()) {
                    if (child.hasClass("visualClear")) continue
                    if (child.hasClass("user-section-heading")) {
                        currentTitle = child.selectFirst(".user-section-title")?.text()?.trim().orEmpty()
                        currentActionLeft = child.selectFirst(".action-left")?.text()?.trim().orEmpty()
                        currentActionRightUrl = child.selectFirst(".action-right a[href]")
                            ?.attr("href")
                            ?.let { ThbWikiSiteConfig.resolveSiteUrl(it) }
                        continue
                    }

                    when {
                        child.hasClass("profile-info-container") -> {
                            when {
                                isAchievementSection(currentTitle) -> {
                                    achievement = parseAchievementContainer(child)
                                }
                                isPersonalInfoSection(currentTitle) -> {
                                    val parsedFields = extractProfileFieldsFromContainer(child)
                                    for (field in parsedFields) {
                                        if (field.label == "关于我" || field.label.equals("About me", ignoreCase = true)) {
                                            aboutMe = listOfNotNull(aboutMe, field.value)
                                                .joinToString("\n")
                                                .trim()
                                                .takeIf { it.isNotBlank() }
                                        } else {
                                            personalInfo.add(field)
                                        }
                                    }
                                }
                                else -> {
                                    // 自定义信息 / 其他信息 / Interests
                                    interestFields.addAll(extractProfileFieldsFromContainer(child))
                                }
                            }
                        }

                        child.hasClass("user-relationship-container") -> {
                            val parsedUsers = parseRelationshipContainer(child)
                            val totalCount = RATIO_TOTAL_REGEX.find(currentActionLeft)
                                ?.groupValues?.getOrNull(1)?.toIntOrNull()
                                ?: FIRST_INT_REGEX.find(currentActionLeft)?.groupValues?.getOrNull(1)?.toIntOrNull()
                                ?: parsedUsers.size.takeIf { it > 0 }

                            if (isFoeSection(currentTitle)) {
                                foes.addAll(parsedUsers)
                                totalFoesCount = totalCount
                                foesAllUrl = currentActionRightUrl
                            } else {
                                friends.addAll(parsedUsers)
                                totalFriendsCount = totalCount
                                friendsAllUrl = currentActionRightUrl
                            }
                        }

                        child.id() == "recent-all" -> {
                            recentActivities.addAll(parseRecentActivitiesContainer(child))
                        }
                    }
                }
            }

            val data = UserSocialProfileData(
                achievement = achievement?.takeIf { it.hasAnyData },
                friends = friends.distinctBy { it.username.lowercase() },
                totalFriendsCount = totalFriendsCount,
                friendsAllUrl = friendsAllUrl,
                foes = foes.distinctBy { it.username.lowercase() },
                totalFoesCount = totalFoesCount,
                foesAllUrl = foesAllUrl,
                aboutMe = aboutMe,
                personalInfo = personalInfo,
                interestFields = interestFields,
                recentActivities = recentActivities,
                userPageId = pageId,
                hasUserWikiLink = hasUserWikiLink
            )
            return if (data.hasSocialContent || pageId > 0 || hasUserWikiLink) data else null
        }

        private fun isAchievementSection(title: String): Boolean =
            title.contains("成就") || title.contains("头衔") || title.contains("Achievement", ignoreCase = true)

        private fun isPersonalInfoSection(title: String): Boolean =
            title.contains("个人信息") || title.contains("Personal", ignoreCase = true)

        private fun isFoeSection(title: String): Boolean =
            title.contains("对手") || title.contains("Foe", ignoreCase = true)

        private fun parseAchievementContainer(container: Element): UserAchievementInfo {
            val titleAnchor = container.selectFirst("a.achievtitle")
            var currentTitle = titleAnchor?.text()?.trim()?.takeIf { it.isNotBlank() }
            val titleDescription = titleAnchor?.attr("title")?.trim()?.takeIf { it.isNotBlank() }
            var count: Int? = null
            var level: Int? = null
            var currentScore: Int? = null
            var nextLevelScore: Int? = null
            var progressPercent: Int? = null
            var rawScoreText: String? = null

            for (row in container.children()) {
                if (row.tagName().lowercase() != "div") continue
                val label = row.selectFirst("b")?.text()?.trim().orEmpty()
                val cloned = row.clone()
                cloned.selectFirst("b")?.remove()
                val valueText = normalizeInlineSpace(cloned.text())
                if (valueText.isBlank()) continue

                when {
                    label.contains("当前头衔") || label.contains("Title", ignoreCase = true) -> {
                        if (currentTitle.isNullOrBlank()) currentTitle = valueText
                    }
                    label.contains("成就数") -> {
                        count = FIRST_INT_REGEX.find(valueText)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    }
                    label == "等级" || label.equals("Level", ignoreCase = true) -> {
                        level = FIRST_INT_REGEX.find(valueText)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    }
                    label.contains("分数") || label.contains("Points", ignoreCase = true) -> {
                        rawScoreText = valueText
                        val m = SCORE_PROGRESS_REGEX.find(valueText)
                        if (m != null) {
                            currentScore = m.groupValues[1].toIntOrNull()
                            nextLevelScore = m.groupValues[2].toIntOrNull()
                            progressPercent = m.groupValues[3].toIntOrNull()
                        }
                    }
                }
            }

            return UserAchievementInfo(
                currentTitle = currentTitle,
                currentTitleDescription = titleDescription,
                achievementCount = count,
                level = level,
                currentScore = currentScore,
                nextLevelScore = nextLevelScore,
                progressPercent = progressPercent,
                rawScoreText = rawScoreText
            )
        }

        private fun parseRelationshipContainer(container: Element): List<UserSocialRelationItem> {
            val items = mutableListOf<UserSocialRelationItem>()
            for (anchor in container.select("> a")) {
                val href = anchor.attr("href").trim()
                val titleAttr = anchor.attr("title").trim()
                val rawName = titleAttr.ifBlank {
                    extractUsernameFromHref(href) ?: anchor.text().trim()
                }
                val username = WikiUserIdentity.normalizeUsername(rawName)
                if (username.isBlank()) continue

                val imgSrc = anchor.selectFirst("img")?.attr("src")?.trim().orEmpty()
                val resolvedAvatar = ThbWikiSiteConfig.resolveSiteUrl(imgSrc)
                    ?: ThbWikiSiteConfig.avatarUrl(0)
                val userId = AVATAR_UID_REGEX.find(resolvedAvatar)
                    ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

                items.add(
                    UserSocialRelationItem(
                        username = username,
                        avatarUrl = resolvedAvatar,
                        userId = userId
                    )
                )
            }
            return items
        }

        /**
         * Extracts `<b>Label</b>` + `<p>...</p>` fields from a `.profile-info-container`.
         * Also splits embedded user-authored subheadings like `<p><b>现在居住的地方</b></p><p>妖怪之山</p>`
         * into clean separate fields so personal/interest cards remain crisp and legible.
         */
        private fun extractProfileFieldsFromContainer(container: Element): List<UserProfileInfoField> {
            val out = mutableListOf<UserProfileInfoField>()
            for (row in container.children()) {
                if (row.tagName().lowercase() != "div") continue
                val cloned = row.clone()
                val firstBold = cloned.selectFirst("> b") ?: cloned.selectFirst("b") ?: continue
                val primaryLabel = normalizeInlineSpace(firstBold.text())
                if (primaryLabel.isBlank()) continue
                firstBold.remove()

                val paragraphs = cloned.select("> p")
                if (paragraphs.isEmpty()) {
                    val value = normalizeMultilineValue(cloned.text())
                    if (value.isNotBlank()) {
                        val (extUrl, wikiTarget) = extractPrimaryLink(cloned)
                        out.add(
                            UserProfileInfoField(
                                label = primaryLabel,
                                value = value,
                                linkUrl = extUrl,
                                wikiTarget = wikiTarget
                            )
                        )
                    }
                    continue
                }

                // Group paragraphs by optional standalone bold sub-headings (`<p><b>SubLabel</b></p>`)
                var activeLabel = primaryLabel
                val activeParagraphs = mutableListOf<Element>()

                fun flushActiveGroup() {
                    if (activeParagraphs.isEmpty()) return
                    val value = activeParagraphs
                        .map { normalizeInlineSpace(it.text()) }
                        .filter { it.isNotBlank() }
                        .joinToString("\n")
                    if (value.isNotBlank()) {
                        var extUrl: String? = null
                        var wikiTarget: String? = null
                        for (p in activeParagraphs) {
                            val (e, w) = extractPrimaryLink(p)
                            if (extUrl == null && e != null) extUrl = e
                            if (wikiTarget == null && w != null) wikiTarget = w
                        }
                        out.add(
                            UserProfileInfoField(
                                label = activeLabel,
                                value = value,
                                linkUrl = extUrl,
                                wikiTarget = wikiTarget
                            )
                        )
                    }
                    activeParagraphs.clear()
                }

                for (p in paragraphs) {
                    val boldOnly = p.children().size == 1 &&
                        p.child(0).tagName().equals("b", ignoreCase = true) &&
                        p.ownText().isBlank()
                    val subLabel = if (boldOnly) normalizeInlineSpace(p.child(0).text()) else ""
                    if (boldOnly && subLabel.isNotBlank() && subLabel.length <= 20 && activeParagraphs.isNotEmpty()) {
                        flushActiveGroup()
                        activeLabel = subLabel
                    } else {
                        activeParagraphs.add(p)
                    }
                }
                flushActiveGroup()
            }
            return out
        }

        private fun extractPrimaryLink(el: Element): Pair<String?, String?> {
            val anchor = el.selectFirst("a[href]") ?: return null to null
            val href = anchor.attr("href").trim()
            if (href.isBlank()) return null to null
            if (anchor.hasClass("external")) {
                return ThbWikiSiteConfig.resolveSiteUrl(href) to null
            }
            val internalPath = ThbWikiSiteConfig.extractInternalWikiHref(href)
            if (internalPath != null) {
                val title = anchor.attr("title").trim().takeIf { it.isNotBlank() }
                    ?: internalPath.removePrefix("/").substringBefore("?").substringBefore("#")
                        .let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
                        .replace('_', ' ')
                        .trim()
                if (title.isNotBlank()) return null to title
            }
            return ThbWikiSiteConfig.resolveSiteUrl(href) to null
        }

        private fun parseRecentActivitiesContainer(container: Element): List<UserSocialActivityItem> {
            val items = mutableListOf<UserSocialActivityItem>()
            for (row in container.select("> .activity-item, > .activity-item-bottom")) {
                val imgSrc = row.selectFirst("img")?.attr("src")?.lowercase().orEmpty()
                val kind = when {
                    imgSrc.contains("addedfriend") -> UserSocialActivityKind.FRIEND
                    imgSrc.contains("addedfoe") -> UserSocialActivityKind.FOE
                    imgSrc.contains("package") || imgSrc.contains("gift") -> UserSocialActivityKind.GIFT
                    imgSrc.contains("edit") -> UserSocialActivityKind.EDIT
                    imgSrc.contains("comment") -> UserSocialActivityKind.COMMENT
                    else -> UserSocialActivityKind.OTHER
                }

                val rawTime = normalizeInlineSpace(row.selectFirst(".item-small")?.text().orEmpty())
                val relativeTime = RELATIVE_TIME_SPACE_REGEX.replace(rawTime) { m ->
                    "${m.groupValues[1]} ${m.groupValues[2]}前"
                }

                val detailText = row.selectFirst(".item")
                    ?.text()
                    ?.let(::normalizeInlineSpace)
                    ?.takeIf { it.isNotBlank() }

                val userAnchor = row.select("a[href]").firstOrNull { a ->
                    extractUsernameFromHref(a.attr("href")) != null
                }
                val targetUsername = userAnchor?.let { a ->
                    extractUsernameFromHref(a.attr("href")) ?: WikiUserIdentity.normalizeUsername(a.text())
                }

                val cloned = row.clone()
                cloned.select(".item-small, .item, img").remove()
                val rawSummary = normalizeInlineSpace(cloned.text())
                if (rawSummary.isBlank()) continue

                val summary = polishActivitySummary(
                    rawSummary = rawSummary,
                    kind = kind,
                    targetUsername = targetUsername
                )

                items.add(
                    UserSocialActivityItem(
                        kind = kind,
                        summary = summary,
                        targetUsername = targetUsername,
                        relativeTime = relativeTime,
                        detailText = detailText
                    )
                )
            }
            return items
        }

        private fun polishActivitySummary(
            rawSummary: String,
            kind: UserSocialActivityKind,
            targetUsername: String?
        ): String {
            if (!targetUsername.isNullOrBlank()) {
                when {
                    rawSummary.startsWith("结成朋友关系与") -> return "与 $targetUsername 结成好友"
                    rawSummary.startsWith("宣告对手关系与") -> return "将 $targetUsername 设为对手"
                    rawSummary.startsWith("收到礼物从") -> return "收到来自 $targetUsername 的礼物"
                }
            }
            return when (kind) {
                UserSocialActivityKind.FRIEND,
                UserSocialActivityKind.FOE,
                UserSocialActivityKind.GIFT,
                UserSocialActivityKind.EDIT,
                UserSocialActivityKind.COMMENT,
                UserSocialActivityKind.OTHER -> rawSummary
            }
        }

        private fun extractUsernameFromHref(href: String): String? {
            if (href.isBlank()) return null
            val internal = ThbWikiSiteConfig.extractInternalWikiHref(href) ?: return null
            val path = internal.removePrefix("/").substringBefore("?").substringBefore("#")
            val decoded = runCatching { URLDecoder.decode(path, "UTF-8") }.getOrDefault(path)
            return WikiUserIdentity.extractDirectUserPageName(decoded)
        }

        /**
         * Pure JVM-testable parser for MediaWiki `action=compare` `compare.body` HTML table rows.
         * Converts side-by-side diff rows (`td.diff-lineno`, `td.diff-context`, `td.diff-deletedline`,
         * `td.diff-addedline`, and inline `<del>`/`<ins>` tags) into unified mobile-friendly hunks.
         */
        fun parseCompareDiffBody(bodyHtml: String): List<RevisionDiffHunk> {
            if (bodyHtml.isBlank()) return emptyList()
            // Wrap raw `<tr>` rows inside `<table><tbody>` so Jsoup preserves table structure!
            val doc = Jsoup.parse("<table><tbody>$bodyHtml</tbody></table>")
            val rows = doc.select("tbody > tr")
            if (rows.isEmpty()) return emptyList()

            val hunks = mutableListOf<RevisionDiffHunk>()
            var currentHeader = ""
            var currentOldLabel = ""
            var currentNewLabel = ""
            var currentLines = mutableListOf<RevisionDiffLine>()
            val pendingDeleted = mutableListOf<RevisionDiffLine>()
            val pendingAdded = mutableListOf<RevisionDiffLine>()

            fun flushPendingChanges() {
                if (pendingDeleted.isNotEmpty()) {
                    currentLines.addAll(pendingDeleted)
                    pendingDeleted.clear()
                }
                if (pendingAdded.isNotEmpty()) {
                    currentLines.addAll(pendingAdded)
                    pendingAdded.clear()
                }
            }

            fun flushCurrentHunk() {
                flushPendingChanges()
                if (currentLines.isNotEmpty()) {
                    hunks.add(
                        RevisionDiffHunk(
                            header = currentHeader.ifBlank { "修订片段" },
                            oldLineLabel = currentOldLabel,
                            newLineLabel = currentNewLabel,
                            lines = currentLines.toList()
                        )
                    )
                    currentLines = mutableListOf()
                }
            }

            for (tr in rows) {
                val linenoCells = tr.select("> td.diff-lineno")
                if (linenoCells.isNotEmpty()) {
                    flushCurrentHunk()
                    currentOldLabel = cleanLineNoLabel(linenoCells.getOrNull(0)?.text().orEmpty())
                    currentNewLabel = cleanLineNoLabel(linenoCells.getOrNull(1)?.text().orEmpty())
                    currentHeader = when {
                        currentOldLabel.isNotBlank() && currentNewLabel.isNotBlank() && currentOldLabel == currentNewLabel ->
                            currentNewLabel
                        currentOldLabel.isNotBlank() && currentNewLabel.isNotBlank() ->
                            "$currentOldLabel → $currentNewLabel"
                        currentNewLabel.isNotBlank() -> currentNewLabel
                        currentOldLabel.isNotBlank() -> currentOldLabel
                        else -> "修订片段"
                    }
                    continue
                }

                val deletedCell = tr.selectFirst("> td.diff-deletedline")
                val addedCell = tr.selectFirst("> td.diff-addedline")
                val contextCells = tr.select("> td.diff-context")

                if (deletedCell != null || addedCell != null) {
                    if (deletedCell != null) {
                        val spans = extractDiffCellSpans(deletedCell, highlightTag = "del")
                        pendingDeleted.add(
                            RevisionDiffLine(kind = RevisionDiffLineKind.DELETED, spans = spans)
                        )
                    }
                    if (addedCell != null) {
                        val spans = extractDiffCellSpans(addedCell, highlightTag = "ins")
                        pendingAdded.add(
                            RevisionDiffLine(kind = RevisionDiffLineKind.ADDED, spans = spans)
                        )
                    }
                } else if (contextCells.isNotEmpty()) {
                    flushPendingChanges()
                    val bestContext = contextCells.firstOrNull { it.text().isNotEmpty() } ?: contextCells.first()
                    val spans = extractDiffCellSpans(bestContext, highlightTag = null)
                    currentLines.add(
                        RevisionDiffLine(kind = RevisionDiffLineKind.CONTEXT, spans = spans)
                    )
                }
            }

            flushCurrentHunk()
            return hunks
        }

        /**
         * Pure JVM-testable converter turning two raw Wikitext strings into unified [RevisionDiffData]
         * using [WikitextLineDiff].
         */
        fun buildDiffDataFromWikitext(
            title: String,
            oldRevId: Long,
            newRevId: Long,
            user: String = "",
            timestampIso: String = "",
            comment: String = "",
            fromSize: Int? = null,
            toSize: Int? = null,
            sizeDiff: Int? = null,
            oldText: String,
            newText: String
        ): RevisionDiffData {
            val computed = WikitextLineDiff.compute(
                original = oldText,
                modified = newText,
                contextLines = 2
            )
            val hunks = computed.hunks.map { hunk ->
                val oldLabel = "第 ${hunk.oldStart} 行"
                val newLabel = "第 ${hunk.newStart} 行"
                val header = if (oldLabel == newLabel) newLabel else "$oldLabel → $newLabel"
                RevisionDiffHunk(
                    header = header,
                    oldLineLabel = oldLabel,
                    newLineLabel = newLabel,
                    lines = hunk.lines.map { dl ->
                        val kind = when (dl.type) {
                            DiffLineType.ADDED -> RevisionDiffLineKind.ADDED
                            DiffLineType.REMOVED -> RevisionDiffLineKind.DELETED
                            DiffLineType.CONTEXT -> RevisionDiffLineKind.CONTEXT
                        }
                        RevisionDiffLine(
                            kind = kind,
                            spans = listOf(RevisionDiffInlineSpan(text = dl.text, isEmphasized = false))
                        )
                    }
                )
            }
            return RevisionDiffData(
                title = title,
                revId = newRevId,
                parentId = oldRevId,
                user = user,
                timestampIso = timestampIso,
                comment = comment,
                fromSize = fromSize,
                toSize = toSize,
                sizeDiff = sizeDiff,
                isNewPage = oldRevId <= 0L,
                isEmptyDiff = hunks.isEmpty(),
                hunks = hunks,
                addedLineCount = computed.addedCount,
                deletedLineCount = computed.removedCount
            )
        }

        private fun cleanLineNoLabel(raw: String): String =
            normalizeInlineSpace(raw).trimEnd('：', ':').trim()

        private fun extractDiffCellSpans(
            cell: Element,
            highlightTag: String?
        ): List<RevisionDiffInlineSpan> {
            val container = cell.selectFirst("> div") ?: cell
            val rawSpans = mutableListOf<RevisionDiffInlineSpan>()

            // Detect whether the cell contains plain text alongside `<del>`/`<ins>` so whole-line
            // `<ins class="diffchange">...</ins>` renders with a calm uniform tint while inline
            // edits (`diffchange-inline` or mixed text) highlight the exact modified characters.
            val hasOuterPlainText = container.childNodes().any { node ->
                node is TextNode && node.wholeText.isNotEmpty()
            }

            fun visit(node: Node, emphasized: Boolean) {
                when (node) {
                    is TextNode -> {
                        val text = node.wholeText.replace('\u00A0', ' ')
                        if (text.isNotEmpty()) {
                            rawSpans.add(RevisionDiffInlineSpan(text = text, isEmphasized = emphasized))
                        }
                    }
                    is Element -> {
                        val tag = node.tagName().lowercase()
                        if (tag == "br") return
                        val nextEmphasized = emphasized || (
                            highlightTag != null &&
                                tag == highlightTag &&
                                (node.hasClass("diffchange-inline") || hasOuterPlainText)
                            )
                        for (child in node.childNodes()) {
                            visit(child, nextEmphasized)
                        }
                    }
                }
            }

            for (child in container.childNodes()) {
                visit(child, emphasized = false)
            }

            if (rawSpans.isEmpty()) {
                return listOf(RevisionDiffInlineSpan(text = "", isEmphasized = false))
            }

            // Coalesce adjacent spans sharing the same emphasis flag
            val merged = mutableListOf<RevisionDiffInlineSpan>()
            for (span in rawSpans) {
                val last = merged.lastOrNull()
                if (last != null && last.isEmphasized == span.isEmphasized) {
                    merged[merged.lastIndex] = last.copy(text = last.text + span.text)
                } else {
                    merged.add(span)
                }
            }
            return merged
        }

        private fun normalizeInlineSpace(raw: String): String =
            MULTI_SPACE_REGEX.replace(raw.replace('\r', ' ').replace('\n', ' '), " ").trim()

        private fun normalizeMultilineValue(raw: String): String =
            raw.replace("\r\n", "\n")
                .replace('\r', '\n')
                .lines()
                .map { MULTI_SPACE_REGEX.replace(it, " ").trim() }
                .filter { it.isNotBlank() }
                .joinToString("\n")
    }
}
