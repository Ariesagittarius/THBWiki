package cc.thbwiki.reader.data.repository

import cc.thbwiki.reader.data.local.FavoriteEntity
import cc.thbwiki.reader.data.local.HistoryEntity
import cc.thbwiki.reader.data.local.ReaderPreferences
import cc.thbwiki.reader.data.local.SearchHistoryEntity
import cc.thbwiki.reader.data.local.WikiLocalDao
import cc.thbwiki.reader.data.model.CategoryMembersPage
import cc.thbwiki.reader.data.model.DialogueDocument
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.HomePortalData
import cc.thbwiki.reader.data.model.LyricsDocument
import cc.thbwiki.reader.data.model.NavboxGroup
import cc.thbwiki.reader.data.model.OmakeDocument
import cc.thbwiki.reader.data.model.RecentChangeItem
import cc.thbwiki.reader.data.model.SearchResultItem
import cc.thbwiki.reader.data.model.SmwProperty
import cc.thbwiki.reader.data.model.WikiAnchorTarget
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiFootnote
import cc.thbwiki.reader.data.model.WikiNamespace
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.model.WikiParsedSection
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.parser.WikiDslParsers
import cc.thbwiki.reader.data.parser.WikiHtmlParser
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
    val tocMaxLevel: Int? = null
)

class WikiRepository(
    private val api: ThbWikiApiClient,
    private val dao: WikiLocalDao,
    val preferences: ReaderPreferences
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

    companion object {
        private const val MAX_CACHED_ARTICLES = 12
        private const val ARTICLE_CACHE_TTL_MS = 15L * 60L * 1000L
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

    suspend fun fetchHomePortal(): HomePortalData =
        runCatching {
            val html = api.fetchPageHtml("首页")
            WikiHtmlParser.parseHomePortal(html)
        }.getOrDefault(HomePortalData())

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
                thumbnailUrl = s?.thumbnailUrl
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
        val (titles, nextToken) = when (tabIndex) {
            0 -> api.fetchCategoryMembersPaged("官方角色", limit = limit, continueToken = continueToken)
            1 -> api.fetchCategoryMembersPaged("官方游戏", limit = limit, continueToken = continueToken)
            2 -> api.fetchCategoryMembersPaged("原曲", limit = limit, continueToken = continueToken)
            3 -> api.fetchCategoryMembersPaged("官方出版物", limit = limit, continueToken = continueToken)
            4 -> api.fetchNamespacePagesPaged(508, limit = limit, continueToken = continueToken)
            5 -> api.fetchNamespacePagesPaged(512, limit = limit, continueToken = continueToken)
            6 -> api.fetchCategoryMembersPaged("同人社团", limit = limit, continueToken = continueToken)
            else -> api.fetchCategoryMembersPaged("同人专辑", limit = limit, continueToken = continueToken)
        }
        if (titles.isEmpty()) return emptyList<WikiPageSummary>() to null
        val summaries = api.fetchPageSummaries(titles.distinct(), thumbSize = 360)
        return summaries to nextToken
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
     * - NS 508 (游戏对话), NS 512 (歌词), NS 506 (附带文档): Raw wikitext DSL -> Native models (on Dispatchers.Default)
     * - NS 0 & others: Concurrent page summary + full-page `action=parse` (no `section`) + SMW properties -> Jsoup AST
     */
    suspend fun loadArticle(
        rawTitle: String,
        forceRefresh: Boolean = false
    ): LoadedArticle = coroutineScope {
        val targetRef = cc.thbwiki.reader.data.model.WikiTargetRef.parse(rawTitle)
        val requestedTitle = targetRef.pageTitle.ifBlank { rawTitle.trim() }
        val explicitFragment = targetRef.fragment

        // Generic interception for MediaWiki Special:RandomInCategory / 特殊:分类内随机/<Category>
        // and Special:Random / 特殊:随机页面 (THBWiki blocks direct Special: scrape with HTTP 468).
        val randomSpecial = parseRandomSpecialTarget(requestedTitle)

        if (randomSpecial == null) {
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

        val guessedNsId = guessNamespaceFromTitle(title)
        val isLikelyDslNs = guessedNsId in setOf(506, 508, 512)
        val isLikelyCategory = guessedNsId == 14

        // Overlap summary + full-page parse + SMW in a single RTT for standard pages
        val summaryDeferred = async {
            runCatching { api.fetchPageSummaries(listOf(title), thumbSize = 600).firstOrNull() }.getOrNull()
        }
        val speculativeParseDeferred: Deferred<Result<ThbWikiApiClient.FullPageParseResponse>>? =
            if (!isLikelyDslNs) {
                async { runCatching { api.fetchFullPageParse(title) } }
            } else null
        val speculativeSmwDeferred: Deferred<List<SmwProperty>>? =
            if (!isLikelyDslNs) {
                async { api.fetchSmwProperties(title) }
            } else null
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
            WikiNamespace.DIALOGUE -> {
                val rawPair = runCatching { api.fetchRawWikitext(resolvedTitle) }.getOrNull()
                if (rawPair != null && WikiDslParsers.isDialogueDsl(rawPair.second)) {
                    speculativeParseDeferred?.cancel()
                    speculativeSmwDeferred?.cancel()
                    speculativeCatDeferred?.cancel()
                    val (realTitle, raw) = rawPair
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
                } else {
                    loadStandardArticle(
                        resolvedTitle = resolvedTitle,
                        requestedTitle = title,
                        explicitFragment = explicitFragment,
                        initialSummary = initialSummary,
                        ns = ns,
                        speculativeParseDeferred = speculativeParseDeferred,
                        speculativeSmwDeferred = speculativeSmwDeferred,
                        speculativeCatDeferred = speculativeCatDeferred
                    )
                }
            }
            WikiNamespace.LYRICS -> {
                val rawPair = runCatching { api.fetchRawWikitext(resolvedTitle) }.getOrNull()
                if (rawPair != null && WikiDslParsers.isLyricsDsl(rawPair.second)) {
                    speculativeParseDeferred?.cancel()
                    speculativeSmwDeferred?.cancel()
                    speculativeCatDeferred?.cancel()
                    val (realTitle, raw) = rawPair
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
                } else {
                    loadStandardArticle(
                        resolvedTitle = resolvedTitle,
                        requestedTitle = title,
                        explicitFragment = explicitFragment,
                        initialSummary = initialSummary,
                        ns = ns,
                        speculativeParseDeferred = speculativeParseDeferred,
                        speculativeSmwDeferred = speculativeSmwDeferred,
                        speculativeCatDeferred = speculativeCatDeferred
                    )
                }
            }
            WikiNamespace.OMAKETXT -> {
                val rawPair = runCatching { api.fetchRawWikitext(resolvedTitle) }.getOrNull()
                if (rawPair != null && WikiDslParsers.isOmakeDsl(rawPair.second)) {
                    speculativeParseDeferred?.cancel()
                    speculativeSmwDeferred?.cancel()
                    speculativeCatDeferred?.cancel()
                    val (realTitle, raw) = rawPair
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
                } else {
                    loadStandardArticle(
                        resolvedTitle = resolvedTitle,
                        requestedTitle = title,
                        explicitFragment = explicitFragment,
                        initialSummary = initialSummary,
                        ns = ns,
                        speculativeParseDeferred = speculativeParseDeferred,
                        speculativeSmwDeferred = speculativeSmwDeferred,
                        speculativeCatDeferred = speculativeCatDeferred
                    )
                }
            }
            else -> loadStandardArticle(
                resolvedTitle = resolvedTitle,
                requestedTitle = title,
                explicitFragment = explicitFragment,
                initialSummary = initialSummary,
                ns = ns,
                speculativeParseDeferred = speculativeParseDeferred,
                speculativeSmwDeferred = speculativeSmwDeferred,
                speculativeCatDeferred = speculativeCatDeferred
            )
        }.let { loaded ->
            if (randomCategory != null) loaded.copy(randomSourceCategory = randomCategory) else loaded
        }

        // Cache whole article under canonical title (and requested alias when not a random special draw)
        val cacheEntry = result.copy(initialAnchor = null, randomSourceCategory = null)
        putCachedArticle(result.summary.title, cacheEntry)
        if (randomCategory == null && !requestedTitle.equals(result.summary.title, ignoreCase = true)) {
            putCachedArticle(requestedTitle, cacheEntry)
        }

        recordHistory(result.summary)
        result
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
        speculativeParseDeferred: Deferred<Result<ThbWikiApiClient.FullPageParseResponse>>? = null,
        speculativeSmwDeferred: Deferred<List<SmwProperty>>? = null,
        speculativeCatDeferred: Deferred<CategoryMembersPage?>? = null
    ): LoadedArticle = coroutineScope {
        val parse = speculativeParseDeferred?.await()?.getOrThrow()
            ?: api.fetchFullPageParse(resolvedTitle)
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
            chartsById = chartsById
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
        val summary = (initialSummary ?: WikiPageSummary(
            pageId = parse.pageId,
            title = canonicalTitle,
            displayTitle = parse.displayTitle,
            namespace = ns.id,
            categories = mergedCategories,
            revId = effectiveRevId
        )).copy(
            pageId = if ((initialSummary?.pageId ?: 0) > 0) initialSummary!!.pageId else parse.pageId,
            title = canonicalTitle,
            displayTitle = parse.displayTitle,
            categories = mergedCategories,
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

    suspend fun loadComments(pageId: Int): Pair<List<FlowThreadComment>, List<FlowThreadComment>> =
        api.fetchFlowThreadComments(pageId)

    private fun guessNamespaceFromTitle(title: String): Int = when {
        title.startsWith("游戏对话:") -> 508
        title.startsWith("歌词:") -> 512
        title.startsWith("附带文档:") -> 506
        title.startsWith("分类:") || title.startsWith("Category:", ignoreCase = true) -> 14
        title.startsWith("文件:") || title.startsWith("File:", ignoreCase = true) -> 6
        else -> 0
    }
}
