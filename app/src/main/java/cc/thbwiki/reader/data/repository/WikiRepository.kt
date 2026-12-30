package cc.thbwiki.reader.data.repository

import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.editor.ActiveTemplateCallContext
import cc.thbwiki.reader.data.editor.ArticleEditorRepository
import cc.thbwiki.reader.data.editor.CachedBoilerplateCatalog
import cc.thbwiki.reader.data.editor.CachedEditToolsSnapshot
import cc.thbwiki.reader.data.editor.CategorySuggestion
import cc.thbwiki.reader.data.editor.CreatePagePreflightResult
import cc.thbwiki.reader.data.editor.EditConflictPrecheckResult
import cc.thbwiki.reader.data.editor.EditSubmitOutcome
import cc.thbwiki.reader.data.editor.EditorCaptchaAnswer
import cc.thbwiki.reader.data.editor.EditorDraftRecord
import cc.thbwiki.reader.data.editor.EditorIntelligenceRepository
import cc.thbwiki.reader.data.editor.EditorPagePermissionState
import cc.thbwiki.reader.data.editor.EditorPreviewResult
import cc.thbwiki.reader.data.editor.EditorUploadOutcome
import cc.thbwiki.reader.data.editor.EditorWorkflowRepository
import cc.thbwiki.reader.data.editor.HotCatRepository
import cc.thbwiki.reader.data.editor.LinkDiagnosticResult
import cc.thbwiki.reader.data.editor.LoadedEditableWikitext
import cc.thbwiki.reader.data.editor.LocalEditorPreferences
import cc.thbwiki.reader.data.editor.ParserFunctionDocRepository
import cc.thbwiki.reader.data.lua.console.ScribuntoConsoleRepository
import cc.thbwiki.reader.data.editor.PreSubmitRiskCheckResult
import cc.thbwiki.reader.data.editor.ServerCompareDiffResult
import cc.thbwiki.reader.data.editor.TemplateCompletionCandidate
import cc.thbwiki.reader.data.editor.TemplateParamInfo
import cc.thbwiki.reader.data.editor.ThbActiveFormAssist
import cc.thbwiki.reader.data.editor.ThbFormEditRepository
import cc.thbwiki.reader.data.editor.InMemoryEditorDraftStore
import cc.thbwiki.reader.data.editor.WikiLinkSuggestion
import cc.thbwiki.reader.data.editor.WikitextSiteInfo
import cc.thbwiki.reader.data.local.FavoriteEntity
import cc.thbwiki.reader.data.local.HistoryEntity
import cc.thbwiki.reader.data.local.OfflineArticleMetadata
import cc.thbwiki.reader.data.local.OfflinePinMode
import cc.thbwiki.reader.data.local.ReaderPreferences
import cc.thbwiki.reader.data.local.SearchHistoryEntity
import cc.thbwiki.reader.data.local.WikiLocalDao
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.CategoryMembersPage
import cc.thbwiki.reader.data.model.ContentOrigin
import cc.thbwiki.reader.data.model.DialogueDocument
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.SitewideFlowThreadPage
import cc.thbwiki.reader.data.model.HomeBannerScheduleEngine
import cc.thbwiki.reader.data.model.HomePortalData
import cc.thbwiki.reader.data.model.HomePortalSnapshot
import cc.thbwiki.reader.data.model.LoadedUserProfile
import cc.thbwiki.reader.data.model.LyricsDocument
import cc.thbwiki.reader.data.model.MemberDirectoryFilter
import cc.thbwiki.reader.data.model.NavboxGroup
import cc.thbwiki.reader.data.model.OfflineReadingState
import cc.thbwiki.reader.data.model.OmakeDocument
import cc.thbwiki.reader.data.model.PageRevisionsPage
import cc.thbwiki.reader.data.model.RecentChangeItem
import cc.thbwiki.reader.data.model.RecentChangesFilter
import cc.thbwiki.reader.data.model.RecentChangesPage
import cc.thbwiki.reader.data.model.SavedSmwPreset
import cc.thbwiki.reader.data.model.SearchResultItem
import cc.thbwiki.reader.data.model.SmwProperty
import cc.thbwiki.reader.data.model.SmwQueryResponse
import cc.thbwiki.reader.data.model.SmwQuerySpec
import cc.thbwiki.reader.data.model.SubjectSemanticProperty
import cc.thbwiki.reader.data.model.UserContributionsPage
import cc.thbwiki.reader.data.model.UserPageContentState
import cc.thbwiki.reader.data.model.UserProfileExtras
import cc.thbwiki.reader.data.model.WikiAnchorTarget
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiFootnote
import cc.thbwiki.reader.data.model.WikiMemberDirectoryPage
import cc.thbwiki.reader.data.model.WikiNamespace
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.model.WikiParsedSection
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.model.WikiSiteUserStats
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.network.UserProfileExtraApi
import cc.thbwiki.reader.data.notifications.NotificationsRepository
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import cc.thbwiki.reader.data.parser.templates.flow.FlowTopicPageResult
import cc.thbwiki.reader.data.settings.ContentRatingLevel
import cc.thbwiki.reader.data.settings.EditorDefaultsSnapshot
import cc.thbwiki.reader.data.settings.ReadingDisplayDefaultsSnapshot
import cc.thbwiki.reader.data.settings.ThbAchievementsApi
import cc.thbwiki.reader.data.settings.UserSettingsCoordinator
import cc.thbwiki.reader.data.settings.WikiAccountPreferencesApi
import cc.thbwiki.reader.data.special.SpecialCiteThisPageRepository
import cc.thbwiki.reader.data.special.SpecialCommunityRankingsRepository
import cc.thbwiki.reader.data.special.SpecialDirectoryRepository
import cc.thbwiki.reader.data.special.SpecialLogRepository
import cc.thbwiki.reader.data.special.SpecialMediaAndFeedRepository
import cc.thbwiki.reader.data.special.SpecialPageInfoRepository
import cc.thbwiki.reader.data.special.SpecialQueryPageRepository
import cc.thbwiki.reader.data.special.SpecialRecentChangesLinkedRepository
import cc.thbwiki.reader.data.special.SpecialRedirectResolver
import cc.thbwiki.reader.data.special.SpecialRevisionResolver
import cc.thbwiki.reader.data.special.SpecialSiteInfoRepository
import cc.thbwiki.reader.data.template.TemplateBrowserRepository
import cc.thbwiki.reader.data.template.TemplateInspectionReport
import cc.thbwiki.reader.data.watchlist.WatchlistRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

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
    val isMissingPage: Boolean = false,
    val activeQueryParams: Map<String, String> = emptyMap(),
    val contentOrigin: ContentOrigin = ContentOrigin.ONLINE,
    val revId: Long = summary.revId,
    val isOfflineSnapshot: Boolean = contentOrigin != ContentOrigin.ONLINE,
    val offlineSavedAtMs: Long? = null,
    val offlinePinnedHeroPath: String? = null,
    val restoredReadingState: OfflineReadingState? = null
)

class WikiRepository(
    private val api: ThbWikiApiClient,
    private val dao: WikiLocalDao,
    val preferences: ReaderPreferences,
    val auth: AuthRepository,
    val editor: ArticleEditorRepository = ArticleEditorRepository(api, auth, InMemoryEditorDraftStore()),
    val templateBrowser: TemplateBrowserRepository = TemplateBrowserRepository(api),
    val editorIntelligence: EditorIntelligenceRepository = EditorIntelligenceRepository(
        apiClient = api,
        staticFallbackProvider = { templateBrowser.fetchLightweightStaticSchema(it) }
    ),
    val editorWorkflow: EditorWorkflowRepository = EditorWorkflowRepository(api, auth),
    val formEdit: ThbFormEditRepository = ThbFormEditRepository(api),
    val parserFunctionDocs: ParserFunctionDocRepository = ParserFunctionDocRepository(api),
    val scribuntoConsole: ScribuntoConsoleRepository = ScribuntoConsoleRepository(api, auth),
    override val extraApi: UserProfileExtraApi = UserProfileExtraApi(api.okHttpClient),
    val thbAchievements: ThbAchievementsApi = ThbAchievementsApi(api.okHttpClient),
    val watchlist: WatchlistRepository = WatchlistRepository(api, auth),
    val notifications: NotificationsRepository = NotificationsRepository(api, auth),
    val specialDirectory: SpecialDirectoryRepository = SpecialDirectoryRepository(api),
    val specialLogs: SpecialLogRepository = SpecialLogRepository(api),
    val specialSiteInfo: SpecialSiteInfoRepository = SpecialSiteInfoRepository(api),
    val specialRevisions: SpecialRevisionResolver = SpecialRevisionResolver(api, extraApi),
    val specialRedirect: SpecialRedirectResolver = SpecialRedirectResolver(api, specialRevisions),
    val specialMediaAndFeed: SpecialMediaAndFeedRepository = SpecialMediaAndFeedRepository(api),
    val specialQueryPages: SpecialQueryPageRepository = SpecialQueryPageRepository(api),
    val specialRecentChangesLinked: SpecialRecentChangesLinkedRepository = SpecialRecentChangesLinkedRepository(api),
    val specialPageInfo: SpecialPageInfoRepository = SpecialPageInfoRepository(api),
    val specialCiteThisPage: SpecialCiteThisPageRepository = SpecialCiteThisPageRepository(api),
    val specialCommunityRankings: SpecialCommunityRankingsRepository = SpecialCommunityRankingsRepository(api),
    val userSettings: UserSettingsCoordinator = UserSettingsCoordinator(
        gateway = WikiAccountPreferencesApi(api, auth),
        authSessionState = auth.sessionState,
        localPreferences = preferences
    ),
    val hotCat: HotCatRepository = HotCatRepository(
        apiClient = api,
        editorRepository = editor,
        intelligenceRepository = editorIntelligence,
        authRepository = auth
    ),
    val offlineArticles: OfflineArticleRepository = OfflineArticleRepository(
        store = InMemoryOfflineArticleStore(),
        api = api
    ),
    private val connectivityChecker: NetworkConnectivityChecker = NetworkConnectivityChecker { true }
) : HomeFeedGateway,
    ExploreFeedGateway,
    LibraryGateway,
    SearchGateway,
    UserProfileGateway,
    ArticleGateway,
    ArticleEditorGateway,
    CreatePageGateway {
    private val categoryPoolCache = mutableMapOf<String, List<String>>()
    private val smwPropertyValuesCache = ConcurrentHashMap<String, List<String>>()
    private val subjectSemanticPropsCache = ConcurrentHashMap<String, List<SubjectSemanticProperty>>()

    init {
        templateBrowser.setExtraParserFunctionsProvider {
            val bundle = parserFunctionDocs.status.value.cachedBundle
            if (bundle == null) {
                emptySet()
            } else {
                buildSet {
                    for (entry in bundle.entries) {
                        val canonical = entry.canonicalName.trim().removePrefix("#").lowercase()
                        if (canonical.isNotEmpty()) add(canonical)
                        for (alias in entry.aliases) {
                            val clean = alias.trim().removePrefix("#").lowercase()
                            if (clean.isNotEmpty()) add(clean)
                        }
                    }
                }
            }
        }
    }

    private val articleLoader = WikiArticleLoader(
        api = api,
        getCachedCategoryTitles = { category, limit -> getCachedCategoryTitles(category, limit) },
        recordHistory = { summary -> recordHistory(summary) },
        offlineArticles = offlineArticles,
        connectivityChecker = connectivityChecker
    )

    private val communityAndProfile = WikiCommunityAndProfileRepository(
        api = api,
        auth = auth
    )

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

    override fun isSafeDiscoveryTitle(title: String): Boolean {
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

    // --- Local reading history, favorites & search history ---

    override fun observeHistory(): Flow<List<HistoryEntity>> = dao.observeHistory()
    override fun observeFavorites(): Flow<List<FavoriteEntity>> = dao.observeFavorites()
    override fun observeIsFavorite(title: String): Flow<Boolean> = dao.observeIsFavorite(title)
    override fun observeSearchHistory(): Flow<List<SearchHistoryEntity>> = dao.observeSearchHistory()

    override suspend fun clearHistory() = dao.clearHistory()
    override suspend fun clearSearchHistory() = dao.clearSearchHistory()

    override suspend fun toggleFavorite(summary: WikiPageSummary, currentlyFav: Boolean) {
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

    // --- Home portal, discovery, explore & search ---

    override suspend fun fetchHomePortalSnapshot(): HomePortalSnapshot =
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

    override suspend fun fetchFeaturedPages(titles: List<String>): List<WikiPageSummary> {
        val fetched = api.fetchPageSummaries(titles, thumbSize = 480)
        val byTitle = fetched.associateBy { it.title }
        return titles.mapNotNull { t -> byTitle[t] } + fetched.filterNot { it.title in titles }
    }

    override suspend fun fetchCuratedHeroArtworks(
        extraTitles: List<String>,
        excludeUrls: Set<String>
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
    override suspend fun fetchRandomWanderCharacters(
        count: Int,
        excludeTitles: Set<String>,
        fallbackTitles: List<String>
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
    override suspend fun fetchRandomSpotlightPage(
        excludeTitles: Set<String>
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

    override suspend fun loadMoreCategoryMembers(categoryTitle: String, continueToken: String): CategoryMembersPage =
        api.fetchCategoryMembersDetailed(categoryTitle, limit = 80, continueToken = continueToken)

    override suspend fun fetchRecentChanges(limit: Int): List<RecentChangeItem> =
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

    override suspend fun fetchPageRevisions(
        title: String,
        continueToken: String?,
        limit: Int
    ): PageRevisionsPage = api.fetchPageRevisions(
        title = title,
        limit = limit,
        continueToken = continueToken,
        bypassCache = true
    )

    suspend fun fetchRandomTitle(): String? =
        api.fetchRandomTitles(1).firstOrNull()

    override suspend fun fetchRandomKeywords(limit: Int): List<String> =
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
    override suspend fun fetchOfficialExhibitionWorks(
        count: Int,
        excludeTitles: Set<String>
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
    override suspend fun fetchHomeDiscoveryBatch(
        count: Int,
        excludeTitles: Set<String>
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

    override suspend fun searchPrefix(prefix: String): List<String> =
        api.searchPrefix(prefix, limit = 10)

    override suspend fun searchFullText(
        query: String,
        offset: Int,
        namespaces: String,
        titleOnly: Boolean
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

    override suspend fun executeSmwSearch(spec: SmwQuerySpec): SmwQueryResponse {
        val askQuery = spec.toAskQueryString()
        if (askQuery.isBlank()) {
            return SmwQueryResponse(
                items = emptyList(),
                nextOffset = null,
                queryTimeSec = null,
                rawAskQuery = ""
            )
        }
        return api.executeSmwAsk(askQuery)
    }

    override suspend fun browseSmwProperties(search: String, limit: Int): List<String> {
        return runCatching { api.browseSmwProperties(search, limit) }.getOrDefault(emptyList())
    }

    override suspend fun browseSmwPropertyValues(
        property: String,
        search: String,
        limit: Int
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

    override suspend fun fetchSubjectSemanticProperties(title: String): List<SubjectSemanticProperty> {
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

    override suspend fun loadExploreCategoryPage(
        tabIndex: Int,
        continueToken: String?,
        limit: Int
    ): Pair<List<WikiPageSummary>, String?> {
        return when (tabIndex) {
            0 -> api.fetchCategoryMembersWithSummaries("官方角色", limit = limit, continueToken = continueToken, thumbSize = 320, randomizeStart = true)
            1 -> api.fetchCategoryMembersWithSummaries("官方游戏", limit = limit, continueToken = continueToken, thumbSize = 320, randomizeStart = true)
            2 -> api.fetchCategoryMembersWithSummaries("原曲", limit = limit, continueToken = continueToken, thumbSize = 320, randomizeStart = true)
            3 -> api.fetchCategoryMembersWithSummaries("官方出版物", limit = limit, continueToken = continueToken, thumbSize = 320, randomizeStart = true)
            4 -> api.fetchRandomNamespacePagesWithSummaries(508, limit = limit, continueToken = continueToken, thumbSize = 320)
            5 -> api.fetchRandomNamespacePagesWithSummaries(512, limit = limit, continueToken = continueToken, thumbSize = 320)
            6 -> api.fetchCategoryMembersWithSummaries("同人社团", limit = limit, continueToken = continueToken, thumbSize = 320, randomizeStart = true)
            else -> api.fetchCategoryMembersWithSummaries("同人专辑", limit = limit, continueToken = continueToken, thumbSize = 320, randomizeStart = true)
        }
    }

    override suspend fun searchExploreCategory(
        tabIndex: Int,
        query: String,
        limit: Int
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

    // --- Article & revision loading (delegated to WikiArticleLoader) ---

    override fun evictArticleCache(title: String) = articleLoader.evictArticleCache(title)

    override fun observeArticleLoad(
        rawTitle: String,
        forceRefresh: Boolean,
        extraQueryParams: Map<String, String>
    ): Flow<LoadedArticle> = articleLoader.observeArticleLoad(rawTitle, forceRefresh, extraQueryParams)

    override suspend fun loadArticle(
        rawTitle: String,
        forceRefresh: Boolean,
        extraQueryParams: Map<String, String>
    ): LoadedArticle = articleLoader.loadArticle(rawTitle, forceRefresh, extraQueryParams)

    override suspend fun loadArticleRevision(
        oldId: Long,
        fallbackTitle: String,
        suppliedSnapshot: ArticleRevisionSnapshot?
    ): LoadedArticle = articleLoader.loadArticleRevision(oldId, fallbackTitle, suppliedSnapshot)

    override suspend fun hasOfflineSnapshot(rawTitle: String): Boolean =
        offlineArticles.isOfflineSaved(rawTitle)

    override fun isNetworkAvailable(): Boolean = connectivityChecker.isOnline()

    override fun observeIsOffline(rawTitle: String): Flow<Boolean> =
        offlineArticles.observeIsOffline(rawTitle)

    override suspend fun saveArticleOffline(
        rawTitle: String,
        readingState: OfflineReadingState?
    ): OfflineSaveResult =
        offlineArticles.saveArticleFromNetwork(
            rawTitle = rawTitle,
            pinMode = OfflinePinMode.MANUAL,
            cachedBundleProvider = { title -> articleLoader.getCachedOfflineBundle(title) },
            readingState = readingState
        )

    override suspend fun deleteOfflineArticle(rawTitle: String) {
        offlineArticles.deleteArticle(rawTitle)
    }

    override suspend fun saveOfflineReadingState(rawTitle: String, state: OfflineReadingState) =
        offlineArticles.saveReadingState(rawTitle, state)

    override suspend fun getOfflineReadingState(rawTitle: String): OfflineReadingState? =
        offlineArticles.getReadingState(rawTitle)

    override fun observeOfflineArticles(): Flow<List<OfflineArticleMetadata>> =
        offlineArticles.observeOfflineArticles()

    override fun observeOfflineTotalBytes(): Flow<Long> =
        offlineArticles.observeTotalBytes()

    override suspend fun deleteOfflineArticles(rawTitles: List<String>): OrphanGcResult =
        offlineArticles.deleteArticles(rawTitles)

    override suspend fun clearAllOfflineArticles() =
        offlineArticles.clearAll()

    override suspend fun runOfflineGc(): OrphanGcResult =
        offlineArticles.runGarbageCollection()

    override suspend fun syncFavoritesOfflineIncremental(
        favoriteTitles: List<String>,
        onProgress: ((completed: Int, total: Int) -> Unit)?
    ): OfflineBatchSyncSummary =
        offlineArticles.syncFavoritesIncremental(
            favoriteTitles = favoriteTitles,
            pinMode = OfflinePinMode.FAVORITE_AUTO,
            cachedBundleProvider = { title -> articleLoader.getCachedOfflineBundle(title) },
            onProgress = onProgress
        )

    override suspend fun syncOutdatedOfflineArticles(
        onProgress: ((completed: Int, total: Int) -> Unit)?
    ): OfflineBatchSyncSummary =
        offlineArticles.syncOutdatedOfflineArticles(onProgress = onProgress)

    suspend fun cacheMissingFavoritesOffline(
        favoriteTitles: List<String>,
        onProgress: ((completed: Int, total: Int) -> Unit)? = null
    ): OfflineBatchSyncSummary =
        offlineArticles.cacheMissingFavorites(
            favoriteTitles = favoriteTitles,
            cachedBundleProvider = { title -> articleLoader.getCachedOfflineBundle(title) },
            onProgress = onProgress
        )

    // --- Community, discussions, user profiles & member directory (delegated) ---

    override suspend fun loadComments(
        pageId: Int,
        forceRefresh: Boolean
    ): Pair<List<FlowThreadComment>, List<FlowThreadComment>> =
        communityAndProfile.loadComments(pageId, forceRefresh)

    suspend fun loadSitewideComments(
        limit: Int,
        offset: Int,
        forceRefresh: Boolean
    ): SitewideFlowThreadPage =
        communityAndProfile.loadSitewideComments(limit = limit, offset = offset, forceRefresh = forceRefresh)

    override suspend fun postComment(
        pageId: Int,
        content: String,
        parentPostId: String?
    ): Result<Unit> = communityAndProfile.postComment(pageId, content, parentPostId)

    override suspend fun postFlowReply(
        topicPage: String,
        replyToId: String,
        content: String
    ): Result<Unit> = communityAndProfile.postFlowReply(topicPage, replyToId, content)

    override suspend fun createFlowTopic(
        boardPage: String,
        topicTitle: String,
        content: String
    ): Result<Unit> = communityAndProfile.createFlowTopic(boardPage, topicTitle, content)

    override suspend fun loadMoreFlowTopics(
        boardPage: String,
        offset: String?,
        offsetId: String?,
        sortBy: String,
        limit: Int
    ): Result<FlowTopicPageResult> =
        communityAndProfile.loadMoreFlowTopics(boardPage, offset, offsetId, sortBy, limit)

    fun evictUserProfileCache(username: String) = communityAndProfile.evictUserProfileCache(username)

    override suspend fun loadUserProfile(
        rawUsername: String,
        initialUserId: Int,
        forceRefresh: Boolean
    ): LoadedUserProfile = communityAndProfile.loadUserProfile(rawUsername, initialUserId, forceRefresh)

    override suspend fun loadMoreUserContributions(
        rawUsername: String,
        continueToken: String,
        limit: Int
    ): UserContributionsPage =
        communityAndProfile.loadMoreUserContributions(rawUsername, continueToken, limit)

    override suspend fun loadUserExtras(rawUsername: String, forceRefresh: Boolean): UserProfileExtras =
        extraApi.loadUserExtras(rawUsername = rawUsername, forceRefresh = forceRefresh)

    override suspend fun loadUserWikiPage(rawUsername: String, forceRefresh: Boolean): UserPageContentState =
        extraApi.loadUserWikiPage(rawUsername = rawUsername, forceRefresh = forceRefresh)

    override suspend fun fetchSiteUserStats(forceRefresh: Boolean): WikiSiteUserStats =
        communityAndProfile.fetchSiteUserStats(forceRefresh)

    suspend fun fetchMemberDirectory(
        prefix: String = "",
        filter: MemberDirectoryFilter = MemberDirectoryFilter.ACTIVE,
        continueFrom: String? = null,
        limit: Int = 30
    ): WikiMemberDirectoryPage =
        communityAndProfile.fetchMemberDirectory(prefix, filter, continueFrom, limit)

    // --- Narrow gateway delegations for ViewModels ---

    override val authRepository: AuthRepository
        get() = auth

    override val hotCatRepository: HotCatRepository
        get() = hotCat

    override val authSessionState: StateFlow<AuthSessionState>
        get() = auth.sessionState

    override val resolvedAchievementTitleDisplay: StateFlow<String?>
        get() = userSettings.resolvedAchievementTitleDisplay

    override val unreadNotificationsCount: StateFlow<Int>
        get() = notifications.unreadCount

    override val watchedStates: StateFlow<Map<String, Boolean>>
        get() = watchlist.watchedStates

    override val readingDisplayDefaults: StateFlow<ReadingDisplayDefaultsSnapshot>
        get() = userSettings.readingDisplayDefaults

    override val editorDefaults: StateFlow<EditorDefaultsSnapshot>
        get() = userSettings.editorDefaults

    override val fontScale: Flow<Float>
        get() = preferences.fontScale

    override val themeSeedIndex: Flow<Int>
        get() = preferences.themeSeedIndex

    override val themeMode: Flow<Int>
        get() = preferences.themeMode

    override val linkOpenMode: Flow<Int>
        get() = preferences.linkOpenMode

    override val linkModeFabEnabled: Flow<Boolean>
        get() = preferences.linkModeFabEnabled

    override val linkModeFabXFraction: Flow<Float>
        get() = preferences.linkModeFabXFraction

    override val linkModeFabYFraction: Flow<Float>
        get() = preferences.linkModeFabYFraction

    override val headingWeightOffset: Flow<Int>
        get() = preferences.headingWeightOffset

    override val bodyWeightOffset: Flow<Int>
        get() = preferences.bodyWeightOffset

    override val immersiveThemeEnabled: Flow<Boolean>
        get() = preferences.immersiveThemeEnabled

    override val localEditorPreferences: Flow<LocalEditorPreferences>
        get() = preferences.localEditorPreferences

    override val savedSmwPresets: Flow<List<SavedSmwPreset>>
        get() = preferences.savedSmwPresets

    override suspend fun saveSmwPreset(preset: SavedSmwPreset) =
        preferences.saveSmwPreset(preset)

    override suspend fun deleteSmwPreset(presetId: String) =
        preferences.deleteSmwPreset(presetId)

    override suspend fun setFontScale(scale: Float) =
        preferences.setFontScale(scale)

    override suspend fun setThemeSeedIndex(index: Int) =
        preferences.setThemeSeedIndex(index)

    override suspend fun setThemeMode(mode: Int) =
        preferences.setThemeMode(mode)

    override suspend fun setHeadingWeightOffset(offset: Int) =
        preferences.setHeadingWeightOffset(offset)

    override suspend fun setBodyWeightOffset(offset: Int) =
        preferences.setBodyWeightOffset(offset)

    override suspend fun setImmersiveThemeEnabled(enabled: Boolean) =
        preferences.setImmersiveThemeEnabled(enabled)

    override suspend fun setLinkOpenMode(mode: Int) =
        preferences.setLinkOpenMode(mode)

    override suspend fun setLinkModeFabEnabled(enabled: Boolean) =
        preferences.setLinkModeFabEnabled(enabled)

    override suspend fun setLinkModeFabPosition(xFraction: Float, yFraction: Float) =
        preferences.setLinkModeFabPosition(xFraction, yFraction)

    override suspend fun updateLocalEditorPreferences(
        transform: (LocalEditorPreferences) -> LocalEditorPreferences
    ) = preferences.updateLocalEditorPreferences(transform)

    override suspend fun checkCreatePagePreflight(title: String): CreatePagePreflightResult =
        editorWorkflow.checkCreatePagePreflight(title)

    override fun clearCachedWatchStates() = watchlist.clearCachedWatchStates()

    override fun recordLocalWatchState(title: String, watched: Boolean) =
        watchlist.recordLocalWatchState(title, watched)

    override suspend fun fetchWatchStatus(title: String): Boolean =
        watchlist.fetchWatchStatus(title)

    override suspend fun watchTitles(titles: List<String>) {
        watchlist.watchTitles(titles)
    }

    override suspend fun unwatchTitles(titles: List<String>) {
        watchlist.unwatchTitles(titles)
    }

    override suspend fun loadEditableWikitext(
        title: String,
        section: String?,
        sectionTitle: String?
    ): LoadedEditableWikitext = editor.loadEditableWikitext(title, section, sectionTitle)

    override fun getCachedPreview(
        title: String,
        section: String?,
        wikitext: String,
        singleSectionOnly: Boolean
    ): EditorPreviewResult? {
        val key = editor.previewCache.buildKey(
            title = title,
            section = section,
            wikitext = wikitext,
            singleSectionOnly = singleSectionOnly
        )
        return editor.previewCache.get(key)
    }

    override suspend fun previewWikitext(
        title: String,
        wikitext: String,
        section: String?,
        singleSectionOnly: Boolean,
        forceRefresh: Boolean
    ): EditorPreviewResult = editor.previewWikitext(title, wikitext, section, singleSectionOnly, forceRefresh)

    override suspend fun submitEdit(
        title: String,
        text: String,
        summary: String,
        minor: Boolean,
        watchlist: String,
        section: String?,
        baseTimestamp: String?,
        startTimestamp: String?,
        captchaAnswer: EditorCaptchaAnswer?,
        createOnly: Boolean
    ): EditSubmitOutcome = editor.submitEdit(
        title = title,
        text = text,
        summary = summary,
        minor = minor,
        watchlist = watchlist,
        section = section,
        baseTimestamp = baseTimestamp,
        startTimestamp = startTimestamp,
        captchaAnswer = captchaAnswer,
        createOnly = createOnly
    )

    override suspend fun loadDraft(title: String, section: String?): EditorDraftRecord? =
        editor.loadDraft(title, section)

    override suspend fun saveDraft(record: EditorDraftRecord) =
        editor.saveDraft(record)

    override suspend fun deleteDraft(title: String, section: String?) =
        editor.deleteDraft(title, section)

    override suspend fun getSiteInfo(forceRefresh: Boolean): WikitextSiteInfo =
        editorIntelligence.getSiteInfo(forceRefresh)

    override suspend fun searchTemplates(query: String, limit: Int): List<TemplateCompletionCandidate> =
        editorIntelligence.searchTemplates(query, limit)

    override suspend fun suggestTemplateParams(
        templateName: String,
        query: String,
        existingParams: Set<String>
    ): List<TemplateParamInfo> = editorIntelligence.suggestTemplateParams(templateName, query, existingParams)

    override suspend fun searchWikiLinksAndFiles(
        query: String,
        filesOnly: Boolean,
        limit: Int
    ): List<WikiLinkSuggestion> = editorIntelligence.searchWikiLinksAndFiles(query, filesOnly, limit)

    override suspend fun searchCategories(query: String, limit: Int): List<CategorySuggestion> =
        editorIntelligence.searchCategories(query, limit)

    override suspend fun checkLinksExistence(titles: Collection<String>): LinkDiagnosticResult =
        editorIntelligence.checkLinksExistence(titles)

    override suspend fun compareWithServerPst(
        title: String,
        originalText: String,
        currentText: String,
        fromRevId: Long,
        section: String?,
        isNewPage: Boolean
    ): ServerCompareDiffResult = editorWorkflow.compareWithServerPst(
        title = title,
        originalText = originalText,
        currentText = currentText,
        fromRevId = fromRevId,
        section = section,
        isNewPage = isNewPage
    )

    override suspend fun checkRemoteRevisionConflict(
        title: String,
        baseRevId: Long
    ): EditConflictPrecheckResult? = editorWorkflow.checkRemoteRevisionConflict(title, baseRevId)

    override suspend fun prewarmStashEditSilent(
        title: String,
        text: String,
        summary: String,
        baseRevId: Long,
        section: String?
    ) {
        editorWorkflow.prewarmStashEditSilent(title, text, summary, baseRevId, section)
    }

    override suspend fun fetchPagePermissionState(
        title: String,
        isNewPage: Boolean
    ): EditorPagePermissionState? = editorWorkflow.fetchPagePermissionState(title, isNewPage)

    override suspend fun fetchRecentUserSummaries(username: String, limit: Int): List<String> =
        editorWorkflow.fetchRecentUserSummaries(username, limit)

    override suspend fun fetchEditTools(forceRefresh: Boolean): CachedEditToolsSnapshot =
        editorWorkflow.fetchEditTools(forceRefresh)

    override suspend fun runPreSubmitRiskCheck(
        title: String,
        originalWikitext: String,
        currentWikitext: String,
        isNewPage: Boolean
    ): PreSubmitRiskCheckResult = editorWorkflow.runPreSubmitRiskCheck(
        title = title,
        originalWikitext = originalWikitext,
        currentWikitext = currentWikitext,
        isNewPage = isNewPage
    )

    override suspend fun uploadImage(
        filename: String,
        comment: String,
        descriptionText: String,
        mimeType: String,
        fileBytes: ByteArray,
        ignoreWarnings: Boolean
    ): EditorUploadOutcome = editorWorkflow.uploadImage(
        filename = filename,
        comment = comment,
        descriptionText = descriptionText,
        mimeType = mimeType,
        fileBytes = fileBytes,
        ignoreWarnings = ignoreWarnings
    )

    override suspend fun resolveActiveFormAssist(
        wikitext: String,
        pageTitle: String,
        activeCall: ActiveTemplateCallContext?,
        cursorOffset: Int?
    ): ThbActiveFormAssist = formEdit.resolveActiveFormAssist(wikitext, pageTitle, activeCall, cursorOffset)

    override suspend fun suggestConditionalTemplateParams(
        wikitext: String,
        pageTitle: String,
        templateName: String,
        query: String,
        existingParams: Set<String>
    ): List<TemplateParamInfo> = formEdit.suggestConditionalTemplateParams(
        wikitext = wikitext,
        pageTitle = pageTitle,
        templateName = templateName,
        query = query,
        existingParams = existingParams
    )

    override val editorWorkflowRepository: EditorWorkflowRepository
        get() = editorWorkflow

    override val formEditRepository: ThbFormEditRepository
        get() = formEdit

    override val parserFunctionDocRepository: ParserFunctionDocRepository
        get() = parserFunctionDocs

    override val scribuntoConsoleRepository: ScribuntoConsoleRepository
        get() = scribuntoConsole

    override suspend fun fetchEditorTemplateAnalysis(templateName: String): TemplateInspectionReport? =
        templateBrowser.fetchEditorTemplateAnalysis(templateName)

    override suspend fun fetchBoilerplateCatalog(forceRefresh: Boolean): CachedBoilerplateCatalog =
        formEdit.fetchBoilerplateCatalog(forceRefresh)

    override suspend fun fetchBoilerplateContent(fullTitle: String): String? =
        formEdit.fetchBoilerplateContent(fullTitle)
}
