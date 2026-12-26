package cc.thbwiki.reader.data.parser.templates.flow

import cc.thbwiki.reader.data.model.FlowModerationState
import cc.thbwiki.reader.data.model.FlowPostItem
import cc.thbwiki.reader.data.model.FlowTopicItem
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * High-robustness DOM parser for MediaWiki StructuredDiscussions (`Extension:Flow`),
 * covering both single-topic pages (`Topic:<uuid>`, NS 2600) and multi-topic Flow boards.
 *
 * Robustness guarantees:
 * - Operates on a defensive clone so returning `null` (fallback `Pass`) never mutates the live DOM.
 * - Strips Flow UI chrome (`.flow-menu`, `.flow-reply-form`, `.flow-error-container`,
 *   `.flow-ui-load-overlay`, `.flow-anon-warning`, `.mw-usertoollinks`, `<script>` templates).
 * - Deduplicates dual timestamps (`.flow-timestamp-user-formatted` vs `.flow-timestamp-ago`).
 * - Handles THBWiki's malformed unclosed `<a>` around `<a class="achievtitle">` cleanly.
 * - Guards recursive `.flow-replies` traversal with depth cap & visited post-ID tracking.
 * - Recursively parses rich post bodies via [TemplateParseContext.parseContainerBlocks] so links,
 *   images, tables, quotes, code blocks, and lists inside comments render natively.
 */
object FlowDiscussionParser {

    private const val MAX_REPLY_DEPTH = 12
    private val IPV4_REGEX = Regex("^\\d{1,3}(?:\\.\\d{1,3}){3}$")
    private val IPV6_REGEX = Regex("^[0-9a-fA-F:]{4,}$")

    fun matches(el: Element): Boolean {
        if (el.tagName().equals("form", ignoreCase = true)) return false
        return el.hasClass("flow-component") ||
            el.hasClass("flow-board") ||
            el.hasClass("flow-topics") ||
            el.hasClass("flow-topic")
    }

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock.FlowDiscussion? {
        val clone = el.clone()

        // Extract Flow board pagination cursor BEFORE stripping `.flow-load-more`
        val loadMoreHref = clone.selectFirst(".flow-load-more a[href], a[href*=topiclist_offset]")
            ?.attr("href")
            ?.trim()
        val parsedNextOffset = extractQueryParam(loadMoreHref, "topiclist_offset")
        val parsedNextOffsetId = extractQueryParam(loadMoreHref, "topiclist_offset-id")
        val parsedSortBy = extractQueryParam(loadMoreHref, "topiclist_sortby") ?: "updated"

        // Strip progressive-enhancement templates, reply forms, overlays, and transient error containers
        clone.select(
            "script, style, form.flow-reply-form, .flow-reply-form, .flow-newtopic-form, " +
                ".flow-error-container, .flow-ui-load-overlay, .flow-anon-warning, " +
                ".flow-board-navigation, .flow-load-more, .flow-ui-editorWidget"
        ).remove()

        val boardId = clone.attr("data-flow-id").trim()
        val isSingleTopic = clone.hasClass("flow-topic-page") || clone.hasClass("flow-topic")

        val boardHeaderBlocks = parseBoardHeader(clone, ctx)

        val topicElements = if (clone.hasClass("flow-topic")) {
            listOf(clone)
        } else {
            clone.select(".flow-topic")
        }

        val parsedTopics = mutableListOf<FlowTopicItem>()
        val seenTopicIds = HashSet<String>()
        topicElements.forEachIndexed { idx, topicEl ->
            val topic = parseTopic(topicEl, idx, ctx) ?: return@forEachIndexed
            val dedupKey = topic.topicId.ifBlank { "topic_$idx" }
            if (seenTopicIds.add(dedupKey)) {
                parsedTopics += topic
            }
        }

        val isEmptyFlowBoard = parsedTopics.isEmpty() && boardHeaderBlocks.isEmpty() &&
            !isSingleTopic && (clone.hasClass("flow-board") || clone.hasClass("flow-component") || clone.selectFirst(".flow-board, .flow-board-header, .flow-topics") != null)

        if (parsedTopics.isEmpty() && boardHeaderBlocks.isEmpty() && !isEmptyFlowBoard) {
            return null
        }

        val effectiveSingle = if (isEmptyFlowBoard) {
            false
        } else {
            isSingleTopic || (parsedTopics.size == 1 && boardHeaderBlocks.isEmpty() && loadMoreHref == null)
        }
        val effectiveNextOffsetId = parsedNextOffsetId
            ?: if (!effectiveSingle && parsedNextOffset == null && parsedTopics.isNotEmpty()) {
                parsedTopics.last().topicId.takeIf { it.isNotBlank() && !it.startsWith("topic_") }
            } else {
                null
            }

        return WikiBlock.FlowDiscussion(
            boardId = boardId,
            isSingleTopic = effectiveSingle,
            boardHeaderBlocks = boardHeaderBlocks,
            topics = parsedTopics,
            nextOffset = parsedNextOffset,
            nextOffsetId = effectiveNextOffsetId,
            sortBy = parsedSortBy
        )
    }

    private fun extractQueryParam(url: String?, key: String): String? {
        if (url.isNullOrBlank()) return null
        val query = url.substringAfter('?', "").substringBefore('#')
        if (query.isBlank()) return null
        for (pair in query.split('&')) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val k = pair.substring(0, idx)
            if (k == key) {
                val rawVal = pair.substring(idx + 1)
                return runCatching { java.net.URLDecoder.decode(rawVal, "UTF-8") }
                    .getOrDefault(rawVal)
                    .trim()
                    .ifBlank { null }
            }
        }
        return null
    }

    private fun parseBoardHeader(root: Element, ctx: TemplateParseContext): List<WikiBlock> {
        val headerEl = root.selectFirst(".flow-board-header-detail-view")
            ?: root.selectFirst(".flow-board-header")
            ?: return emptyList()
        val headerClone = headerEl.clone()
        headerClone.select(
            ".flow-board-header-edit-view, .flow-menu, .flow-board-header-nav, " +
                ".flow-error-container, form"
        ).remove()
        val contentHost = headerClone.selectFirst(".mw-parser-output") ?: headerClone

        // Unwrap single-column layout tables (e.g. `讨论:讨论板` notice table) so they render as
        // clean native typography inside our MD3E Board Header Card instead of a nested DataTable box.
        val layoutTables = contentHost.select("table").filter { table ->
            val rows = table.select("> tbody > tr, > tr")
            rows.isNotEmpty() && rows.all { tr -> tr.select("> th, > td").size <= 1 }
        }
        if (layoutTables.isNotEmpty()) {
            val out = mutableListOf<WikiBlock>()
            layoutTables.forEach { table ->
                val rows = table.select("> tbody > tr, > tr")
                rows.forEach { tr ->
                    val cell = tr.selectFirst("> th, > td") ?: return@forEach
                    if (cell.tagName().equals("th", ignoreCase = true) && cell.select("ul, ol, p, div").isEmpty()) {
                        val headingText = cell.text().replace(Regex("\\s+"), " ").trim()
                        if (headingText.isNotBlank()) {
                            out += WikiBlock.Heading(level = 3, text = headingText, anchor = "")
                        }
                    } else {
                        val cellBlocks = ctx.parseContainerBlocks(cell)
                        if (cellBlocks.isNotEmpty()) {
                            out += cellBlocks
                        } else {
                            val inline = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cell.childNodes()))
                            if (inline.isNotEmpty()) {
                                out += WikiBlock.Paragraph(inline)
                            }
                        }
                    }
                }
            }
            if (out.isNotEmpty()) return out
        }

        return ctx.parseContainerBlocks(contentHost)
    }

    private fun parseTopic(
        topicEl: Element,
        fallbackIndex: Int,
        ctx: TemplateParseContext
    ): FlowTopicItem? {
        val rawId = topicEl.attr("data-flow-id").trim()
            .ifBlank { topicEl.id().removePrefix("flow-topic-").trim() }
        val topicId = rawId.ifBlank { "topic_$fallbackIndex" }

        val titlebar = topicEl.children().firstOrNull { it.hasClass("flow-topic-titlebar") }
            ?: topicEl.selectFirst(".flow-topic-titlebar")

        val titleHeading = titlebar?.selectFirst(".flow-topic-title")
            ?: topicEl.selectFirst("h2.flow-topic-title")
        val title = titleHeading?.attr("data-flow-topic-title")?.trim()
            ?.ifBlank { titleHeading.text().trim() }
            ?: titleHeading?.text()?.trim()
            ?: ""

        val moderationState = resolveModerationState(topicEl, titleHeading)
        val moderationNotice = titlebar
            ?.selectFirst(".flow-topic-moderated-reason, .flow-moderated-topic-reason, .flow-moderated-topic-title")
            ?.text()
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.ifBlank { null }

        val metaEl = titlebar?.selectFirst(".flow-topic-meta")
        val updatedTimestamp = extractCleanTimestamp(metaEl)

        // Extract permalink (`Topic:<id>`) & history URL from titlebar before discarding `.flow-menu`
        var topicPageTarget: String? = null
        var historyUrl: String? = null
        titlebar?.select("a[href]")?.forEach { a ->
            val href = a.attr("href").trim()
            if (href.isBlank() || href.startsWith("javascript:", ignoreCase = true)) return@forEach
            if (historyUrl == null && href.contains("action=history", ignoreCase = true)) {
                historyUrl = ctx.normalizeUrl(href)
            }
            if (topicPageTarget == null && (href.contains("/Topic:", ignoreCase = true) || href.contains("title=Topic:", ignoreCase = true))) {
                val target = ctx.extractWikiTarget(a)
                if (!target.isNullOrBlank() && !href.contains("action=history", ignoreCase = true)) {
                    topicPageTarget = target
                }
            }
        }
        if (topicPageTarget == null && rawId.isNotBlank()) {
            val canonical = rawId.replaceFirstChar { it.uppercaseChar() }
            topicPageTarget = "Topic:$canonical"
        }

        // Parse optional topic summary
        val summaryBlocks = parseTopicSummary(titlebar ?: topicEl, ctx)

        // Parse direct root posts only (never flat `.select(".flow-post")`, which duplicates nested replies)
        val directPostContainers = collectDirectPostElements(topicEl)
        val visitedPostIds = HashSet<String>()
        val posts = directPostContainers.mapIndexedNotNull { idx, postEl ->
            parsePost(
                postEl = postEl,
                depth = 0,
                fallbackId = "${topicId}_p$idx",
                visitedPostIds = visitedPostIds,
                ctx = ctx
            )
        }

        val parsedReplyCount = titlebar?.selectFirst(".flow-reply-count-number")
            ?.text()?.trim()?.toIntOrNull()
            ?: Regex("(\\d+)").find(metaEl?.selectFirst(".expand-collapse-posts-link")?.text().orEmpty())
                ?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: 0
        val actualCount = countPostsRecursively(posts)
        val finalReplyCount = maxOf(parsedReplyCount, actualCount)

        if (title.isBlank() && posts.isEmpty() && summaryBlocks.isEmpty()) {
            return null
        }

        return FlowTopicItem(
            topicId = topicId,
            title = title.ifBlank { "无标题话题" },
            topicPageTarget = topicPageTarget,
            historyUrl = historyUrl,
            replyCount = finalReplyCount,
            updatedTimestamp = updatedTimestamp,
            moderationState = moderationState,
            moderationNotice = moderationNotice,
            summaryBlocks = summaryBlocks,
            posts = posts
        )
    }

    private fun resolveModerationState(topicEl: Element, titleHeading: Element?): FlowModerationState {
        val cls = topicEl.className().lowercase()
        return when {
            cls.contains("moderatestate-delete") || cls.contains("moderatestate-suppress") ->
                FlowModerationState.DELETED
            cls.contains("moderatestate-hide") ->
                FlowModerationState.HIDDEN
            cls.contains("moderatestate-lock") || titleHeading?.selectFirst(".mw-ui-icon-check") != null ->
                FlowModerationState.LOCKED_RESOLVED
            else -> FlowModerationState.OPEN
        }
    }

    private fun parseTopicSummary(container: Element, ctx: TemplateParseContext): List<WikiBlock> {
        val summaryContainer = container.selectFirst(".flow-topic-summary-container") ?: return emptyList()
        val summaryEl = summaryContainer.selectFirst(".flow-topic-summary-content")
            ?: summaryContainer.selectFirst(".flow-topic-summary")
            ?: return emptyList()
        val summaryClone = summaryEl.clone()
        summaryClone.select(".flow-menu, .flow-error-container, form, .flow-topic-summary-author").remove()
        if (summaryClone.text().isBlank() && summaryClone.selectFirst("img") == null) {
            return emptyList()
        }
        val contentHost = summaryClone.selectFirst(".mw-parser-output") ?: summaryClone
        return ctx.parseContainerBlocks(contentHost)
    }

    private fun collectDirectPostElements(parent: Element): List<Element> {
        val direct = parent.children().filter { child ->
            child.hasClass("flow-post") && !child.tagName().equals("form", ignoreCase = true)
        }
        if (direct.isNotEmpty()) return direct
        val postsWrapper = parent.children().firstOrNull {
            it.hasClass("flow-topic-posts") || it.hasClass("flow-replies")
        }
        return postsWrapper?.children()?.filter { child ->
            child.hasClass("flow-post") && !child.tagName().equals("form", ignoreCase = true)
        }.orEmpty()
    }

    private fun parsePost(
        postEl: Element,
        depth: Int,
        fallbackId: String,
        visitedPostIds: MutableSet<String>,
        ctx: TemplateParseContext
    ): FlowPostItem? {
        if (depth > MAX_REPLY_DEPTH) return null

        val rawPostId = postEl.attr("data-flow-id").trim()
            .ifBlank { postEl.id().removePrefix("flow-post-").trim() }
        val postId = rawPostId.ifBlank { fallbackId }
        if (!visitedPostIds.add(postId)) return null

        val mainEl = postEl.children().firstOrNull { it.hasClass("flow-post-main") } ?: postEl

        // 1. Author extraction (handles THBWiki's unclosed `<a>` before `.achievtitle` + `.mw-usertoollinks`)
        val authorEl = mainEl.children().firstOrNull { it.hasClass("flow-author") }
            ?: mainEl.selectFirst(".flow-author")
        val userLink = authorEl?.selectFirst("a.mw-userlink, .mw-userlink")
        val avatarUrl = authorEl?.selectFirst("img.useravatar")?.let { ctx.extractBestImageUrl(it) }
            ?: userLink?.selectFirst("img")?.let { ctx.extractBestImageUrl(it) }

        val achievEl = authorEl?.selectFirst("a.achievtitle, .achievtitle")
        val achievementTitle = achievEl?.text()?.trim()?.ifBlank { null }
        val achievementDesc = achievEl?.attr("title")?.trim()?.let { rawTitle ->
            if (rawTitle.isBlank()) null else Jsoup.parse(rawTitle).text().replace(Regex("\\s+"), " ").trim().ifBlank { null }
        }

        val authorName = extractAuthorName(authorEl, userLink)
        val isAnonymous = (userLink?.hasClass("mw-anonuserlink") == true) ||
            authorName == "匿名用户" ||
            IPV4_REGEX.matches(authorName) ||
            (authorName.contains(':') && IPV6_REGEX.matches(authorName))

        val authorTargetPage = if (isAnonymous) {
            null
        } else {
            val rawTarget = userLink?.let { ctx.extractWikiTarget(it) }
            when {
                !rawTarget.isNullOrBlank() -> rawTarget
                authorName.isNotBlank() && authorName != "未知用户" -> "用户:$authorName"
                else -> null
            }
        }

        // 2. Post content & moderation status
        val moderatedContentEl = mainEl.children().firstOrNull { it.hasClass("flow-moderated-post-content") }
            ?: mainEl.selectFirst(".flow-moderated-post-content")
        val isModerated = postEl.hasClass("flow-post-moderated") || moderatedContentEl != null
        val moderationNote = moderatedContentEl?.text()?.replace(Regex("\\s+"), " ")?.trim()?.ifBlank { null }

        val contentArticle = mainEl.children().firstOrNull { it.hasClass("flow-post-content") }
        val bodyBlocks = if (contentArticle != null) {
            val contentClone = contentArticle.clone()
            contentClone.select(".flow-menu, .flow-error-container, form, script, style, img.useravatar").remove()
            val innerWrapper = contentClone.children().firstOrNull { it.hasClass("mw-parser-output") }
                ?: contentClone
            ctx.parseContainerBlocks(innerWrapper)
        } else {
            emptyList()
        }

        // 3. Timestamp & permalink
        val postMetaEl = mainEl.children().firstOrNull { it.hasClass("flow-post-meta") }
        val timestamp = extractCleanTimestamp(postMetaEl)

        val permalinkUrl = mainEl.children()
            .firstOrNull { it.hasClass("flow-menu") }
            ?.select("a[href]")
            ?.firstOrNull { a ->
                val h = a.attr("href")
                h.contains("topic_showPostId", ignoreCase = true) || h.contains("#flow-post-", ignoreCase = true)
            }
            ?.attr("href")
            ?.trim()
            ?.takeIf { it.isNotBlank() && !it.startsWith("javascript:", ignoreCase = true) }
            ?.let { ctx.normalizeUrl(it) }

        // 4. Recursive nested replies
        val repliesContainer = postEl.children().firstOrNull { it.hasClass("flow-replies") }
        val replies = repliesContainer?.children()
            ?.filter { it.hasClass("flow-post") && !it.tagName().equals("form", ignoreCase = true) }
            ?.mapIndexedNotNull { rIdx, childPost ->
                parsePost(
                    postEl = childPost,
                    depth = depth + 1,
                    fallbackId = "${postId}_r$rIdx",
                    visitedPostIds = visitedPostIds,
                    ctx = ctx
                )
            }
            .orEmpty()

        if (bodyBlocks.isEmpty() && !isModerated && replies.isEmpty() && authorName == "未知用户") {
            return null
        }

        return FlowPostItem(
            postId = postId,
            authorName = authorName,
            authorTargetPage = authorTargetPage,
            authorAvatarUrl = avatarUrl,
            authorAchievementTitle = achievementTitle,
            authorAchievementDesc = achievementDesc,
            isAnonymous = isAnonymous,
            timestamp = timestamp,
            permalinkUrl = permalinkUrl,
            isModerated = isModerated,
            moderationNote = moderationNote,
            bodyBlocks = bodyBlocks,
            replies = replies
        )
    }

    private fun extractAuthorName(authorEl: Element?, userLink: Element?): String {
        val fromBdi = userLink?.selectFirst("bdi")?.text()?.trim()
        if (!fromBdi.isNullOrBlank()) return fromBdi

        val fromUserLink = userLink?.clone()?.apply {
            select(".achievtitle, .mw-usertoollinks, img").remove()
        }?.text()?.replace(Regex("\\s+"), " ")?.trim()
        if (!fromUserLink.isNullOrBlank()) return fromUserLink

        val fromAuthor = authorEl?.clone()?.apply {
            select(".achievtitle, .mw-usertoollinks, img").remove()
        }?.text()?.replace(Regex("\\s+"), " ")?.trim()
        if (!fromAuthor.isNullOrBlank()) return fromAuthor

        return "匿名用户"
    }

    private fun extractCleanTimestamp(container: Element?): String {
        if (container == null) return ""
        val formatted = container.selectFirst(".flow-timestamp-user-formatted")
            ?.text()?.replace(Regex("\\s+"), " ")?.trim()
        if (!formatted.isNullOrBlank()) return formatted

        val ago = container.selectFirst(".flow-timestamp-ago")
            ?.text()?.replace(Regex("\\s+"), " ")?.trim()
        if (!ago.isNullOrBlank()) return ago

        val raw = container.selectFirst(".flow-timestamp")
            ?.text()?.replace(Regex("\\s+"), " ")?.trim()
        return raw.orEmpty()
    }

    private fun countPostsRecursively(posts: List<FlowPostItem>): Int {
        var total = 0
        for (p in posts) {
            total += 1 + countPostsRecursively(p.replies)
        }
        return total
    }
}
