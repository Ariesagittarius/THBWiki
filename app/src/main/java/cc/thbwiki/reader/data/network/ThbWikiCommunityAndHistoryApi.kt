package cc.thbwiki.reader.data.network

import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.SitewideFlowThreadComment
import cc.thbwiki.reader.data.model.SitewideFlowThreadPage
import cc.thbwiki.reader.data.model.PageRevisionItem
import cc.thbwiki.reader.data.model.PageRevisionsPage
import cc.thbwiki.reader.data.model.RecentChangeEntry
import cc.thbwiki.reader.data.model.RecentChangeItem
import cc.thbwiki.reader.data.model.RecentChangesFilter
import cc.thbwiki.reader.data.model.RecentChangesPage
import cc.thbwiki.reader.data.model.UserContributionItem
import cc.thbwiki.reader.data.model.UserContributionsPage
import cc.thbwiki.reader.data.model.WikiMemberDirectoryPage
import cc.thbwiki.reader.data.model.WikiMemberItem
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.model.WikiSiteUserStats
import cc.thbwiki.reader.data.model.WikiUserAccountKind
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.model.WikiUserInfo
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.IOException

/**
 * Cohesive MediaWiki community & history API covering recent changes, page revision history,
 * FlowThread comments, StructuredDiscussions (Flow) boards, user metadata/contributions,
 * member directory, and site statistics.
 */
internal class ThbWikiCommunityAndHistoryApi(
    private val transport: ThbWikiApiTransport
) {
    suspend fun fetchRecentChanges(limit: Int = 18): List<RecentChangeItem> {
        val root = transport.getJson(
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

        val root = transport.getJson(params = params, bypassCache = bypassCache)
        val err = root["error"]?.jsonObject
        if (err != null) {
            val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
            throw MediaWikiApiException(code = code.ifBlank { "api_error" }, info = info)
        }
        return parseRecentChangesPageJson(root)
    }

    fun parseRecentChangesPageJson(root: JsonObject): RecentChangesPage {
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
        val root = transport.getJson(params = params, bypassCache = bypassCache)
        val err = root["error"]?.jsonObject
        if (err != null) {
            val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
            throw MediaWikiApiException(code = code.ifBlank { "api_error" }, info = info)
        }
        return parsePageRevisionsPageJson(root, fallbackTitle = cleanTitle)
    }

    fun parsePageRevisionsPageJson(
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
        val root = transport.getJson(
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

    suspend fun fetchFlowThreadComments(
        pageId: Int,
        offset: Int = 0,
        limit: Int = 30,
        bypassCache: Boolean = false
    ): Pair<List<FlowThreadComment>, List<FlowThreadComment>> {
        if (pageId <= 0) return emptyList<FlowThreadComment>() to emptyList()
        return runCatching {
            val root = transport.getJson(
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
     * Fetches the real-time sitewide FlowThread comment stream
     * (`action=flowthread&type=listall&limit=...&offset=...&formatversion=2`).
     */
    suspend fun fetchSitewideFlowThreadComments(
        limit: Int = 20,
        offset: Int = 0,
        bypassCache: Boolean = true
    ): SitewideFlowThreadPage {
        val safeLimit = limit.coerceIn(1, 50)
        val safeOffset = offset.coerceAtLeast(0)
        val root = transport.getJson(
            params = mapOf(
                "action" to "flowthread",
                "type" to "listall",
                "limit" to safeLimit.toString(),
                "offset" to safeOffset.toString(),
                "formatversion" to "2"
            ),
            bypassCache = bypassCache
        )
        return parseSitewideFlowThreadPage(root, offset = safeOffset)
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
        val params = ThbWikiApiTransport.buildFlowThreadPostParams(
            pageId = pageId,
            content = content,
            parentPostId = parentPostId,
            useWikitext = useWikitext
        )
        val root = transport.postFormJson(params)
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
        val root = transport.postFormJson(params)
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
        val root = transport.postFormJson(params)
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
        val root = transport.getJson(params = params, bypassCache = true)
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
        val root = transport.getJson(
            params = linkedMapOf(
                "action" to "parse",
                "uselang" to ThbWikiApiTransport.DEFAULT_API_USELANG,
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
            val cleanText = cleanFlowThreadText(obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty())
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

    companion object {
        internal fun cleanFlowThreadText(rawText: String): String = rawText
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

        internal fun parseSitewideFlowThreadPage(root: JsonObject, offset: Int): SitewideFlowThreadPage {
            val ft = root["flowthread"]?.jsonObject
                ?: return SitewideFlowThreadPage(posts = emptyList(), hasMore = false, nextOffset = offset)
            val hasMore = ft["more"]?.jsonPrimitive?.booleanOrNull == true
            val arr = ft["posts"] as? JsonArray ?: return SitewideFlowThreadPage(
                posts = emptyList(),
                hasMore = hasMore,
                nextOffset = offset
            )
            val rawCount = arr.size
            val posts = arr.mapNotNull { item ->
                val obj = item as? JsonObject ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val cleanText = cleanFlowThreadText(obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty())
                if (cleanText.isBlank()) return@mapNotNull null
                SitewideFlowThreadComment(
                    id = id,
                    userId = obj["userid"]?.jsonPrimitive?.intOrNull ?: 0,
                    username = obj["username"]?.jsonPrimitive?.contentOrNull?.ifBlank { "匿名访客" } ?: "匿名访客",
                    text = cleanText,
                    timestamp = obj["timestamp"]?.jsonPrimitive?.longOrNull ?: 0L,
                    parentId = obj["parentid"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    likeCount = obj["like"]?.jsonPrimitive?.intOrNull ?: 0,
                    pageId = obj["pageid"]?.jsonPrimitive?.intOrNull ?: 0,
                    pageTitle = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                )
            }
            return SitewideFlowThreadPage(
                posts = posts,
                hasMore = hasMore && rawCount > 0,
                nextOffset = offset + rawCount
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
        val root = transport.getJson(
            mapOf(
                "action" to "query",
                "list" to "users",
                "ususers" to normalized,
                "usprop" to "editcount|registration|groups|gender"
            )
        )
        return parseUserInfoJson(root, requestedUsername = normalized)
    }

    fun parseUserInfoJson(root: JsonObject, requestedUsername: String): WikiUserInfo {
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
        val root = transport.getJson(params)
        val err = root["error"]?.jsonObject
        if (err != null) {
            val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
            throw MediaWikiApiException(code = code.ifBlank { "api_error" }, info = info)
        }
        return parseUserContributionsJson(root)
    }

    fun parseUserContributionsJson(root: JsonObject): UserContributionsPage {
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

        val root = transport.getJson(params)
        val err = root["error"]?.jsonObject
        if (err != null) {
            val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
            throw MediaWikiApiException(code = code.ifBlank { "api_error" }, info = info)
        }
        return parseAllUsersJson(root)
    }

    fun parseAllUsersJson(root: JsonObject): WikiMemberDirectoryPage {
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
        val root = transport.getJson(
            mapOf(
                "action" to "query",
                "meta" to "siteinfo",
                "siprop" to "statistics"
            )
        )
        return parseSiteUserStatsJson(root)
    }

    fun parseSiteUserStatsJson(root: JsonObject): WikiSiteUserStats {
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
