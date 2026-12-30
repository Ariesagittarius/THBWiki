package cc.thbwiki.reader.data.repository

import cc.thbwiki.reader.data.directory.eventworks.EventWorksDirectoryPlugin
import cc.thbwiki.reader.data.editor.CreatePagePolicy
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.CategoryMembersPage
import cc.thbwiki.reader.data.model.ContentOrigin
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.OfflineReadingState
import cc.thbwiki.reader.data.model.SmwProperty
import cc.thbwiki.reader.data.model.WikiAnchorTarget
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiNamespace
import cc.thbwiki.reader.data.model.WikiNamespaceMapper
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.model.WikiQueryParams
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.parser.WikiDslParsers
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import cc.thbwiki.reader.data.parser.templates.disambiguation.DisambiguationParser
import cc.thbwiki.reader.data.settings.ContentRatingLevel
import cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.URLDecoder

/**
 * Cohesive article & revision loading pipeline extracted from [WikiRepository]:
 * handles LRU full-article caching, namespace-aware speculative loading, TT DSL fallbacks,
 * Special:Random / RandomInCategory resolution, historical `oldid` snapshots, offline fallback,
 * and hero content-rating matching.
 */
internal class WikiArticleLoader(
    private val api: ThbWikiApiClient,
    private val getCachedCategoryTitles: suspend (categoryName: String, limit: Int) -> List<String>,
    private val recordHistory: suspend (WikiPageSummary) -> Unit,
    private val offlineArticles: OfflineArticleRepository? = null,
    private val connectivityChecker: NetworkConnectivityChecker = NetworkConnectivityChecker { true }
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
    private val offlineBundleCache = object : LinkedHashMap<String, OfflineArticleSourceBundle>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, OfflineArticleSourceBundle>?): Boolean {
            return size > MAX_CACHED_ARTICLES
        }
    }
    private val recentRandomDraws = mutableMapOf<String, ArrayDeque<String>>()

    companion object {
        private const val MAX_CACHED_ARTICLES = 12
        private const val ARTICLE_CACHE_TTL_MS = 15L * 60L * 1000L
    }

    private fun normalizeArticleCacheKey(title: String): String =
        WikiTargetRef.parse(title).pageTitle.trim().replace(' ', '_')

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
        val offlineKey = OfflineArticleRepository.normalizeTitleKey(title)
        if (offlineKey.isNotBlank()) {
            offlineBundleCache.remove(offlineKey)
        }
    }

    fun getCachedOfflineBundle(rawTitle: String): OfflineArticleSourceBundle? = synchronized(articleCacheLock) {
        val key = OfflineArticleRepository.normalizeTitleKey(rawTitle)
        if (key.isBlank()) null else offlineBundleCache[key]
    }

    private fun putCachedOfflineBundle(bundle: OfflineArticleSourceBundle, aliasTitle: String? = null) =
        synchronized(articleCacheLock) {
            val canonicalKey = OfflineArticleRepository.normalizeTitleKey(bundle.summary.title)
            if (canonicalKey.isNotBlank()) {
                offlineBundleCache[canonicalKey] = bundle
            }
            val aliasKey = aliasTitle?.let { OfflineArticleRepository.normalizeTitleKey(it) }.orEmpty()
            if (aliasKey.isNotBlank() && !aliasKey.equals(canonicalKey, ignoreCase = true)) {
                offlineBundleCache[aliasKey] = bundle
            }
        }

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
            revisionSnapshot = resolvedSnapshot,
            contentOrigin = ContentOrigin.ONLINE,
            revId = resolvedSnapshot.revId
        )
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
    /**
     * Unified reactive article loader exposed to ViewModels/Gateways:
     * - If a saved offline snapshot exists (and not forcing refresh or parameterized `#urlget`):
     *   1. Emits [ContentOrigin.OFFLINE_SNAPSHOT] immediately (0ms instant open) with persisted
     *      [OfflineReadingState] & pinned media path.
     *   2. If online, silently checks remote `revId` via `action=query&prop=revisions&rvprop=ids`.
     *   3. If a newer `revId` exists on the server, fetches & updates the offline snapshot in the
     *      background and emits [ContentOrigin.ONLINE] smoothly without flashing; if the silent
     *      refresh fails after detecting a newer revId, emits [ContentOrigin.OFFLINE_STALE].
     * - Otherwise loads from network (auto-degrading to [ContentOrigin.OFFLINE_SNAPSHOT] on IO failure).
     */
    fun observeArticleLoad(
        rawTitle: String,
        forceRefresh: Boolean = false,
        extraQueryParams: Map<String, String> = emptyMap()
    ): Flow<LoadedArticle> = flow {
        val targetRef = WikiTargetRef.parse(rawTitle)
        val requestedTitle = targetRef.pageTitle.ifBlank { rawTitle.trim() }
        val explicitFragment = targetRef.fragment
        val mergedQueryParams = WikiQueryParams.sanitizeApiParseExtraParams(
            targetRef.queryParams + extraQueryParams
        )
        val hasDynamicQuery = mergedQueryParams.isNotEmpty()
        val randomSpecial = parseRandomSpecialTarget(requestedTitle)

        if (!forceRefresh && randomSpecial == null && !hasDynamicQuery && offlineArticles != null) {
            val cachedInMem = getCachedArticle(requestedTitle)
            val savedReadingState = offlineArticles.getReadingState(requestedTitle)
            if (cachedInMem != null) {
                val hydratedMem = cachedInMem.copy(
                    initialAnchor = explicitFragment ?: savedReadingState?.activeTocAnchor ?: cachedInMem.summary.redirectFragment,
                    restoredReadingState = savedReadingState ?: cachedInMem.restoredReadingState
                )
                recordHistory(hydratedMem.summary)
                emit(hydratedMem)
                if (offlineArticles.isOfflineSaved(hydratedMem.summary.title) && connectivityChecker.isOnline()) {
                    emitUpdatedIfRemoteAdvanced(
                        canonicalTitle = hydratedMem.summary.title,
                        localRevId = hydratedMem.revId,
                        explicitFragment = explicitFragment,
                        fallbackOffline = null
                    )
                }
                return@flow
            }

            val offlineSnap = offlineArticles.loadOfflineArticle(
                rawTitle = requestedTitle,
                explicitFragment = explicitFragment
            )
            if (offlineSnap != null) {
                emit(offlineSnap)
                recordHistory(offlineSnap.summary)
                if (connectivityChecker.isOnline()) {
                    emitUpdatedIfRemoteAdvanced(
                        canonicalTitle = offlineSnap.summary.title,
                        localRevId = offlineSnap.revId,
                        explicitFragment = explicitFragment,
                        fallbackOffline = offlineSnap
                    )
                }
                return@flow
            }
        }

        val loaded = loadArticle(
            rawTitle = rawTitle,
            forceRefresh = forceRefresh,
            extraQueryParams = extraQueryParams
        )
        emit(loaded)
    }

    private suspend fun kotlinx.coroutines.flow.FlowCollector<LoadedArticle>.emitUpdatedIfRemoteAdvanced(
        canonicalTitle: String,
        localRevId: Long,
        explicitFragment: String?,
        fallbackOffline: LoadedArticle?
    ) {
        val offline = offlineArticles ?: return
        val remoteHeads = runCatching { offline.checkRevisionUpdates(listOf(canonicalTitle)) }.getOrNull() ?: return
        val remote = remoteHeads[OfflineArticleRepository.normalizeTitleKey(canonicalTitle)] ?: return
        if (remote.missing || remote.revId <= 0L) return
        if (localRevId > 0L && remote.revId <= localRevId) return

        // Remote has a newer revision -> fetch silently and smoothly swap in updated content
        val freshResult = runCatching {
            loadArticle(rawTitle = canonicalTitle, forceRefresh = true)
        }
        val fresh = freshResult.getOrNull()
        if (fresh != null && !fresh.isMissingPage && !fresh.isEmptyTalkPage) {
            val savedState = offline.getReadingState(fresh.summary.title)
            val hydrated = fresh.copy(
                initialAnchor = explicitFragment ?: savedState?.activeTocAnchor ?: fresh.initialAnchor,
                restoredReadingState = savedState ?: fresh.restoredReadingState
            )
            emit(hydrated)
        } else if (fallbackOffline != null) {
            emit(fallbackOffline.copy(contentOrigin = ContentOrigin.OFFLINE_STALE))
        }
    }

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

        // Defense-in-depth: never send non-random Special:/特殊: pages into action=parse, which
        // MediaWiki always rejects with `pagecannotexist: Namespace doesn't allow actual pages`.
        if (randomSpecial == null && ThbWikiLinkRouter.isSpecialPageTitle(requestedTitle)) {
            throw IllegalArgumentException("「$requestedTitle」属于 MediaWiki 系统特殊页面，请在网页版或对应原生入口查看")
        }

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

        val (title, randomCategory) = try {
            if (randomSpecial != null) {
                val picked = pickRandomPageForSpecial(randomSpecial)
                    ?: throw IllegalStateException(
                        if (randomSpecial.isNotBlank()) "分类「$randomSpecial」内暂无可抽取词条"
                        else "暂无可抽取的随机词条"
                    )
                picked to randomSpecial
            } else {
                requestedTitle to null
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            throw t
        }

        // Decoupled Family A fast-path: bypass 5,000-row `#urlget` HTML generation for event-works directories
        EventWorksDirectoryPlugin.tryLoadNativeArticle(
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

        val result = try {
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

            when (ns) {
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
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (randomSpecial == null && !hasDynamicQuery && isNetworkFailureForOfflineFallback(t)) {
                val offlineArticle = offlineArticles?.loadOfflineArticle(
                    rawTitle = requestedTitle,
                    explicitFragment = explicitFragment
                )
                if (offlineArticle != null) {
                    return@coroutineScope offlineArticle
                }
            }
            throw t
        }

        // Cache whole article under canonical title ONLY for static parameterless existing pages
        // (skip empty talk pages, missing pages, and dynamic `#urlget` states).
        if (!result.isEmptyTalkPage && !result.isMissingPage) {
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
                if (randomCategory == null && offlineArticles != null) {
                    val isTrackedOffline = offlineArticles.isOfflineSaved(result.summary.title) ||
                        offlineArticles.isOfflineSaved(requestedTitle)
                    if (isTrackedOffline) {
                        getCachedOfflineBundle(result.summary.title)?.let { freshBundle ->
                            runCatching { offlineArticles.saveFromBundle(freshBundle) }
                        }
                    }
                }
            }
            recordHistory(result.summary)
        }
        val savedReading = if (!hasDynamicQuery && randomCategory == null) {
            offlineArticles?.getReadingState(result.summary.title)
        } else null
        result.copy(
            contentOrigin = ContentOrigin.ONLINE,
            revId = result.summary.revId,
            restoredReadingState = savedReading
        )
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
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }

        val parsedArticle = primaryResult.getOrNull()
        if (parsedArticle?.isMissingPage == true) {
            return parsedArticle
        }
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
                putCachedOfflineBundle(
                    OfflineArticleSourceBundle(
                        summary = summary,
                        html = "",
                        rawWikitextFallback = raw
                    )
                )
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
                putCachedOfflineBundle(
                    OfflineArticleSourceBundle(
                        summary = summary,
                        html = "",
                        rawWikitextFallback = raw
                    )
                )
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
                putCachedOfflineBundle(
                    OfflineArticleSourceBundle(
                        summary = summary,
                        html = "",
                        rawWikitextFallback = raw
                    )
                )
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
        val pool = getCachedCategoryTitles(categoryName, 500)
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
            if (e.code.equals("missingtitle", ignoreCase = true)) {
                speculativeSmwDeferred?.cancel()
                speculativeCatDeferred?.cancel()
                val rawMissingTitle = resolvedTitle.ifBlank { requestedTitle }
                val validation = CreatePagePolicy.validateAndNormalizeTitle(rawMissingTitle)
                val cleanTitle = if (validation.isValid) {
                    validation.canonicalTitle
                } else {
                    rawMissingTitle.replace('_', ' ').trim()
                }
                val resolvedNsId = if (validation.isValid) {
                    validation.namespaceId
                } else {
                    WikiNamespaceMapper.resolveNamespaceId(cleanTitle)
                }
                val summary = WikiPageSummary(
                    pageId = 0,
                    title = cleanTitle,
                    displayTitle = cleanTitle,
                    namespace = resolvedNsId,
                    description = "该页面尚未创建"
                )
                return@coroutineScope LoadedArticle(
                    summary = summary,
                    namespace = WikiNamespace.fromId(resolvedNsId),
                    isMissingPage = true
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
            DisambiguationParser.isDisambiguationPage(mergedCategories, parse.html)
        ) {
            async {
                runCatching {
                    val renderedHtml = api.fetchRenderedPageHtml(canonicalTitle)
                    withContext(Dispatchers.Default) {
                        DisambiguationParser.parseRenderedHtml(renderedHtml)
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

        if (extraQueryParams.isEmpty() && parse.html.isNotBlank()) {
            putCachedOfflineBundle(
                bundle = OfflineArticleSourceBundle(
                    summary = summary,
                    html = parse.html,
                    sections = parse.sections,
                    smwProperties = smw
                ),
                aliasTitle = requestedTitle
            )
        }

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
            val decoded = runCatching { URLDecoder.decode(clean, "UTF-8") }.getOrDefault(clean)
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

        fun inspectGalleryImage(img: GalleryImage): ContentRatingLevel? {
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

    private fun guessNamespaceFromTitle(title: String): Int =
        WikiNamespaceMapper.resolveNamespaceId(title)

    private fun isNetworkFailureForOfflineFallback(t: Throwable): Boolean {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is MediaWikiApiException) return false
            if (cur is IOException) return true
            cur = cur.cause
        }
        return false
    }
}
