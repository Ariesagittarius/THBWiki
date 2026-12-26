package cc.thbwiki.reader.data.repository

import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.editor.ArticleEditorRepository
import cc.thbwiki.reader.data.editor.InMemoryEditorDraftStore
import cc.thbwiki.reader.data.local.FavoriteEntity
import cc.thbwiki.reader.data.local.HistoryEntity
import cc.thbwiki.reader.data.local.ReaderPreferences
import cc.thbwiki.reader.data.local.SearchHistoryEntity
import cc.thbwiki.reader.data.local.WikiLocalDao
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.CategoryMembersPage
import cc.thbwiki.reader.data.model.DialogueDocument
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.HomeBannerScheduleEngine
import cc.thbwiki.reader.data.model.HomePortalData
import cc.thbwiki.reader.data.model.HomePortalSnapshot
import cc.thbwiki.reader.data.model.LoadedUserProfile
import cc.thbwiki.reader.data.model.LyricsDocument
import cc.thbwiki.reader.data.model.MemberDirectoryFilter
import cc.thbwiki.reader.data.model.NavboxGroup
import cc.thbwiki.reader.data.model.OmakeDocument
import cc.thbwiki.reader.data.model.PageRevisionsPage
import cc.thbwiki.reader.data.model.RecentChangeItem
import cc.thbwiki.reader.data.model.RecentChangesFilter
import cc.thbwiki.reader.data.model.RecentChangesPage
import cc.thbwiki.reader.data.model.SearchResultItem
import cc.thbwiki.reader.data.model.SmwProperty
import cc.thbwiki.reader.data.model.UserContributionsPage
import cc.thbwiki.reader.data.model.UserPageContentState
import cc.thbwiki.reader.data.model.WikiAnchorTarget
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiFootnote
import cc.thbwiki.reader.data.model.WikiMemberDirectoryPage
import cc.thbwiki.reader.data.model.WikiNamespace
import cc.thbwiki.reader.data.model.WikiNamespaceMapper
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.model.WikiParsedSection
import cc.thbwiki.reader.data.model.WikiQueryParams
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.model.WikiSiteUserStats
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.model.WikiUserAccountKind
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.model.WikiUserInfo
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.network.UserProfileExtraApi
import cc.thbwiki.reader.data.parser.WikiDslParsers
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import cc.thbwiki.reader.data.settings.ContentRatingLevel
import cc.thbwiki.reader.data.settings.ThbAchievementsApi
import cc.thbwiki.reader.data.settings.UserSettingsCoordinator
import cc.thbwiki.reader.data.watchlist.WatchlistRepository
import cc.thbwiki.reader.data.settings.WikiAccountPreferencesApi
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

data class LoadedArticle(
    val summary: WikiPageSummary,
    val namespace: WikiNamespace,
    val sections: List<WikiSection> = emptyList(),
    val leadBlocks: List<WikiBlock> = emptyList(),
    val parsedSections: List<WikiParsedSection> = emptyList(),
    val navboxes: List<NavboxGroup> = emptyList(),
    val footnotes: Map<String, WikiFootnote> = emptyMap(),
    val anchorTargets: Map<String, WikiAnchorTarget> = emptyMap(),
    val smwProperties: List<SmwProperty> = emptyList(),
    val dialogueDoc: DialogueDocument? = null,
    val lyricsDoc: LyricsDocument? = null,
    val omakeDoc: OmakeDocument? = null,
    val categoryMembers: CategoryMembersPage? = null,
    val initialAnchor: String? = null,
    val randomSourceCategory: String? = null,
    val tocMaxLevel: Int? = null,
    val revisionSnapshot: ArticleRevisionSnapshot? = null,
    val isEmptyTalkPage: Boolean = false,
    val isFlowDefaultTalkNamespace: Boolean = false,
    val activeQueryParams: Map<String, String> = emptyMap()
)

class WikiRepository(
    private val api: ThbWikiApiClient,
    private val dao: WikiLocalDao,
    val preferences: ReaderPreferences,
    val auth: AuthRepository,
    val editor: ArticleEditorRepository = ArticleEditorRepository(api, auth, InMemoryEditorDraftStore()),
    val extraApi: UserProfileExtraApi = UserProfileExtraApi(api.okHttpClient),
    val thbAchievements: ThbAchievementsApi = ThbAchievementsApi(api.okHttpClient),
    val watchlist: WatchlistRepository = WatchlistRepository(api, auth),
    val userSettings: UserSettingsCoordinator = UserSettingsCoordinator(
        gateway = WikiAccountPreferencesApi(api, auth),
        authSessionState = auth.sessionState,
        localPreferences = preferences
    )
) {
    private data class CachedFullArticle(
        val article: LoadedArticle,
        val cachedAtMs: Long
    )

    private val articleCacheLock = Any()
    private val articleCache = object : LinkedHashMap<String, CachedFullArticle>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedFullArticle>?): Boolean {
            return size > MAX_CACHED_ARTICLES
        }
    }
    private val categoryPoolCache = mutableMapOf<String, List<String>>()
    private val recentRandomDraws = mutableMapOf<String, ArrayDeque<String>>()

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

    companion object {
        private const val MAX_CACHED_ARTICLES = 12
        private const val ARTICLE_CACHE_TTL_MS = 15L * 60L * 1000L
        private const val MAX_CACHED_PROFILES = 10
        private const val PROFILE_CACHE_TTL_MS = 5L * 60L * 1000L
        private const val SITE_STATS_CACHE_TTL_MS = 10L * 60L * 1000L
    }

    private fun normalizeArticleCacheKey(title: String): String =
        cc.thbwiki.reader.data.model.WikiTargetRef.parse(title).pageTitle.trim().replace(' ', '_')

    private fun getCachedArticle(title: String): LoadedArticle? = synchronized(articleCacheLock) {
        val key = normalizeArticleCacheKey(title)
        if (key.isBlank()) return null
        val entry = articleCache[key] ?: return null
        if (System.currentTimeMillis() - entry.cachedAtMs > ARTICLE_CACHE_TTL_MS) {
            articleCache.remove(key)
            return null
        }
        entry.article
    }

    private fun putCachedArticle(title: String, article: LoadedArticle) = synchronized(articleCacheLock) {
        val key = normalizeArticleCacheKey(title)
        if (key.isNotBlank()) {
            articleCache[key] = CachedFullArticle(article = article, cachedAtMs = System.currentTimeMillis())
        }
    }

    fun evictArticleCache(title: String) = synchronized(articleCacheLock) {
        val key = normalizeArticleCacheKey(title)
        if (key.isNotBlank()) {
            articleCache.remove(key)
        }
    }

    private val wideHeroSeedTitles = listOf(
        // Mainline & spin-off official games
        "东方红魔乡", "东方妖妖梦", "东方永夜抄", "东方花映冢", "东方风神录",
        "东方地灵殿", "东方星莲船", "东方神灵庙", "东方辉针城", "东方绀珠传",
        "东方天空璋", "东方鬼形兽", "东方虹龙洞", "东方兽王园", "东方锦上京",
        "东方红魔乡：新典", "东方萃梦想", "东方绯想天", "东方非想天则", "东方心绮楼",
        "东方深秘录", "东方凭依华", "东方刚欲异闻", "东方文花帖", "双击文花帖",
        "妖精大战争", "弹幕天邪鬼", "秘封噩梦日记", "弹幕狂们的黑市",
        // Official mangas, books & artbooks
        "东方香霖堂", "东方三月精", "东方儚月抄", "东方求闻史纪", "东方求闻口授",
        "东方茨歌仙", "东方铃奈庵", "东方醉蝶华", "东方智灵奇传", "东方幻存神签",
        "东方文果真报", "东方外来韦编",
        // Official ZUN Music CDs
        "蓬莱人形", "莲台野夜行", "梦违科学世纪", "卯酉东海道", "大空魔术",
        "未知之花 魅知之旅", "鸟船遗迹", "伊奘诺物质", "燕石博物志", "旧约酒馆",
        "虹色的北斗七星", "七夕坂梦幻能", "灵长新益京"
    )

    private val discoveryCategoryPool = listOf(
        "官方角色", "官方游戏", "原曲", "官方出版物", "同人社团", "同人专辑", "官方音乐CD"
    )

    private val unsafeDiscoveryKeywords = listOf(
        "エロ", "r-18", "r18", "痴女", "凌辱", "催眠", "調教", "调教", "hentai", "性交", "触手", "姦", "縄戯"
    )

    fun isSafeDiscoveryTitle(title: String): Boolean {
        if (title.isBlank()) return false
        if (title.startsWith("THBWiki:") || title.startsWith("分类:") || title.contains("/")) return false
        val lower = title.lowercase()
        return unsafeDiscoveryKeywords.none { lower.contains(it) }
    }

    private fun isSuitableHeroArtworkUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase()
        if (lower.endsWith(".svg") || lower.endsWith(".gif") || lower.endsWith(".ico")) return false
        if (lower.contains(".svg.") || lower.contains("noimage") || lower.contains("placeholder")) return false
        if (lower.contains("stub") || lower.contains("favicon") || lower.contains("thbwiki_logo")) return false
        return true
    }

    private suspend fun getCachedCategoryTitles(categoryName: String, limit: Int = 200): List<String> {
        categoryPoolCache[categoryName]?.let { if (it.isNotEmpty()) return it }
        val fetched = runCatching {
            api.fetchCategoryMembersPaged(categoryName, limit = limit).first
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.startsWith("分类:") && !it.startsWith("THBWiki:") }
                .distinct()
        }.getOrDefault(emptyList())
        if (fetched.isNotEmpty()) {
            categoryPoolCache[categoryName] = fetched
        }
        return fetched
    }

    fun observeHistory(): Flow<List<HistoryEntity>> = dao.observeHistory()
    fun observeFavorites(): Flow<List<FavoriteEntity>> = dao.observeFavorites()
    fun observeIsFavorite(title: String): Flow<Boolean> = dao.observeIsFavorite(title)
    fun observeSearchHistory(): Flow<List<SearchHistoryEntity>> = dao.observeSearchHistory()

    suspend fun clearHistory() = dao.clearHistory()
    suspend fun clearSearchHistory() = dao.clearSearchHistory()

    suspend fun toggleFavorite(summary: WikiPageSummary, currentlyFav: Boolean) {
        if (currentlyFav) {
            dao.deleteFavorite(summary.title)
        } else {
            dao.upsertFavorite(
                FavoriteEntity(
                    title = summary.title,
                    displayTitle = summary.displayTitle,
                    namespace = summary.namespace,
                    description = summary.description,
                    thumbnailUrl = summary.thumbnailUrl,
                    savedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun recordHistory(summary: WikiPageSummary) {
        dao.upsertHistory(
            HistoryEntity(
                title = summary.title,
                displayTitle = summary.displayTitle,
                namespace = summary.namespace,
                description = summary.description,
                thumbnailUrl = summary.thumbnailUrl,
                visitedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun fetchHomePortalSnapshot(): HomePortalSnapshot =
        runCatching {
            val html = api.fetchPageHtml("首页")
            val parsed = WikiHtmlParser.parseHomePortal(html)
            val scheduledBanners = withContext(Dispatchers.Default) {
                HomeBannerScheduleEngine.parseScheduledBanners(html)
            }
            val activeBanners = HomeBannerScheduleEngine.filterActiveBanners(scheduledBanners)
            HomePortalSnapshot(
                portal = parsed.copy(banners = activeBanners),
                scheduledBanners = scheduledBanners
            )
        }.getOrDefault(HomePortalSnapshot())

    suspend fun fetchHomePortal(): HomePortalData = fetchHomePortalSnapshot().portal

    suspend fun fetchFeaturedPages(titles: List<String>): List<WikiPageSummary> {
        val fetched = api.fetchPageSummaries(titles, thumbSize = 480)
        val byTitle = fetched.associateBy { it.title }
        return titles.mapNotNull { t -> byTitle[t] } + fetched.filterNot { it.title in titles }
    }

    suspend fun fetchCuratedHeroArtworks(
        extraTitles: List<String> = emptyList(),
        excludeUrls: Set<String> = emptySet()
    ): List<String> = coroutineScope {
        runCatching {
            val dynamicTitlesDef = async {
                val cat = listOf("官方游戏", "官方出版物", "官方音乐CD", "官方角色").random()
                getCachedCategoryTitles(cat, limit = 160).shuffled().take(5)
            }
            val randomTitlesDef = async {
                runCatching {
                    api.fetchRandomTitles(limit = 8)
                        .map { it.trim() }
                        .filter { it.isNotBlank() && !it.contains("/") && !it.startsWith("THBWiki:") }
                }.getOrDefault(emptyList())
            }
            val seedSlice = (wideHeroSeedTitles + extraTitles).distinct().shuffled().take(9)
            val combinedTitles = (seedSlice + dynamicTitlesDef.await() + randomTitlesDef.await())
                .distinct()
                .shuffled()
                .take(16)
            val fetched = api.fetchPageSummaries(combinedTitles, thumbSize = 960)
                .mapNotNull { it.thumbnailUrl ?: it.originalImageUrl }
                .filter { isSuitableHeroArtworkUrl(it) }
                .distinct()
            val fresh = fetched.filterNot { it in excludeUrls }
            if (fresh.isNotEmpty()) fresh else fetched
        }.getOrDefault(emptyList())
    }

    /**
     * Samples diverse official Touhou characters across the full THBWiki character roster
     * (`分类:官方角色`) instead of a small hardcoded subset.
     */
    suspend fun fetchRandomWanderCharacters(
        count: Int = 5,
        excludeTitles: Set<String> = emptySet(),
        fallbackTitles: List<String> = emptyList()
    ): List<WikiPageSummary> = runCatching {
        val roster = getCachedCategoryTitles("官方角色", limit = 200)
        val pool = (roster + fallbackTitles).distinct()
        val eligible = pool.filterNot { it in excludeTitles }.ifEmpty { pool }
        val candidates = eligible.shuffled().take((count * 3).coerceAtMost(18))
        if (candidates.isEmpty()) return@runCatching emptyList()
        val summaries = api.fetchPageSummaries(candidates, thumbSize = 600)
        val withArt = summaries.filter { !it.thumbnailUrl.isNullOrBlank() }.shuffled()
        val withoutArt = summaries.filter { it.thumbnailUrl.isNullOrBlank() }.shuffled()
        (withArt + withoutArt).distinctBy { it.title }.take(count)
    }.getOrDefault(emptyList())

    /**
     * Picks a broad, high-variety spotlight item for the 巡礼 card across official works,
     * characters, print publications, music CDs, and illustrated wiki pages.
     */
    suspend fun fetchRandomSpotlightPage(
        excludeTitles: Set<String> = emptySet()
    ): WikiPageSummary? = runCatching {
        val dynamicCat = listOf("官方角色", "官方游戏", "官方出版物", "官方音乐CD").random()
        val catPool = getCachedCategoryTitles(dynamicCat, limit = 160)
        val pool = (wideHeroSeedTitles + catPool).distinct()
        val eligible = pool.filterNot { it in excludeTitles }.ifEmpty { pool }
        val candidates = eligible.shuffled().take(8)
        if (candidates.isEmpty()) return@runCatching null
        val summaries = api.fetchPageSummaries(candidates, thumbSize = 720)
        summaries.filter { !it.thumbnailUrl.isNullOrBlank() }.randomOrNull()
            ?: summaries.randomOrNull()
    }.getOrNull()

    suspend fun loadMoreCategoryMembers(categoryTitle: String, continueToken: String): CategoryMembersPage =
        api.fetchCategoryMembersDetailed(categoryTitle, limit = 80, continueToken = continueToken)

    suspend fun fetchRecentChanges(limit: Int = 18): List<RecentChangeItem> =
        api.fetchRecentChanges(limit)

    suspend fun fetchRecentChangesPage(
        filter: RecentChangesFilter = RecentChangesFilter(),
        continueToken: String? = null,
        limit: Int = filter.effectiveLimit
    ): RecentChangesPage = api.fetchRecentChangesPage(
        filter = filter,
        limit = limit,
        continueToken = continueToken,
        bypassCache = true
    )

    suspend fun fetchPageRevisions(
        title: String,
        continueToken: String? = null,
        limit: Int = 30
    ): PageRevisionsPage = api.fetchPageRevisions(
        title = title,
        limit = limit,
        continueToken = continueToken,
        bypassCache = true
    )

    /**
     * Renders any historical revision (`oldid`) natively via `action=parse&oldid=<revId>` +
     * [WikiHtmlParser], bypassing live article caches & reading history so snapshots stay isolated.
     */
    suspend fun loadArticleRevision(
        oldId: Long,
        fallbackTitle: String = "",
        suppliedSnapshot: ArticleRevisionSnapshot? = null
    ): LoadedArticle = coroutineScope {
        require(oldId > 0L) { "无效的修订版本号" }
        val parseDeferred = async {
            api.fetchFullPageParseByOldId(oldId = oldId, fallbackTitle = fallbackTitle)
        }
        val needsMetaFetch = suppliedSnapshot == null ||
            suppliedSnapshot.user.isBlank() ||
            suppliedSnapshot.timestampIso.isBlank()
        val metaDeferred = if (needsMetaFetch) {
            async { runCatching { api.fetchRevisionSnapshotMeta(oldId) }.getOrNull() }
        } else null

        val parse = parseDeferred.await()
        val fetchedMeta = metaDeferred?.await()
        val canonicalTitle = parse.title.ifBlank { suppliedSnapshot?.title ?: fallbackTitle }
        val nsId = fetchedMeta?.namespace?.takeIf { it != 0 }
            ?: suppliedSnapshot?.namespace?.takeIf { it != 0 }
            ?: WikiNamespaceMapper.resolveNamespaceId(canonicalTitle)
        val ns = WikiNamespace.fromId(nsId)

        val chartsById = if (parse.html.contains("srf-jqplot") && canonicalTitle.isNotBlank()) {
            runCatching {
                val headHtml = api.fetchPageHeadHtml(canonicalTitle)
                withContext(Dispatchers.Default) {
                    api.parseJqPlotCharts(headHtml).associateBy { it.chartId }
                }
            }.getOrDefault(emptyMap())
        } else {
            emptyMap()
        }

        val parsedPage = WikiHtmlParser.parse(
            html = parse.html,
            apiSections = parse.sections,
            chartsById = chartsById
        )

        val resolvedSnapshot = ArticleRevisionSnapshot(
            title = canonicalTitle,
            revId = parse.revId.takeIf { it > 0L } ?: oldId,
            parentId = suppliedSnapshot?.parentId?.takeIf { it > 0L }
                ?: fetchedMeta?.parentId
                ?: suppliedSnapshot?.parentId
                ?: 0L,
            namespace = nsId,
            user = suppliedSnapshot?.user?.takeIf { it.isNotBlank() } ?: fetchedMeta?.user.orEmpty(),
            userId = suppliedSnapshot?.userId?.takeIf { it > 0 } ?: fetchedMeta?.userId ?: 0,
            timestampIso = suppliedSnapshot?.timestampIso?.takeIf { it.isNotBlank() }
                ?: fetchedMeta?.timestampIso.orEmpty(),
            comment = suppliedSnapshot?.comment?.takeIf { it.isNotBlank() } ?: fetchedMeta?.comment.orEmpty(),
            sizeBytes = suppliedSnapshot?.sizeBytes ?: fetchedMeta?.sizeBytes,
            sizeDiff = suppliedSnapshot?.sizeDiff ?: fetchedMeta?.sizeDiff,
            isMinor = suppliedSnapshot?.isMinor ?: fetchedMeta?.isMinor ?: false,
            isNewPage = suppliedSnapshot?.isNewPage ?: fetchedMeta?.isNewPage ?: false,
            tags = suppliedSnapshot?.tags?.ifEmpty { fetchedMeta?.tags.orEmpty() } ?: fetchedMeta?.tags.orEmpty()
        )

        val summary = WikiPageSummary(
            pageId = parse.pageId,
            title = canonicalTitle,
            displayTitle = parse.displayTitle.ifBlank { canonicalTitle },
            namespace = nsId,
            categories = parse.categories,
            hiddenCategories = parse.hiddenCategories,
            revId = resolvedSnapshot.revId
        )

        val rawSections = parsedPage.tocSections.ifEmpty { parse.sections }
        val effectiveTocSections = parsedPage.tocMaxLevel?.let { maxLvl ->
            rawSections.filter { it.htmlLevel <= maxLvl }.ifEmpty { rawSections }
        } ?: rawSections

        LoadedArticle(
            summary = summary,
            namespace = ns,
            sections = effectiveTocSections,
            leadBlocks = parsedPage.leadBlocks,
            parsedSections = parsedPage.sections,
            navboxes = parsedPage.navboxes,
            footnotes = parsedPage.footnotes,
            anchorTargets = parsedPage.anchorTargets,
            tocMaxLevel = parsedPage.tocMaxLevel,
            revisionSnapshot = resolvedSnapshot
        )
    }

    suspend fun fetchRandomTitle(): String? =
        api.fetchRandomTitles(1).firstOrNull()

    suspend fun fetchRandomKeywords(limit: Int = 10): List<String> =
        runCatching {
            api.fetchRandomTitles(limit + 6)
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.contains("/") && it.length <= 20 }
                .distinct()
                .take(limit)
        }.getOrDefault(emptyList())

    /**
     * Samples official Touhou works across 分类:官方游戏, 分类:官方出版物, and 分类:官方音乐CD
     * so the top Exhibition Carousel extends beyond the 2-4 static homepage highlights.
     */
    suspend fun fetchOfficialExhibitionWorks(
        count: Int = 7,
        excludeTitles: Set<String> = emptySet()
    ): List<Pair<String, WikiPageSummary>> = coroutineScope {
        runCatching {
            val gamesDef = async { getCachedCategoryTitles("官方游戏", limit = 100) }
            val booksDef = async { getCachedCategoryTitles("官方出版物", limit = 100) }
            val cdsDef = async { getCachedCategoryTitles("官方音乐CD", limit = 100) }

            val labeledPool = buildList {
                gamesDef.await().forEach { if (isSafeDiscoveryTitle(it)) add("官方游戏" to it) }
                booksDef.await().forEach { if (isSafeDiscoveryTitle(it)) add("官方出版物" to it) }
                cdsDef.await().forEach { if (isSafeDiscoveryTitle(it)) add("官方音乐CD" to it) }
            }.distinctBy { it.second }

            val eligible = labeledPool.filterNot { it.second in excludeTitles }.ifEmpty { labeledPool }
            val pickedPairs = eligible.shuffled().take((count * 2).coerceAtMost(18))
            if (pickedPairs.isEmpty()) return@runCatching emptyList()

            val badgeByTitle = pickedPairs.associate { it.second to it.first }
            val summaries = api.fetchPageSummaries(pickedPairs.map { it.second }, thumbSize = 720)
            val withArt = summaries.filter { !it.thumbnailUrl.isNullOrBlank() }.shuffled()
            val withoutArt = summaries.filter { it.thumbnailUrl.isNullOrBlank() }.shuffled()
            (withArt + withoutArt)
                .distinctBy { it.title }
                .take(count)
                .map { s -> (badgeByTitle[s.title] ?: "官方作品") to s }
        }.getOrDefault(emptyList())
    }

    /**
     * Fetches a wide-spectrum lazy-loaded discovery batch for the Home exploration stream,
     * combining uniform MediaWiki random pages with rotating THBWiki category samples so
     * users continually discover diverse characters, music, works, circles, and lore.
     */
    suspend fun fetchHomeDiscoveryBatch(
        count: Int = 6,
        excludeTitles: Set<String> = emptySet()
    ): List<WikiPageSummary> = coroutineScope {
        runCatching {
            val randomDef = async {
                runCatching {
                    api.fetchRandomTitles(limit = (count * 3).coerceAtMost(20))
                }.getOrDefault(emptyList())
            }
            val catDef = async {
                val chosenCats = discoveryCategoryPool.shuffled().take(2)
                chosenCats.flatMap { cat ->
                    getCachedCategoryTitles(cat, limit = 180)
                        .filter { isSafeDiscoveryTitle(it) && it !in excludeTitles }
                        .shuffled()
                        .take(4)
                }
            }
            val candidates = (randomDef.await() + catDef.await())
                .map { it.trim() }
                .filter { isSafeDiscoveryTitle(it) && it !in excludeTitles }
                .distinct()
                .shuffled()
                .take(24)
            if (candidates.isEmpty()) return@runCatching emptyList()
            val summaries = api.fetchPageSummaries(candidates, thumbSize = 720)
                .filter { it.title !in excludeTitles && isSafeDiscoveryTitle(it.title) }
            val withArt = summaries.filter { !it.thumbnailUrl.isNullOrBlank() }.shuffled()
            val withoutArt = summaries.filter { it.thumbnailUrl.isNullOrBlank() && it.description.isNotBlank() }.shuffled()
            (withArt + withoutArt).distinctBy { it.title }.take(count)
        }.getOrDefault(emptyList())
    }

    suspend fun searchPrefix(prefix: String): List<String> =
        api.searchPrefix(prefix, limit = 10)

    private val smwPropertyValuesCache = java.util.concurrent.ConcurrentHashMap<String, List<String>>()
    private val subjectSemanticPropsCache =
        java.util.concurrent.ConcurrentHashMap<String, List<cc.thbwiki.reader.data.model.SubjectSemanticProperty>>()

    suspend fun searchFullText(
        query: String,
        offset: Int = 0,
        namespaces: String = "0|506|508|512",
        titleOnly: Boolean = false
    ): List<SearchResultItem> {
        if (offset == 0 && query.isNotBlank()) {
            dao.upsertSearchQuery(SearchHistoryEntity(query.trim(), System.currentTimeMillis()))
        }
        val raw = api.searchFullText(
            query = query,
            offset = offset,
            limit = 20,
            namespaces = namespaces,
            titleOnly = titleOnly
        )
        if (raw.isEmpty()) return emptyList()
        val summaries = runCatching {
            api.fetchPageSummaries(raw.take(15).map { it.title }, thumbSize = 240)
        }.getOrDefault(emptyList()).associateBy { it.title }
        return raw.map { item ->
            val s = summaries[item.title]
            item.copy(
                description = s?.description.orEmpty(),
                thumbnailUrl = s?.thumbnailUrl,
                thumbnailContentRating = s?.thumbnailContentRating ?: ContentRatingLevel.NONE
            )
        }
    }

    suspend fun executeSmwSearch(spec: cc.thbwiki.reader.data.model.SmwQuerySpec): cc.thbwiki.reader.data.model.SmwQueryResponse {
        val askQuery = spec.toAskQueryString()
        if (askQuery.isBlank()) {
            return cc.thbwiki.reader.data.model.SmwQueryResponse(
                items = emptyList(),
                nextOffset = null,
                queryTimeSec = null,
                rawAskQuery = ""
            )
        }
        return api.executeSmwAsk(askQuery)
    }

    suspend fun browseSmwProperties(search: String = "", limit: Int = 40): List<String> {
        return runCatching { api.browseSmwProperties(search, limit) }.getOrDefault(emptyList())
    }

    suspend fun browseSmwPropertyValues(
        property: String,
        search: String = "",
        limit: Int = 24
    ): List<String> {
        val cacheKey = "${property.trim()}|${search.trim().lowercase()}"
        smwPropertyValuesCache[cacheKey]?.let { return it }
        val fetched = runCatching {
            api.browseSmwPropertyValues(property, search, limit)
        }.getOrDefault(emptyList())
        if (fetched.isNotEmpty() && smwPropertyValuesCache.size < 120) {
            smwPropertyValuesCache[cacheKey] = fetched
        }
        return fetched
    }

    suspend fun fetchSubjectSemanticProperties(
        title: String
    ): List<cc.thbwiki.reader.data.model.SubjectSemanticProperty> {
        val key = title.trim().substringBefore("#")
        if (key.isBlank()) return emptyList()
        subjectSemanticPropsCache[key]?.let { return it }
        val fetched = runCatching {
            api.fetchSubjectSemanticProperties(key)
        }.getOrDefault(emptyList())
        if (subjectSemanticPropsCache.size < 80) {
            subjectSemanticPropsCache[key] = fetched
        }
        return fetched
    }

    suspend fun loadExploreCategory(tabIndex: Int): List<WikiPageSummary> {
        return loadExploreCategoryPage(tabIndex, continueToken = null).first
    }

    suspend fun loadExploreCategoryPage(
        tabIndex: Int,
        continueToken: String? = null,
        limit: Int = 24
    ): Pair<List<WikiPageSummary>, String?> {
        return when (tabIndex) {
            0 -> api.fetchCategoryMembersWithSummaries("官方角色", limit = limit, continueToken = continueToken, thumbSize = 320)
            1 -> api.fetchCategoryMembersWithSummaries("官方游戏", limit = limit, continueToken = continueToken, thumbSize = 320)
            2 -> api.fetchCategoryMembersWithSummaries("原曲", limit = limit, continueToken = continueToken, thumbSize = 320)
            3 -> api.fetchCategoryMembersWithSummaries("官方出版物", limit = limit, continueToken = continueToken, thumbSize = 320)
            4 -> api.fetchNamespacePagesWithSummaries(508, limit = limit, continueToken = continueToken, thumbSize = 320)
            5 -> api.fetchNamespacePagesWithSummaries(512, limit = limit, continueToken = continueToken, thumbSize = 320)
            6 -> api.fetchCategoryMembersWithSummaries("同人社团", limit = limit, continueToken = continueToken, thumbSize = 320)
            else -> api.fetchCategoryMembersWithSummaries("同人专辑", limit = limit, continueToken = continueToken, thumbSize = 320)
        }
    }

    suspend fun searchExploreCategory(
        tabIndex: Int,
        query: String,
        limit: Int = 24
    ): List<WikiPageSummary> {
        val clean = query.trim()
        if (clean.isBlank()) return emptyList()
        val titles = when (tabIndex) {
            0 -> api.searchInScope(clean, categoryName = "官方角色", limit = limit)
            1 -> api.searchInScope(clean, categoryName = "官方游戏", limit = limit)
            2 -> api.searchInScope(clean, categoryName = "原曲", limit = limit)
            3 -> api.searchInScope(clean, categoryName = "官方出版物", limit = limit)
            4 -> api.searchInScope(clean, namespaceId = 508, limit = limit)
            5 -> api.searchInScope(clean, namespaceId = 512, limit = limit)
            6 -> api.searchInScope(clean, categoryName = "同人社团", limit = limit)
            else -> api.searchInScope(clean, categoryName = "同人专辑", limit = limit)
        }
        if (titles.isEmpty()) return emptyList()
        return api.fetchPageSummaries(titles.distinct(), thumbSize = 360)
    }

    /**
     * Loads a full article using namespace-aware routing and whole-page caching:
     * - NS 506 (附带文档), NS 508 (游戏对话), NS 512 (歌词): Server `action=parse` HTML pipeline first
     *   (reusing unified `table.tt-table` parsing for lists, notices, scene figures, Ruby, footnotes,
     *   behavior switches, and `jaw`/`zhw`), falling back to hardened [WikiDslParsers] only on failure.
     * - NS 14 (分类): Falls back to native `list=categorymembers` directory view when `action=parse`
     *   returns `missingtitle` for a bodyless category that still contains subcategories or pages.
     * - NS 0 & others: Concurrent page summary + full-page `action=parse` + SMW properties -> Jsoup AST.
     */
    suspend fun loadArticle(
        rawTitle: String,
        forceRefresh: Boolean = false,
        extraQueryParams: Map<String, String> = emptyMap()
    ): LoadedArticle = coroutineScope {
        val targetRef = WikiTargetRef.parse(rawTitle)
        val requestedTitle = targetRef.pageTitle.ifBlank { rawTitle.trim() }
        val explicitFragment = targetRef.fragment
        val mergedQueryParams = WikiQueryParams.sanitizeApiParseExtraParams(
            targetRef.queryParams + extraQueryParams
        )
        val hasDynamicQuery = mergedQueryParams.isNotEmpty()

        // Generic interception for MediaWiki Special:RandomInCategory / 特殊:分类内随机/<Category>
        // and Special:Random / 特殊:随机页面 (THBWiki blocks direct Special: scrape with HTTP 468).
        val randomSpecial = parseRandomSpecialTarget(requestedTitle)

        // Dynamic `#urlget` pages MUST bypass static article cache reads/writes so parameterized states
        // never hit or pollute the parameterless static cache.
        if (randomSpecial == null && !hasDynamicQuery) {
            if (forceRefresh) {
                evictArticleCache(requestedTitle)
            } else {
                getCachedArticle(requestedTitle)?.let { cached ->
                    recordHistory(cached.summary)
                    return@coroutineScope cached.copy(
                        initialAnchor = explicitFragment ?: cached.summary.redirectFragment
                    )
                }
            }
        }

        val (title, randomCategory) = if (randomSpecial != null) {
            val picked = pickRandomPageForSpecial(randomSpecial)
                ?: throw IllegalStateException(
                    if (randomSpecial.isNotBlank()) "分类「$randomSpecial」内暂无可抽取词条"
                    else "暂无可抽取的随机词条"
                )
            picked to randomSpecial
        } else {
            requestedTitle to null
        }

        // Decoupled Family A fast-path: bypass 5,000-row `#urlget` HTML generation for event-works directories
        cc.thbwiki.reader.data.directory.eventworks.EventWorksDirectoryPlugin.tryLoadNativeArticle(
            requestedTitle = title,
            queryParams = mergedQueryParams,
            explicitFragment = explicitFragment,
            api = api
        )?.let { nativeEventArticle ->
            if (!hasDynamicQuery) {
                putCachedArticle(nativeEventArticle.summary.title, nativeEventArticle)
            }
            recordHistory(nativeEventArticle.summary)
            return@coroutineScope nativeEventArticle
        }

        val guessedNsId = guessNamespaceFromTitle(title)
        val isLikelyCategory = guessedNsId == 14

        // Overlap summary + full-page parse + SMW in a single RTT across all namespaces (including TT NS 506/508/512)
        val summaryDeferred = async {
            runCatching { api.fetchPageSummaries(listOf(title), thumbSize = 600).firstOrNull() }.getOrNull()
        }
        val speculativeParseDeferred: Deferred<Result<ThbWikiApiClient.FullPageParseResponse>> =
            async { runCatching { api.fetchFullPageParse(title, extraQueryParams = mergedQueryParams) } }
        val speculativeSmwDeferred: Deferred<List<SmwProperty>> =
            async { api.fetchSmwProperties(title) }
        val speculativeCatDeferred: Deferred<CategoryMembersPage?>? =
            if (isLikelyCategory) {
                async { runCatching { api.fetchCategoryMembersDetailed(title) }.getOrNull() }
            } else null

        val initialSummary = summaryDeferred.await()
        val resolvedTitle = initialSummary?.title ?: title
        val ns = WikiNamespace.fromId(
            initialSummary?.namespace ?: guessedNsId
        )

        val result = when (ns) {
            WikiNamespace.DIALOGUE,
            WikiNamespace.LYRICS,
            WikiNamespace.OMAKETXT -> loadTtNamespaceArticleWithFallback(
                resolvedTitle = resolvedTitle,
                requestedTitle = title,
                explicitFragment = explicitFragment,
                initialSummary = initialSummary,
                ns = ns,
                extraQueryParams = mergedQueryParams,
                speculativeParseDeferred = speculativeParseDeferred,
                speculativeSmwDeferred = speculativeSmwDeferred,
                speculativeCatDeferred = speculativeCatDeferred
            )
            else -> loadStandardArticle(
                resolvedTitle = resolvedTitle,
                requestedTitle = title,
                explicitFragment = explicitFragment,
                initialSummary = initialSummary,
                ns = ns,
                extraQueryParams = mergedQueryParams,
                speculativeParseDeferred = speculativeParseDeferred,
                speculativeSmwDeferred = speculativeSmwDeferred,
                speculativeCatDeferred = speculativeCatDeferred
            )
        }.let { loaded ->
            loaded.copy(
                randomSourceCategory = randomCategory ?: loaded.randomSourceCategory,
                activeQueryParams = mergedQueryParams
            )
        }

        // Cache whole article under canonical title ONLY for static parameterless pages (skip empty talk
        // pages and dynamic `#urlget` parameterized states so static caches are never polluted).
        if (!result.isEmptyTalkPage) {
            if (!hasDynamicQuery) {
                val cacheEntry = result.copy(
                    initialAnchor = null,
                    randomSourceCategory = null,
                    activeQueryParams = emptyMap()
                )
                putCachedArticle(result.summary.title, cacheEntry)
                if (randomCategory == null && !requestedTitle.equals(result.summary.title, ignoreCase = true)) {
                    putCachedArticle(requestedTitle, cacheEntry)
                }
            }
            recordHistory(result.summary)
        }
        result
    }

    private suspend fun loadTtNamespaceArticleWithFallback(
        resolvedTitle: String,
        requestedTitle: String,
        explicitFragment: String?,
        initialSummary: WikiPageSummary?,
        ns: WikiNamespace,
        extraQueryParams: Map<String, String> = emptyMap(),
        speculativeParseDeferred: Deferred<Result<ThbWikiApiClient.FullPageParseResponse>>?,
        speculativeSmwDeferred: Deferred<List<SmwProperty>>?,
        speculativeCatDeferred: Deferred<CategoryMembersPage?>?
    ): LoadedArticle {
        val primaryResult = try {
            Result.success(
                loadStandardArticle(
                    resolvedTitle = resolvedTitle,
                    requestedTitle = requestedTitle,
                    explicitFragment = explicitFragment,
                    initialSummary = initialSummary,
                    ns = ns,
                    extraQueryParams = extraQueryParams,
                    speculativeParseDeferred = speculativeParseDeferred,
                    speculativeSmwDeferred = speculativeSmwDeferred,
                    speculativeCatDeferred = speculativeCatDeferred
                )
            )
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }

        val parsedArticle = primaryResult.getOrNull()
        val hasRenderableContent = parsedArticle != null && (
            parsedArticle.leadBlocks.isNotEmpty() ||
                parsedArticle.parsedSections.any { it.blocks.isNotEmpty() }
            )
        if (hasRenderableContent) {
            return parsedArticle!!
        }

        // Only fall back to hardened raw wikitext DSL parser when server action=parse fails or yields no blocks
        val fallback = runCatching {
            loadDslFallbackArticle(
                resolvedTitle = resolvedTitle,
                explicitFragment = explicitFragment,
                initialSummary = initialSummary,
                ns = ns
            )
        }.getOrNull()
        if (fallback != null) {
            return fallback
        }

        return parsedArticle ?: throw primaryResult.exceptionOrNull()!!
    }

    private suspend fun loadDslFallbackArticle(
        resolvedTitle: String,
        explicitFragment: String?,
        initialSummary: WikiPageSummary?,
        ns: WikiNamespace
    ): LoadedArticle? {
        val (realTitle, raw) = api.fetchRawWikitext(resolvedTitle)
        return when (ns) {
            WikiNamespace.DIALOGUE -> {
                if (!WikiDslParsers.isDialogueDsl(raw)) return null
                val summary = (initialSummary ?: WikiPageSummary(title = realTitle, namespace = 508))
                    .copy(title = realTitle, displayTitle = realTitle.removePrefix("游戏对话:"))
                val doc = withContext(Dispatchers.Default) {
                    WikiDslParsers.parseDialogue(summary.displayTitle, raw)
                }
                LoadedArticle(
                    summary = summary,
                    namespace = ns,
                    dialogueDoc = doc,
                    initialAnchor = explicitFragment ?: initialSummary?.redirectFragment
                )
            }
            WikiNamespace.LYRICS -> {
                if (!WikiDslParsers.isLyricsDsl(raw)) return null
                val summary = (initialSummary ?: WikiPageSummary(title = realTitle, namespace = 512))
                    .copy(title = realTitle, displayTitle = realTitle.removePrefix("歌词:"))
                val doc = withContext(Dispatchers.Default) {
                    WikiDslParsers.parseLyrics(summary.displayTitle, raw)
                }
                LoadedArticle(
                    summary = summary,
                    namespace = ns,
                    lyricsDoc = doc,
                    initialAnchor = explicitFragment ?: initialSummary?.redirectFragment
                )
            }
            WikiNamespace.OMAKETXT -> {
                if (!WikiDslParsers.isOmakeDsl(raw)) return null
                val summary = (initialSummary ?: WikiPageSummary(title = realTitle, namespace = 506))
                    .copy(title = realTitle, displayTitle = realTitle.removePrefix("附带文档:"))
                val doc = withContext(Dispatchers.Default) {
                    WikiDslParsers.parseOmake(summary.displayTitle, raw)
                }
                LoadedArticle(
                    summary = summary,
                    namespace = ns,
                    omakeDoc = doc,
                    initialAnchor = explicitFragment ?: initialSummary?.redirectFragment
                )
            }
            else -> null
        }
    }

    /**
     * Parses MediaWiki random special page targets:
     * - `特殊:分类内随机/<Category>` or `Special:RandomInCategory/<Category>` -> returns `<Category>`
     * - `特殊:随机页面` or `Special:Random` -> returns `""` (site-wide random)
     * - Anything else -> returns `null`
     */
    private fun parseRandomSpecialTarget(rawTitle: String): String? {
        val normalized = rawTitle.trim().replace('_', ' ')
        val randomInCatPrefixes = listOf(
            "特殊:分类内随机/",
            "特殊:随机分类内页面/",
            "Special:RandomInCategory/",
            "Special:Randomincategory/"
        )
        for (prefix in randomInCatPrefixes) {
            if (normalized.startsWith(prefix, ignoreCase = true)) {
                val cat = normalized.substring(prefix.length).trim().trim('/')
                if (cat.isNotBlank()) return cat
            }
        }
        if (normalized.equals("特殊:随机页面", ignoreCase = true) ||
            normalized.equals("Special:Random", ignoreCase = true) ||
            normalized.equals("Special:RandomPage", ignoreCase = true)
        ) {
            return ""
        }
        return null
    }

    private suspend fun pickRandomPageForSpecial(categoryName: String): String? {
        if (categoryName.isBlank()) {
            return api.fetchRandomTitles(1).firstOrNull()
        }
        val pool = getCachedCategoryTitles(categoryName, limit = 500)
        if (pool.isEmpty()) return null
        val recent = recentRandomDraws.getOrPut(categoryName) { ArrayDeque() }
        val candidates = pool.filterNot { it in recent }.ifEmpty {
            recent.clear()
            pool
        }
        val picked = candidates.random()
        recent.addLast(picked)
        val maxRemember = (pool.size / 2).coerceIn(1, 24)
        while (recent.size > maxRemember) {
            recent.removeFirst()
        }
        return picked
    }

    private suspend fun loadStandardArticle(
        resolvedTitle: String,
        requestedTitle: String,
        explicitFragment: String?,
        initialSummary: WikiPageSummary?,
        ns: WikiNamespace,
        extraQueryParams: Map<String, String> = emptyMap(),
        speculativeParseDeferred: Deferred<Result<ThbWikiApiClient.FullPageParseResponse>>? = null,
        speculativeSmwDeferred: Deferred<List<SmwProperty>>? = null,
        speculativeCatDeferred: Deferred<CategoryMembersPage?>? = null
    ): LoadedArticle = coroutineScope {
        val isCategoryRequest = ns.id == 14 ||
            resolvedTitle.startsWith("分类:") ||
            resolvedTitle.startsWith("Category:", ignoreCase = true) ||
            requestedTitle.startsWith("分类:") ||
            requestedTitle.startsWith("Category:", ignoreCase = true)

        val parse = try {
            speculativeParseDeferred?.await()?.getOrThrow()
                ?: api.fetchFullPageParse(resolvedTitle, extraQueryParams = extraQueryParams)
        } catch (e: MediaWikiApiException) {
            if (isCategoryRequest && e.code.equals("missingtitle", ignoreCase = true)) {
                val normalizedCatTitle = when {
                    resolvedTitle.startsWith("分类:") -> resolvedTitle
                    resolvedTitle.startsWith("Category:", ignoreCase = true) ->
                        "分类:${resolvedTitle.substring(9).trim()}"
                    requestedTitle.startsWith("分类:") -> requestedTitle
                    requestedTitle.startsWith("Category:", ignoreCase = true) ->
                        "分类:${requestedTitle.substring(9).trim()}"
                    else -> "分类:$resolvedTitle"
                }
                val catMembers = speculativeCatDeferred?.await()
                    ?: runCatching { api.fetchCategoryMembersDetailed(normalizedCatTitle) }.getOrNull()
                if (catMembers != null && (
                        catMembers.subcategories.isNotEmpty() ||
                            catMembers.pages.isNotEmpty() ||
                            catMembers.files.isNotEmpty()
                        )
                ) {
                    speculativeSmwDeferred?.cancel()
                    val catShortName = normalizedCatTitle.removePrefix("分类:").removePrefix("Category:")
                    val countSummary = buildList {
                        if (catMembers.subcategories.isNotEmpty()) add("${catMembers.subcategories.size} 个子分类")
                        if (catMembers.pages.isNotEmpty()) {
                            add("${catMembers.pages.size}${if (catMembers.nextContinue != null) "+" else ""} 篇词条")
                        }
                        if (catMembers.files.isNotEmpty()) add("${catMembers.files.size} 个媒体文件")
                    }.joinToString(" · ")
                    val summary = (initialSummary ?: WikiPageSummary(
                        title = normalizedCatTitle,
                        displayTitle = normalizedCatTitle,
                        namespace = WikiNamespace.CATEGORY.id
                    )).copy(
                        title = normalizedCatTitle,
                        displayTitle = normalizedCatTitle,
                        namespace = WikiNamespace.CATEGORY.id,
                        description = countSummary.ifBlank { "分类「$catShortName」成员索引" }
                    )
                    return@coroutineScope LoadedArticle(
                        summary = summary,
                        namespace = WikiNamespace.CATEGORY,
                        leadBlocks = listOf(
                            WikiBlock.Callout(
                                title = "分类成员浏览",
                                text = "分类「$catShortName」尚未撰写说明正文，已自动载入该分类下的子分类与词条索引。",
                                tone = "info"
                            )
                        ),
                        categoryMembers = catMembers,
                        initialAnchor = explicitFragment ?: initialSummary?.redirectFragment
                    )
                }
            }
            val isTalkMissing = e.code.equals("missingtitle", ignoreCase = true) && (
                WikiNamespaceMapper.isTalkTitle(resolvedTitle) ||
                    WikiNamespaceMapper.isTalkTitle(requestedTitle) ||
                    WikiNamespaceMapper.isTalkNamespace(ns.id)
                )
            if (isTalkMissing) {
                speculativeSmwDeferred?.cancel()
                speculativeCatDeferred?.cancel()
                val pair = WikiNamespaceMapper.resolvePair(resolvedTitle)
                    ?: WikiNamespaceMapper.resolvePair(requestedTitle)
                val talkTitle = pair?.talkTitle ?: resolvedTitle
                val talkNsId = pair?.talkNamespaceId ?: WikiNamespaceMapper.resolveNamespaceId(talkTitle)
                val isFlowDefault = pair?.isFlowDefaultTalk
                    ?: WikiNamespaceMapper.isFlowDefaultTalkNamespace(talkNsId)
                val summary = WikiPageSummary(
                    pageId = 0,
                    title = talkTitle,
                    displayTitle = talkTitle,
                    namespace = talkNsId,
                    description = "暂无讨论记录"
                )
                return@coroutineScope LoadedArticle(
                    summary = summary,
                    namespace = WikiNamespace.fromId(talkNsId),
                    isEmptyTalkPage = true,
                    isFlowDefaultTalkNamespace = isFlowDefault
                )
            }
            throw e
        }
        val canonicalTitle = parse.title.ifBlank { resolvedTitle }
        val sameAsRequested = canonicalTitle.equals(requestedTitle.replace('_', ' '), ignoreCase = true)

        val smwDeferred = if (speculativeSmwDeferred != null && sameAsRequested) {
            speculativeSmwDeferred
        } else {
            speculativeSmwDeferred?.cancel()
            async { api.fetchSmwProperties(canonicalTitle) }
        }

        val isCategory = ns.id == 14 ||
            canonicalTitle.startsWith("分类:") ||
            canonicalTitle.startsWith("Category:", ignoreCase = true)
        val catDeferred = if (isCategory) {
            if (speculativeCatDeferred != null && sameAsRequested) {
                speculativeCatDeferred
            } else {
                speculativeCatDeferred?.cancel()
                async { runCatching { api.fetchCategoryMembersDetailed(canonicalTitle) }.getOrNull() }
            }
        } else {
            speculativeCatDeferred?.cancel()
            null
        }

        val chartsDeferred: Deferred<Map<String, WikiBlock.StatChart>>? = if (parse.html.contains("srf-jqplot")) {
            async {
                runCatching {
                    val headHtml = api.fetchPageHeadHtml(canonicalTitle)
                    withContext(Dispatchers.Default) {
                        api.parseJqPlotCharts(headHtml).associateBy { it.chartId }
                    }
                }.getOrDefault(emptyMap())
            }
        } else null

        val mergedCategories = parse.categories.ifEmpty { initialSummary?.categories.orEmpty() }
        val disambigDeferred = if (
            cc.thbwiki.reader.data.parser.templates.disambiguation.DisambiguationParser
                .isDisambiguationPage(mergedCategories, parse.html)
        ) {
            async {
                runCatching {
                    val renderedHtml = api.fetchRenderedPageHtml(canonicalTitle)
                    withContext(Dispatchers.Default) {
                        cc.thbwiki.reader.data.parser.templates.disambiguation.DisambiguationParser
                            .parseRenderedHtml(renderedHtml)
                    }
                }.getOrNull()
            }
        } else null

        val chartsById = chartsDeferred?.await().orEmpty()
        val parsedPage = WikiHtmlParser.parse(
            html = parse.html,
            apiSections = parse.sections,
            chartsById = chartsById,
            queryParams = extraQueryParams
        )
        val smw = smwDeferred.await()
        val catMembers = catDeferred?.await()
        val disambigBlock = disambigDeferred?.await()

        val finalLeadBlocks = if (disambigBlock != null) {
            listOf(disambigBlock) + parsedPage.leadBlocks
        } else {
            parsedPage.leadBlocks
        }
        val finalAnchorTargets = if (disambigBlock != null && parsedPage.anchorTargets.isNotEmpty()) {
            parsedPage.anchorTargets.mapValues { (_, target) ->
                if (target is WikiAnchorTarget.LeadBlock) {
                    target.copy(blockIndex = target.blockIndex + 1)
                } else {
                    target
                }
            }
        } else {
            parsedPage.anchorTargets
        }

        val effectiveRevId = if ((initialSummary?.revId ?: 0L) > 0L) initialSummary!!.revId else parse.revId
        val resolvedNsId = initialSummary?.namespace
            ?: WikiNamespaceMapper.resolveNamespaceId(canonicalTitle)
        val detectedThumbRating = resolveThumbnailContentRating(
            initialFileRating = initialSummary?.thumbnailContentRating ?: ContentRatingLevel.NONE,
            thumbnailUrl = initialSummary?.thumbnailUrl,
            originalUrl = initialSummary?.originalImageUrl,
            namespaceId = resolvedNsId,
            categories = mergedCategories + parse.hiddenCategories,
            allBlocks = finalLeadBlocks + parsedPage.sections.flatMap { it.blocks }
        )
        val summary = (initialSummary ?: WikiPageSummary(
            pageId = parse.pageId,
            title = canonicalTitle,
            displayTitle = parse.displayTitle,
            namespace = resolvedNsId,
            thumbnailContentRating = detectedThumbRating,
            categories = mergedCategories,
            hiddenCategories = parse.hiddenCategories,
            revId = effectiveRevId
        )).copy(
            pageId = if ((initialSummary?.pageId ?: 0) > 0) initialSummary!!.pageId else parse.pageId,
            title = canonicalTitle,
            displayTitle = parse.displayTitle,
            namespace = resolvedNsId,
            thumbnailContentRating = detectedThumbRating,
            categories = mergedCategories,
            hiddenCategories = parse.hiddenCategories,
            revId = effectiveRevId,
            redirectedFrom = if (!requestedTitle.equals(canonicalTitle, ignoreCase = true)) requestedTitle else null
        )

        val rawSections = parsedPage.tocSections.ifEmpty { parse.sections }
        val effectiveTocSections = parsedPage.tocMaxLevel?.let { maxLvl ->
            rawSections.filter { it.htmlLevel <= maxLvl }.ifEmpty { rawSections }
        } ?: rawSections

        LoadedArticle(
            summary = summary,
            namespace = ns,
            sections = effectiveTocSections,
            leadBlocks = finalLeadBlocks,
            parsedSections = parsedPage.sections,
            navboxes = parsedPage.navboxes,
            footnotes = parsedPage.footnotes,
            anchorTargets = finalAnchorTargets,
            smwProperties = smw,
            categoryMembers = catMembers,
            initialAnchor = explicitFragment ?: initialSummary?.redirectFragment ?: parse.redirectFragment,
            tocMaxLevel = parsedPage.tocMaxLevel
        )
    }

    private fun resolveThumbnailContentRating(
        initialFileRating: ContentRatingLevel,
        thumbnailUrl: String?,
        originalUrl: String?,
        namespaceId: Int,
        categories: List<String>,
        allBlocks: List<WikiBlock>
    ): ContentRatingLevel {
        if (initialFileRating.isRestricted) return initialFileRating
        if (namespaceId == WikiNamespace.FILE.id) {
            for (cat in categories) {
                when {
                    cat.equals("R18G文件", ignoreCase = true) || cat.equals("R-18G文件", ignoreCase = true) ->
                        return ContentRatingLevel.R18G
                    cat.equals("R18文件", ignoreCase = true) || cat.equals("R-18文件", ignoreCase = true) ->
                        return ContentRatingLevel.R18
                    cat.equals("R15文件", ignoreCase = true) || cat.equals("R-15文件", ignoreCase = true) ->
                        return ContentRatingLevel.R15
                }
            }
        }
        fun normalizeMediaFileName(rawUrl: String?): String {
            if (rawUrl.isNullOrBlank()) return ""
            val clean = rawUrl.substringBefore("?").substringAfterLast("/")
            val decoded = runCatching { java.net.URLDecoder.decode(clean, "UTF-8") }.getOrDefault(clean)
            // Strip MediaWiki thumb width prefixes like `200px-` or `420px-`
            return decoded
                .replace(Regex("^\\d+px-", RegexOption.IGNORE_CASE), "")
                .replace(' ', '_')
                .lowercase()
        }
        val candidates = listOfNotNull(thumbnailUrl, originalUrl)
            .map { normalizeMediaFileName(it) }
            .filter { it.isNotBlank() }
            .distinct()
        if (candidates.isEmpty()) return ContentRatingLevel.NONE

        fun matchesCandidate(url: String?): Boolean {
            val normalized = normalizeMediaFileName(url)
            if (normalized.isBlank()) return false
            return candidates.any { cand ->
                normalized == cand || normalized.contains(cand) || cand.contains(normalized)
            }
        }

        fun inspectGalleryImage(img: cc.thbwiki.reader.data.model.GalleryImage): ContentRatingLevel? {
            if (!img.contentRating.isRestricted) return null
            if (matchesCandidate(img.thumbnailUrl) || matchesCandidate(img.fullUrl)) {
                return img.contentRating
            }
            return null
        }

        for (block in allBlocks) {
            when (block) {
                is WikiBlock.Infobox -> {
                    if (block.imageContentRating.isRestricted && matchesCandidate(block.imageUrl)) {
                        return block.imageContentRating
                    }
                }
                is WikiBlock.ImageFigure -> {
                    inspectGalleryImage(block.image)?.let { return it }
                }
                is WikiBlock.Gallery -> {
                    block.items.firstNotNullOfOrNull { inspectGalleryImage(it) }?.let { return it }
                }
                is WikiBlock.MultiImageRow -> {
                    block.items.firstNotNullOfOrNull { inspectGalleryImage(it) }?.let { return it }
                }
                is WikiBlock.MediaShowcase -> {
                    block.images.firstNotNullOfOrNull { inspectGalleryImage(it) }?.let { return it }
                }
                is WikiBlock.WorkCard -> {
                    if (block.coverContentRating.isRestricted && matchesCandidate(block.coverUrl)) {
                        return block.coverContentRating
                    }
                }
                is WikiBlock.VolumeInfoCatalog -> {
                    block.volumes.firstNotNullOfOrNull { vol ->
                        vol.coverImage?.let { inspectGalleryImage(it) }
                    }?.let { return it }
                }
                is WikiBlock.DataTable -> {
                    for (row in block.rows) {
                        for (cell in row) {
                            cell.images.firstNotNullOfOrNull { inspectGalleryImage(it) }?.let { return it }
                        }
                    }
                }
                else -> Unit
            }
        }
        return ContentRatingLevel.NONE
    }

    suspend fun loadComments(
        pageId: Int,
        forceRefresh: Boolean = false
    ): Pair<List<FlowThreadComment>, List<FlowThreadComment>> =
        api.fetchFlowThreadComments(pageId, bypassCache = forceRefresh)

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
        } catch (e: kotlinx.coroutines.CancellationException) {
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
        } catch (e: kotlinx.coroutines.CancellationException) {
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
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    private val flowAuthorBadgeCache =
        java.util.concurrent.ConcurrentHashMap<String, cc.thbwiki.reader.data.parser.templates.flow.FlowAuthorBadge>()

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
    ): Result<cc.thbwiki.reader.data.parser.templates.flow.FlowTopicPageResult> =
        withContext(Dispatchers.Default) {
            try {
                val json = api.fetchFlowTopicListJson(
                    boardPage = boardPage,
                    offset = offset,
                    offsetId = offsetId,
                    sortBy = sortBy,
                    limit = limit
                )
                val parsed = cc.thbwiki.reader.data.parser.templates.flow.FlowTopicListJsonParser.parse(json)
                val allAuthors = cc.thbwiki.reader.data.parser.templates.flow.FlowTopicListJsonParser
                    .collectNonAnonymousAuthors(parsed.topics)
                val missingAuthors = allAuthors.filter { !flowAuthorBadgeCache.containsKey(it) }
                if (missingAuthors.isNotEmpty()) {
                    // Chunk in groups of 25 to keep GET URL length compact
                    for (chunk in missingAuthors.chunked(25)) {
                        runCatching {
                            val html = api.fetchFlowAuthorBadgesHtml(chunk)
                            if (!html.isNullOrBlank()) {
                                val resolved = cc.thbwiki.reader.data.parser.templates.flow.FlowTopicListJsonParser
                                    .parseAuthorBadgesHtml(html, chunk)
                                resolved.forEach { (name, badge) ->
                                    flowAuthorBadgeCache[name] = badge
                                }
                            }
                        }
                    }
                }
                val enrichedTopics = cc.thbwiki.reader.data.parser.templates.flow.FlowTopicListJsonParser
                    .enrichTopicsWithAuthorBadges(parsed.topics, flowAuthorBadgeCache)
                Result.success(parsed.copy(topics = enrichedTopics))
            } catch (e: kotlinx.coroutines.CancellationException) {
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
     * 3. User intro page (`用户:<name>`) parsed into native [WikiBlock] AST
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

    private fun guessNamespaceFromTitle(title: String): Int =
        WikiNamespaceMapper.resolveNamespaceId(title)
}
