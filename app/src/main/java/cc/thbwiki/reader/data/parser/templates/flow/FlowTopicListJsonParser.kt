package cc.thbwiki.reader.data.parser.templates.flow

import cc.thbwiki.reader.data.model.FlowModerationState
import cc.thbwiki.reader.data.model.FlowPostItem
import cc.thbwiki.reader.data.model.FlowTopicItem
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup

data class FlowTopicPageResult(
    val topics: List<FlowTopicItem>,
    val nextOffset: String?,
    val nextOffsetId: String?,
    val hasMore: Boolean
)

data class FlowAuthorBadge(
    val avatarUrl: String?,
    val achievementTitle: String?,
    val achievementDesc: String?
)

/**
 * Parses MediaWiki `action=flow&submodule=view-topiclist&vtlformat=html` JSON responses into
 * native [FlowTopicItem] trees + next-page pagination cursors for streaming Flow board loading.
 */
object FlowTopicListJsonParser {

    private const val MAX_REPLY_DEPTH = 12
    private val IPV4_REGEX = Regex("^\\d{1,3}(?:\\.\\d{1,3}){3}$")
    private val IPV6_REGEX = Regex("^[0-9a-fA-F:]{4,}$")

    fun parse(root: JsonObject): FlowTopicPageResult {
        val topiclist = root["flow"]?.jsonObject
            ?.get("view-topiclist")?.jsonObject
            ?.get("result")?.jsonObject
            ?.get("topiclist")?.jsonObject
            ?: return FlowTopicPageResult(emptyList(), null, null, hasMore = false)

        val roots = topiclist["roots"]?.jsonArray
            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotBlank) }
            .orEmpty()
        val postsMap = topiclist["posts"]?.jsonObject ?: JsonObject(emptyMap())
        val revisionsMap = topiclist["revisions"]?.jsonObject ?: JsonObject(emptyMap())

        val topics = mutableListOf<FlowTopicItem>()
        for (rootId in roots) {
            val revId = latestRevId(postsMap[rootId]) ?: continue
            val rev = revisionsMap[revId]?.jsonObject ?: continue

            val rawTitle = rev["content"]?.jsonObject
                ?.get("content")?.jsonPrimitive?.contentOrNull
                ?.let { Jsoup.parse(it).text().replace(Regex("\\s+"), " ").trim() }
                .orEmpty()

            val moderateState = rev["moderateState"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
            val state = when {
                moderateState.contains("delete") || moderateState.contains("suppress") -> FlowModerationState.DELETED
                moderateState.contains("hide") -> FlowModerationState.HIDDEN
                moderateState.contains("lock") -> FlowModerationState.LOCKED_RESOLVED
                else -> FlowModerationState.OPEN
            }
            val rawModerationNotice = rev["moderateReason"]?.jsonObject
                ?.get("content")?.jsonPrimitive?.contentOrNull
                ?.let { Jsoup.parse(it).text().trim().ifBlank { null } }
            val moderationNotice = rawModerationNotice?.takeUnless { notice ->
                state == FlowModerationState.LOCKED_RESOLVED && isRedundantResolvedNotice(notice)
            }

            val linksObj = rev["links"]?.jsonObject
            val topicUrl = linksObj?.get("topic")?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            val historyUrl = linksObj?.get("topic-history")?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
                ?.let(::normalizeWikiUrl)
            val topicPageTarget = extractTopicTarget(topicUrl, rootId)

            val summaryHtml = rev["summary"]?.jsonObject
                ?.get("revision")?.jsonObject
                ?.get("content")?.jsonObject
                ?.get("content")?.jsonPrimitive?.contentOrNull
                .orEmpty()
            val summaryBlocks = parseHtmlFragmentBlocks(summaryHtml)

            val visited = HashSet<String>()
            val replyIds = rev["replies"]?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotBlank) }
                .orEmpty()
            val posts = replyIds.mapNotNull { childId ->
                parsePostTree(
                    postId = childId,
                    postsMap = postsMap,
                    revisionsMap = revisionsMap,
                    depth = 0,
                    visited = visited
                )
            }

            val updatedRaw = rev["last_updated"]?.jsonPrimitive?.contentOrNull
                ?: rev["timestamp"]?.jsonPrimitive?.contentOrNull
                ?: ""
            val updatedFormatted = formatFlowTimestamp(updatedRaw)

            val replyCount = maxOf(
                rev["reply_count"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                countPostsRecursively(posts)
            )

            topics += FlowTopicItem(
                topicId = rootId,
                title = rawTitle.ifBlank { "无标题话题" },
                topicPageTarget = topicPageTarget,
                historyUrl = historyUrl,
                replyCount = replyCount,
                updatedTimestamp = updatedFormatted,
                moderationState = state,
                moderationNotice = moderationNotice,
                summaryBlocks = summaryBlocks,
                posts = posts
            )
        }

        val fwdUrl = topiclist["links"]?.jsonObject
            ?.get("pagination")?.jsonObject
            ?.get("fwd")?.jsonObject
            ?.get("url")?.jsonPrimitive?.contentOrNull
        val nextOffset = extractQueryParam(fwdUrl, "topiclist_offset")
        val nextOffsetId = extractQueryParam(fwdUrl, "topiclist_offset-id")
        val hasMore = !fwdUrl.isNullOrBlank() && (nextOffset != null || nextOffsetId != null) && topics.isNotEmpty()

        return FlowTopicPageResult(
            topics = topics,
            nextOffset = nextOffset,
            nextOffsetId = nextOffsetId,
            hasMore = hasMore
        )
    }

    private fun parsePostTree(
        postId: String,
        postsMap: JsonObject,
        revisionsMap: JsonObject,
        depth: Int,
        visited: MutableSet<String>
    ): FlowPostItem? {
        if (depth > MAX_REPLY_DEPTH || !visited.add(postId)) return null
        val revId = latestRevId(postsMap[postId]) ?: return null
        val rev = revisionsMap[revId]?.jsonObject ?: return null

        val authorObj = rev["author"]?.jsonObject
        val authorName = authorObj?.get("name")?.jsonPrimitive?.contentOrNull?.trim()
            ?.ifBlank { "匿名用户" } ?: "匿名用户"
        val isAnonymous = authorName == "匿名用户" ||
            IPV4_REGEX.matches(authorName) ||
            (authorName.contains(':') && IPV6_REGEX.matches(authorName))

        val isModerated = rev["isModerated"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true) ||
            !rev["moderateState"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()
        val moderationNote = rev["moderateReason"]?.jsonObject
            ?.get("content")?.jsonPrimitive?.contentOrNull
            ?.let { Jsoup.parse(it).text().trim().ifBlank { null } }

        val contentHtml = rev["content"]?.jsonObject
            ?.get("content")?.jsonPrimitive?.contentOrNull
            .orEmpty()
        val bodyBlocks = if (contentHtml.isNotBlank()) parseHtmlFragmentBlocks(contentHtml) else emptyList()

        val timestamp = formatFlowTimestamp(rev["timestamp"]?.jsonPrimitive?.contentOrNull.orEmpty())
        val permalink = rev["links"]?.jsonObject
            ?.get("post")?.jsonObject
            ?.get("url")?.jsonPrimitive?.contentOrNull
            ?.let(::normalizeWikiUrl)

        val childReplyIds = rev["replies"]?.jsonArray
            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotBlank) }
            .orEmpty()
        val replies = childReplyIds.mapNotNull { childId ->
            parsePostTree(
                postId = childId,
                postsMap = postsMap,
                revisionsMap = revisionsMap,
                depth = depth + 1,
                visited = visited
            )
        }

        return FlowPostItem(
            postId = postId,
            authorName = authorName,
            authorTargetPage = if (isAnonymous) null else "用户:$authorName",
            authorAvatarUrl = null,
            authorAchievementTitle = null,
            authorAchievementDesc = null,
            isAnonymous = isAnonymous,
            timestamp = timestamp,
            permalinkUrl = permalink,
            isModerated = isModerated,
            moderationNote = moderationNote,
            bodyBlocks = bodyBlocks,
            replies = replies
        )
    }

    private fun parseHtmlFragmentBlocks(html: String): List<WikiBlock> {
        if (html.isBlank()) return emptyList()
        val cleaned = Jsoup.parseBodyFragment(html).apply {
            body().select("img.useravatar, script, style").remove()
        }.body().html()
        if (cleaned.isBlank()) return emptyList()
        val parsed = WikiHtmlParser.parseSync("<div class=\"mw-parser-output\">$cleaned</div>")
        return parsed.blocks
    }

    private fun latestRevId(el: JsonElement?): String? {
        val arr = el as? JsonArray ?: return el?.jsonPrimitive?.contentOrNull
        return arr.lastOrNull()?.jsonPrimitive?.contentOrNull
            ?: arr.firstOrNull()?.jsonPrimitive?.contentOrNull
    }

    private fun extractTopicTarget(url: String?, rootId: String): String {
        if (!url.isNullOrBlank()) {
            val cleaned = url.substringBefore('#').substringBefore('?')
            val idx = cleaned.indexOf("Topic:", ignoreCase = true)
            if (idx >= 0) {
                val target = cleaned.substring(idx).trim()
                if (target.isNotBlank()) return target
            }
        }
        return "Topic:${rootId.replaceFirstChar { it.uppercaseChar() }}"
    }

    private fun normalizeWikiUrl(raw: String): String {
        val t = raw.trim()
        return when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            t.startsWith("//") -> "https:$t"
            t.startsWith("/") -> "https://thwiki.cc$t"
            else -> "https://thwiki.cc/$t"
        }
    }

    private fun formatFlowTimestamp(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val digits = trimmed.filter(Char::isDigit)

        // 1) 13-digit Unix epoch milliseconds (e.g. Flow `last_updated`: "1772252983000")
        if (digits.length == 13) {
            val millis = digits.toLongOrNull()
            if (millis != null && millis in 1_000_000_000_000L..4_500_000_000_000L) {
                return formatEpochMillisCst(millis, fallback = trimmed)
            }
        }

        // 2) 10-digit Unix epoch seconds (e.g. "1772252983")
        if (digits.length == 10) {
            val sec = digits.toLongOrNull()
            if (sec != null && sec in 1_000_000_000L..4_500_000_000L) {
                return formatEpochMillisCst(sec * 1000L, fallback = trimmed)
            }
        }

        // 3) 14-digit MediaWiki UTC timestamp (e.g. "20260228042943" or ISO "2026-02-28T04:29:43Z")
        if (digits.length == 14) {
            val year = digits.substring(0, 4).toIntOrNull()
            val month = digits.substring(4, 6).toIntOrNull()
            val day = digits.substring(6, 8).toIntOrNull()
            val hour = digits.substring(8, 10).toIntOrNull()
            val minute = digits.substring(10, 12).toIntOrNull()
            val second = digits.substring(12, 14).toIntOrNull()
            if (year != null && year in 1990..2100 &&
                month != null && month in 1..12 &&
                day != null && day in 1..31 &&
                hour != null && hour in 0..23 &&
                minute != null && minute in 0..59 &&
                second != null && second in 0..59
            ) {
                return runCatching {
                    val parser = java.text.SimpleDateFormat("yyyyMMddHHmmss", java.util.Locale.US).apply {
                        timeZone = java.util.TimeZone.getTimeZone("UTC")
                        isLenient = false
                    }
                    val date = parser.parse(digits) ?: return@runCatching trimmed
                    formatEpochMillisCst(date.time, fallback = trimmed)
                }.getOrDefault("${year}年${month}月${day}日 ${digits.substring(8, 10)}:${digits.substring(10, 12)}")
            }
        }

        return trimmed
    }

    private fun formatEpochMillisCst(millis: Long, fallback: String): String {
        return runCatching {
            val sdf = java.text.SimpleDateFormat("yyyy年M月d日 (E) HH:mm", java.util.Locale.CHINA).apply {
                timeZone = java.util.TimeZone.getTimeZone("Asia/Shanghai")
            }
            sdf.format(java.util.Date(millis))
                .replace("(周", "(")
                .replace("(星期", "(")
        }.getOrDefault(fallback)
    }

    private fun extractQueryParam(url: String?, key: String): String? {
        if (url.isNullOrBlank()) return null
        val query = url.substringAfter('?', "").substringBefore('#')
        if (query.isBlank()) return null
        for (pair in query.split('&')) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            if (pair.substring(0, idx) == key) {
                val rawVal = pair.substring(idx + 1)
                return runCatching { java.net.URLDecoder.decode(rawVal, "UTF-8") }
                    .getOrDefault(rawVal)
                    .trim()
                    .ifBlank { null }
            }
        }
        return null
    }

    private fun isRedundantResolvedNotice(notice: String): Boolean {
        val norm = notice.trim().lowercase()
        return norm == "标记为已解决" ||
            norm == "已解决" ||
            norm == "已解决。" ||
            norm == "resolved" ||
            norm == "marked as resolved" ||
            norm == "mark as resolved"
    }

    /**
     * Collects distinct non-anonymous author names across a list of Flow topics (including nested replies).
     */
    fun collectNonAnonymousAuthors(topics: List<FlowTopicItem>): List<String> {
        val out = LinkedHashSet<String>()
        fun visit(posts: List<FlowPostItem>) {
            for (post in posts) {
                if (!post.isAnonymous && post.authorName.isNotBlank()) {
                    out += post.authorName
                }
                if (post.replies.isNotEmpty()) visit(post.replies)
            }
        }
        for (topic in topics) visit(topic.posts)
        return out.toList()
    }

    /**
     * Parses HTML returned by `action=parse&contentmodel=wikitext` on
     * `<span data-u="0">[[用户:Name0]]</span> ...` into per-author avatar URL and achievement badge metadata.
     */
    fun parseAuthorBadgesHtml(
        html: String,
        orderedUsernames: List<String>
    ): Map<String, FlowAuthorBadge> {
        if (html.isBlank() || orderedUsernames.isEmpty()) return emptyMap()
        val doc = Jsoup.parseBodyFragment(html)
        val result = LinkedHashMap<String, FlowAuthorBadge>(orderedUsernames.size)
        for (span in doc.select("span[id^=flow-u-]")) {
            val idx = span.id().removePrefix("flow-u-").trim().toIntOrNull() ?: continue
            val username = orderedUsernames.getOrNull(idx) ?: continue
            val avatarSrc = span.selectFirst("img.useravatar")?.attr("src")?.trim()
                ?.takeIf(String::isNotBlank)
                ?.let(::normalizeWikiUrl)
            val achievEl = span.selectFirst("a.achievtitle, span.achievtitle, .user-achieve-title")
            val achievTitle = achievEl?.text()?.trim()?.ifBlank { null }
            val achievDesc = achievEl?.attr("title")?.trim()?.let { rawTitle ->
                Jsoup.parseBodyFragment(rawTitle).text().replace(Regex("\\s+"), " ").trim().ifBlank { null }
            }
            result[username] = FlowAuthorBadge(
                avatarUrl = avatarSrc,
                achievementTitle = achievTitle,
                achievementDesc = achievDesc
            )
        }
        return result
    }

    /**
     * Applies resolved [FlowAuthorBadge] metadata to all matching posts in [topics].
     */
    fun enrichTopicsWithAuthorBadges(
        topics: List<FlowTopicItem>,
        badges: Map<String, FlowAuthorBadge>
    ): List<FlowTopicItem> {
        if (badges.isEmpty() || topics.isEmpty()) return topics
        fun enrichPost(post: FlowPostItem): FlowPostItem {
            val badge = if (!post.isAnonymous) badges[post.authorName] else null
            val enrichedReplies = if (post.replies.isEmpty()) {
                post.replies
            } else {
                post.replies.map(::enrichPost)
            }
            return if (badge != null) {
                post.copy(
                    authorAvatarUrl = post.authorAvatarUrl ?: badge.avatarUrl,
                    authorAchievementTitle = post.authorAchievementTitle ?: badge.achievementTitle,
                    authorAchievementDesc = post.authorAchievementDesc ?: badge.achievementDesc,
                    replies = enrichedReplies
                )
            } else if (enrichedReplies !== post.replies) {
                post.copy(replies = enrichedReplies)
            } else {
                post
            }
        }
        return topics.map { topic ->
            topic.copy(posts = topic.posts.map(::enrichPost))
        }
    }

    private fun countPostsRecursively(posts: List<FlowPostItem>): Int {
        var total = 0
        for (p in posts) {
            total += 1 + countPostsRecursively(p.replies)
        }
        return total
    }
}
