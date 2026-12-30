package cc.thbwiki.reader.data.repository

import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.SitewideFlowThreadPage
import cc.thbwiki.reader.data.model.LoadedUserProfile
import cc.thbwiki.reader.data.model.MemberDirectoryFilter
import cc.thbwiki.reader.data.model.UserContributionsPage
import cc.thbwiki.reader.data.model.UserPageContentState
import cc.thbwiki.reader.data.model.WikiMemberDirectoryPage
import cc.thbwiki.reader.data.model.WikiSiteUserStats
import cc.thbwiki.reader.data.model.WikiUserAccountKind
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.model.WikiUserInfo
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import cc.thbwiki.reader.data.parser.templates.flow.FlowAuthorBadge
import cc.thbwiki.reader.data.parser.templates.flow.FlowTopicListJsonParser
import cc.thbwiki.reader.data.parser.templates.flow.FlowTopicPageResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Cohesive community, discussions (FlowThread + Extension:Flow), user profile aggregation,
 * member directory, and site stats repository delegate extracted from [WikiRepository].
 */
internal class WikiCommunityAndProfileRepository(
    private val api: ThbWikiApiClient,
    private val auth: AuthRepository
) {
    private data class CachedUserProfile(
        val profile: LoadedUserProfile,
        val cachedAtMs: Long
    )

    private val userProfileCacheLock = Any()
    private val userProfileCache = object : LinkedHashMap<String, CachedUserProfile>(12, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedUserProfile>?): Boolean {
            return size > MAX_CACHED_PROFILES
        }
    }

    @Volatile
    private var cachedSiteStats: Pair<WikiSiteUserStats, Long>? = null

    private val flowAuthorBadgeCache = ConcurrentHashMap<String, FlowAuthorBadge>()

    companion object {
        private const val MAX_CACHED_PROFILES = 10
        private const val PROFILE_CACHE_TTL_MS = 5L * 60L * 1000L
        private const val SITE_STATS_CACHE_TTL_MS = 10L * 60L * 1000L
    }

    suspend fun loadComments(
        pageId: Int,
        forceRefresh: Boolean = false
    ): Pair<List<FlowThreadComment>, List<FlowThreadComment>> =
        api.fetchFlowThreadComments(pageId, bypassCache = forceRefresh)

    suspend fun loadSitewideComments(
        limit: Int = 20,
        offset: Int = 0,
        forceRefresh: Boolean = true
    ): SitewideFlowThreadPage =
        api.fetchSitewideFlowThreadComments(limit = limit, offset = offset, bypassCache = forceRefresh)

    /**
     * Posts a new FlowThread comment or replies to an existing [parentPostId] on [pageId].
     * Requires an active authenticated THBWiki session and syncs global auth state if expired.
     */
    suspend fun postComment(
        pageId: Int,
        content: String,
        parentPostId: String? = null
    ): Result<Unit> {
        if (!auth.isLoggedIn) {
            return Result.failure(
                MediaWikiApiException("notloggedin", "请先登录 THBWiki 账号后再发表评论")
            )
        }
        return try {
            api.postFlowThreadComment(
                pageId = pageId,
                content = content,
                parentPostId = parentPostId,
                useWikitext = false
            )
            Result.success(Unit)
        } catch (e: MediaWikiApiException) {
            if (e.code.equals("notloggedin", ignoreCase = true) ||
                e.code.equals("assertuserfailed", ignoreCase = true)
            ) {
                auth.handleSessionExpired()
            }
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    /**
     * Replies to a StructuredDiscussions (`Extension:Flow`) topic or specific post,
     * automatically acquiring and retrying the CSRF token on `badtoken`.
     */
    suspend fun postFlowReply(
        topicPage: String,
        replyToId: String,
        content: String
    ): Result<Unit> {
        if (!auth.isLoggedIn) {
            return Result.failure(
                MediaWikiApiException("notloggedin", "请先登录 THBWiki 账号后再参与讨论")
            )
        }
        return try {
            auth.executeWithCsrfRetry(requireAuthenticated = true) { csrfToken ->
                api.postFlowReply(
                    topicPage = topicPage,
                    replyToId = replyToId,
                    content = content,
                    csrfToken = csrfToken
                )
            }
            Result.success(Unit)
        } catch (e: MediaWikiApiException) {
            if (e.code.equals("notloggedin", ignoreCase = true) ||
                e.code.equals("assertuserfailed", ignoreCase = true)
            ) {
                auth.handleSessionExpired()
            }
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    /**
     * Starts a new StructuredDiscussions (`Extension:Flow`) topic on a Flow board,
     * automatically acquiring and retrying the CSRF token on `badtoken`.
     */
    suspend fun createFlowTopic(
        boardPage: String,
        topicTitle: String,
        content: String
    ): Result<Unit> {
        if (!auth.isLoggedIn) {
            return Result.failure(
                MediaWikiApiException("notloggedin", "请先登录 THBWiki 账号后再发起话题")
            )
        }
        return try {
            auth.executeWithCsrfRetry(requireAuthenticated = true) { csrfToken ->
                api.createFlowTopic(
                    boardPage = boardPage,
                    topicTitle = topicTitle,
                    content = content,
                    csrfToken = csrfToken
                )
            }
            Result.success(Unit)
        } catch (e: MediaWikiApiException) {
            if (e.code.equals("notloggedin", ignoreCase = true) ||
                e.code.equals("assertuserfailed", ignoreCase = true)
            ) {
                auth.handleSessionExpired()
            }
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    /**
     * Loads the next batch of topics on a StructuredDiscussions (`Extension:Flow`) board,
     * and enriches paginated posts with THBWiki user avatars & achievement titles in a single batch call.
     */
    suspend fun loadMoreFlowTopics(
        boardPage: String,
        offset: String?,
        offsetId: String?,
        sortBy: String = "updated",
        limit: Int = 10
    ): Result<FlowTopicPageResult> =
        withContext(Dispatchers.Default) {
            try {
                val json = api.fetchFlowTopicListJson(
                    boardPage = boardPage,
                    offset = offset,
                    offsetId = offsetId,
                    sortBy = sortBy,
                    limit = limit
                )
                val parsed = FlowTopicListJsonParser.parse(json)
                val allAuthors = FlowTopicListJsonParser.collectNonAnonymousAuthors(parsed.topics)
                val missingAuthors = allAuthors.filter { !flowAuthorBadgeCache.containsKey(it) }
                if (missingAuthors.isNotEmpty()) {
                    // Chunk in groups of 25 to keep GET URL length compact
                    for (chunk in missingAuthors.chunked(25)) {
                        runCatching {
                            val html = api.fetchFlowAuthorBadgesHtml(chunk)
                            if (!html.isNullOrBlank()) {
                                val resolved = FlowTopicListJsonParser.parseAuthorBadgesHtml(html, chunk)
                                resolved.forEach { (name, badge) ->
                                    flowAuthorBadgeCache[name] = badge
                                }
                            }
                        }
                    }
                }
                val enrichedTopics = FlowTopicListJsonParser.enrichTopicsWithAuthorBadges(parsed.topics, flowAuthorBadgeCache)
                Result.success(parsed.copy(topics = enrichedTopics))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }

    private fun getCachedUserProfile(username: String): LoadedUserProfile? = synchronized(userProfileCacheLock) {
        val key = WikiUserIdentity.normalizeUsername(username).lowercase()
        if (key.isBlank()) return null
        val entry = userProfileCache[key] ?: return null
        if (System.currentTimeMillis() - entry.cachedAtMs > PROFILE_CACHE_TTL_MS) {
            userProfileCache.remove(key)
            return null
        }
        entry.profile
    }

    private fun putCachedUserProfile(username: String, profile: LoadedUserProfile) = synchronized(userProfileCacheLock) {
        val key = WikiUserIdentity.normalizeUsername(username).lowercase()
        if (key.isNotBlank()) {
            userProfileCache[key] = CachedUserProfile(profile = profile, cachedAtMs = System.currentTimeMillis())
        }
    }

    fun evictUserProfileCache(username: String) = synchronized(userProfileCacheLock) {
        val key = WikiUserIdentity.normalizeUsername(username).lowercase()
        if (key.isNotBlank()) {
            userProfileCache.remove(key)
        }
    }

    /**
     * Loads a native THBWiki user profile concurrently:
     * 1. User metadata (`list=users`, editcount/registration/groups/gender)
     * 2. Recent contributions (`list=usercontribs`, limit=30)
     * 3. User intro page (`用户:<name>`) parsed into native [cc.thbwiki.reader.data.model.WikiBlock] AST
     *
     * Safely distinguishes registered users, IP editors, and anonymous/masked FlowThread guests.
     */
    suspend fun loadUserProfile(
        rawUsername: String,
        initialUserId: Int = 0,
        forceRefresh: Boolean = false
    ): LoadedUserProfile = coroutineScope {
        val normalized = WikiUserIdentity.normalizeUsername(rawUsername)
        val initialKind = WikiUserIdentity.classifyInitial(normalized, initialUserId)

        if (initialKind == WikiUserAccountKind.ANONYMOUS_GUEST) {
            return@coroutineScope LoadedUserProfile(
                userInfo = WikiUserInfo(
                    userId = 0,
                    username = normalized.ifBlank { "匿名访客" },
                    accountKind = WikiUserAccountKind.ANONYMOUS_GUEST
                ),
                contributions = emptyList(),
                contributionsContinue = null,
                userPageState = UserPageContentState.NotCreated
            )
        }

        if (forceRefresh) {
            evictUserProfileCache(normalized)
        } else {
            getCachedUserProfile(normalized)?.let { return@coroutineScope it }
        }

        val userInfoDeferred = async {
            runCatching { api.fetchUserInfo(normalized) }
        }
        val contribsDeferred = async {
            runCatching { api.fetchUserContributions(normalized, limit = 30) }
        }
        val userPageDeferred = async {
            loadUserIntroPageState(normalized)
        }

        val infoResult = userInfoDeferred.await()
        val contribsResult = contribsDeferred.await()
        val userPageState = userPageDeferred.await()

        // If both metadata and contributions failed due to connectivity, surface the network error
        if (infoResult.isFailure && contribsResult.isFailure && userPageState is UserPageContentState.Error) {
            throw infoResult.exceptionOrNull()!!
        }

        val rawInfo = infoResult.getOrElse {
            WikiUserInfo(
                userId = initialUserId.coerceAtLeast(0),
                username = normalized,
                accountKind = initialKind
            )
        }
        val mergedUserId = if (rawInfo.userId > 0) rawInfo.userId else initialUserId.coerceAtLeast(0)
        val finalInfo = if (rawInfo.accountKind == WikiUserAccountKind.MISSING && mergedUserId > 0) {
            rawInfo.copy(userId = mergedUserId, accountKind = WikiUserAccountKind.REGISTERED)
        } else {
            rawInfo.copy(userId = mergedUserId)
        }

        val contribsPage = contribsResult.getOrDefault(UserContributionsPage())
        val loaded = LoadedUserProfile(
            userInfo = finalInfo,
            contributions = contribsPage.items,
            contributionsContinue = contribsPage.nextContinue,
            userPageState = userPageState
        )

        if (infoResult.isSuccess || contribsResult.isSuccess) {
            putCachedUserProfile(normalized, loaded)
        }
        loaded
    }

    suspend fun loadMoreUserContributions(
        rawUsername: String,
        continueToken: String,
        limit: Int = 30
    ): UserContributionsPage {
        val normalized = WikiUserIdentity.normalizeUsername(rawUsername)
        return api.fetchUserContributions(
            username = normalized,
            limit = limit,
            continueToken = continueToken
        )
    }

    suspend fun fetchSiteUserStats(forceRefresh: Boolean = false): WikiSiteUserStats {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            cachedSiteStats?.let { (stats, ts) ->
                if (now - ts <= SITE_STATS_CACHE_TTL_MS) return stats
            }
        }
        val fetched = api.fetchSiteUserStats()
        if (fetched.totalUsers > 0 || fetched.activeUsers > 0 || fetched.adminCount > 0) {
            cachedSiteStats = fetched to now
        }
        return fetched
    }

    suspend fun fetchMemberDirectory(
        prefix: String = "",
        filter: MemberDirectoryFilter = MemberDirectoryFilter.ACTIVE,
        continueFrom: String? = null,
        limit: Int = 30
    ): WikiMemberDirectoryPage = api.fetchAllUsers(
        prefix = prefix,
        group = filter.augroup,
        activeOnly = filter.activeOnly,
        withEditsOnly = filter.withEditsOnly,
        continueFrom = continueFrom,
        limit = limit
    )

    private suspend fun loadUserIntroPageState(username: String): UserPageContentState {
        val targetTitle = "用户:$username"
        return try {
            val parse = api.fetchFullPageParse(targetTitle)
            val parsedPage = WikiHtmlParser.parse(
                html = parse.html,
                apiSections = parse.sections
            )
            val loaded = UserPageContentState.Loaded(
                pageTitle = parse.title.ifBlank { targetTitle },
                displayTitle = parse.displayTitle.ifBlank { targetTitle },
                leadBlocks = parsedPage.leadBlocks,
                sections = parsedPage.sections,
                footnotes = parsedPage.footnotes,
                categories = parse.categories
            )
            if (loaded.hasRenderableContent) loaded else UserPageContentState.NotCreated
        } catch (e: MediaWikiApiException) {
            if (e.code.equals("missingtitle", ignoreCase = true) ||
                e.code.equals("invalidtitle", ignoreCase = true)
            ) {
                UserPageContentState.NotCreated
            } else {
                UserPageContentState.Error(
                    NetworkErrorFormatter.format(e, "用户页").toCompactMessage()
                )
            }
        } catch (e: Throwable) {
            UserPageContentState.Error(
                NetworkErrorFormatter.format(e, "用户页").toCompactMessage()
            )
        }
    }
}
