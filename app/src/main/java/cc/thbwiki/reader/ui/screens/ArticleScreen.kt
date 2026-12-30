package cc.thbwiki.reader.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.SupportingPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberSupportingPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.editor.ArticleEditRequest
import cc.thbwiki.reader.data.editor.CreatePageSkeleton
import cc.thbwiki.reader.data.editor.HotCatEngine
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.CategoryMembersPage
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.RevisionDiffTarget
import cc.thbwiki.reader.data.model.SmwPivotRequest
import cc.thbwiki.reader.data.model.WikiFootnote
import cc.thbwiki.reader.data.model.WikiNamespaceMapper
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.repository.ArticleGateway
import cc.thbwiki.reader.data.repository.LoadedArticle
import cc.thbwiki.reader.data.settings.shouldMask
import cc.thbwiki.reader.data.watchlist.WatchlistRepository
import cc.thbwiki.reader.ui.components.templates.ArticleTabberStateController
import cc.thbwiki.reader.ui.components.templates.LocalArticleTabberState
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.LocalContentRatingPolicy
import cc.thbwiki.reader.ui.components.LocalEditingCapabilities
import cc.thbwiki.reader.data.music.MusicSearchRequest
import cc.thbwiki.reader.ui.components.LocalMusicSearchRequester
import cc.thbwiki.reader.ui.components.LocalRatedImageRevealController
import cc.thbwiki.reader.ui.components.MusicSearchBottomSheet
import cc.thbwiki.reader.ui.components.RatedImageRevealController
import cc.thbwiki.reader.ui.navigation.ExternalBrowserLauncher
import cc.thbwiki.reader.ui.screens.article.ArticleBottomFloatingControls
import cc.thbwiki.reader.ui.screens.article.ArticleLinkModeDraggableFab
import cc.thbwiki.reader.ui.screens.article.ArticleLoadErrorCard
import cc.thbwiki.reader.ui.screens.article.ArticleMainFeedContent
import cc.thbwiki.reader.ui.screens.article.ArticleOverlaysHost
import cc.thbwiki.reader.ui.screens.article.ArticlePropertiesBottomSheet
import cc.thbwiki.reader.ui.screens.article.ArticleSupportingPane
import cc.thbwiki.reader.ui.screens.article.ArticleTopChromeOverlay
import cc.thbwiki.reader.ui.screens.article.PendingScrollTarget
import cc.thbwiki.reader.ui.screens.article.enqueueArticleFileDownload
import cc.thbwiki.reader.ui.screens.article.extractArticleHeroAccentColor
import cc.thbwiki.reader.ui.screens.article.isAudioFilePath
import cc.thbwiki.reader.ui.screens.article.rememberArticleCommentsState
import cc.thbwiki.reader.ui.screens.article.rememberArticleFlowDiscussionState
import cc.thbwiki.reader.ui.screens.article.rememberArticleReadingNavState
import cc.thbwiki.reader.ui.screens.article.rememberArticleToolbarChromeState
import cc.thbwiki.reader.ui.screens.article.shareArticleViaChooser
import cc.thbwiki.reader.ui.theme.ThbImmersiveArticleTheme
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
import cc.thbwiki.reader.ui.viewmodel.ArticleUiEffect
import cc.thbwiki.reader.ui.viewmodel.ArticleViewModel
import cc.thbwiki.reader.ui.viewmodel.gatewayViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class CachedArticleSession(
    val article: LoadedArticle,
    val popularComments: List<FlowThreadComment>,
    val latestComments: List<FlowThreadComment>,
    val commentsLoaded: Boolean,
    val categoryMembers: CategoryMembersPage?,
    val revealedHeimuIds: Set<String>,
    val collapsedSectionIndices: Set<String>,
    val activeTabberTabs: Map<String, Int> = emptyMap(),
    val extractedHeroSeed: Color?,
    val firstVisibleItemIndex: Int,
    val firstVisibleItemScrollOffset: Int,
    val cachedAtMs: Long,
    val commentsSheetOpen: Boolean = false,
    val commentTabIndex: Int = 0,
    val popularCommentsScrollIndex: Int = 0,
    val popularCommentsScrollOffset: Int = 0,
    val latestCommentsScrollIndex: Int = 0,
    val latestCommentsScrollOffset: Int = 0
)

/**
 * Bounded LRU in-memory session cache for recently visited full-page articles.
 * Keeps up to [MAX_ENTRIES] articles (default 8) warm with their complete parsed AST,
 * comments, collapsed section state, theme seed, and exact scroll position so back-navigation
 * between linked articles is instantaneous without unbounded memory growth.
 */
internal object ArticleSessionCache {
    private const val MAX_ENTRIES = 8
    private const val TTL_MS = 30L * 60L * 1000L // 30 minutes soft freshness window

    private val lock = Any()
    private val cache = object : LinkedHashMap<String, CachedArticleSession>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedArticleSession>?): Boolean {
            return size > MAX_ENTRIES
        }
    }

    private fun normalizeKey(title: String): String =
        WikiTargetRef.parse(title).pageTitle.trim().replace(' ', '_')

    fun get(title: String): CachedArticleSession? = synchronized(lock) {
        if (WikiTargetRef.parse(title).hasQueryParams) return null
        val key = normalizeKey(title)
        val entry = cache[key] ?: return null
        if (System.currentTimeMillis() - entry.cachedAtMs > TTL_MS) {
            cache.remove(key)
            return null
        }
        entry
    }

    fun put(title: String, session: CachedArticleSession) {
        synchronized(lock) {
            if (WikiTargetRef.parse(title).hasQueryParams) return
            cache[normalizeKey(title)] = session
        }
    }

    fun remove(title: String) {
        synchronized(lock) {
            cache.remove(normalizeKey(title))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun ArticleScreen(
    title: String,
    gateway: ArticleGateway,
    originLabel: String = "首页",
    breadcrumbs: List<String> = emptyList(),
    onReturnToOrigin: () -> Unit = {},
    onBreadcrumbClick: (Int) -> Unit = {},
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onUpdateArticleInPlace: ((String) -> Unit)? = null,
    onSwitchNamespacePeer: ((String) -> Unit)? = null,
    onOpenUserProfile: (username: String, userId: Int) -> Unit = { _, _ -> },
    onPivotSemanticSearch: ((SmwPivotRequest) -> Unit)? = null,
    onOpenEditor: ((ArticleEditRequest) -> Unit)? = null,
    onOpenTemplateInspector: ((String) -> Unit)? = null,
    initialRevisionSnapshot: ArticleRevisionSnapshot? = null,
    inPlaceReloadNonce: Int = 0,
    externalRefreshNonce: Int = 0,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val editingCapabilities = LocalEditingCapabilities.current
    val effectiveOnOpenEditor = if (editingCapabilities.canOpenEditor) onOpenEditor else null

    val viewModel: ArticleViewModel = gatewayViewModel(gateway) { g, handle ->
        ArticleViewModel(g, handle)
    }
    LaunchedEffect(title, initialRevisionSnapshot, inPlaceReloadNonce, externalRefreshNonce) {
        viewModel.bindRoute(
            title = title,
            initialRevisionSnapshot = initialRevisionSnapshot,
            inPlaceReloadNonce = inPlaceReloadNonce,
            externalRefreshNonce = externalRefreshNonce
        )
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val parsedRequestRef = remember(title) { WikiTargetRef.parse(title) }
    val cleanRequestTitle = parsedRequestRef.pageTitle.ifBlank { title.trim() }
    val normalizedPageKey = remember(cleanRequestTitle) {
        WikiTargetRef.normalizePageTitle(cleanRequestTitle).lowercase()
    }
    val activeRevisionSnapshot = uiState.activeRevisionSnapshot
    val article = uiState.article
    val isInPlaceQueryLoading = uiState.isInPlaceQueryLoading
    val isLoading = uiState.isLoading
    val errorMsg = uiState.errorMsg
    val revealedHeimuIds = uiState.revealedHeimuIds
    val collapsedSectionIndices = uiState.collapsedSectionIndices
    val categoryMembers = uiState.categoryMembers
    val isLoadingMoreCategory = uiState.isLoadingMoreCategory
    val isWatchUpdating = uiState.isWatchUpdating
    val missingPagePreflight = uiState.missingPagePreflight
    val isLoadingMissingPreflight = uiState.isLoadingMissingPreflight
    val missingPreflightError = uiState.missingPreflightError

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (parsedRequestRef.fragment != null) 0 else uiState.initialScrollIndex,
        initialFirstVisibleItemScrollOffset = if (parsedRequestRef.fragment != null) 0 else uiState.initialScrollOffset
    )
    val snackbarHostState = remember { SnackbarHostState() }

    val fontScale by viewModel.fontScale.collectAsStateWithLifecycle()
    val themeSeedIndex by viewModel.themeSeedIndex.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val linkOpenMode by viewModel.linkOpenMode.collectAsStateWithLifecycle()
    val linkModeFabEnabled by viewModel.linkModeFabEnabled.collectAsStateWithLifecycle()
    val linkModeFabXFraction by viewModel.linkModeFabXFraction.collectAsStateWithLifecycle()
    val linkModeFabYFraction by viewModel.linkModeFabYFraction.collectAsStateWithLifecycle()
    val headingWeightOffset by viewModel.headingWeightOffset.collectAsStateWithLifecycle()
    val bodyWeightOffset by viewModel.bodyWeightOffset.collectAsStateWithLifecycle()
    val immersiveThemeEnabled by viewModel.immersiveThemeEnabled.collectAsStateWithLifecycle()
    val readingDisplayDefaults by viewModel.readingDisplayDefaults.collectAsStateWithLifecycle()
    val ratedImageRevealController = remember(normalizedPageKey) { RatedImageRevealController() }
    var extractedHeroSeed by remember(normalizedPageKey) { mutableStateOf<Color?>(uiState.restoredHeroSeed) }
    LaunchedEffect(uiState.restoredHeroSeed) {
        if (extractedHeroSeed == null && uiState.restoredHeroSeed != null) {
            extractedHeroSeed = uiState.restoredHeroSeed
        }
    }

    var showSemanticSheet by remember { mutableStateOf(false) }
    var activeMusicSearchRequest by remember(normalizedPageKey) { mutableStateOf<MusicSearchRequest?>(null) }

    val authState by viewModel.authSessionState.collectAsStateWithLifecycle()
    val resolvedTitle = article?.summary?.title ?: cleanRequestTitle
    val isHistoricalSnapshot = activeRevisionSnapshot != null || article?.revisionSnapshot != null
    val isDslArticle = article?.let {
        it.dialogueDoc != null || it.lyricsDoc != null || it.omakeDoc != null
    } == true

    // Late-bound ref so commentsState reload callback captures latest UI scroll offsets
    val saveSessionRef = remember { object { var invoke: () -> Unit = {} } }

    // Inline FlowThread comments & composer UI adapter backed by ArticleViewModel
    val commentsState = rememberArticleCommentsState(
        title = title,
        viewModel = viewModel,
        uiState = uiState,
        initialPopularScrollIndex = uiState.initialPopularScrollIndex,
        initialPopularScrollOffset = uiState.initialPopularScrollOffset,
        initialLatestScrollIndex = uiState.initialLatestScrollIndex,
        initialLatestScrollOffset = uiState.initialLatestScrollOffset,
        onCommentsReloaded = { saveSessionRef.invoke() }
    )

    // StructuredDiscussions (`Extension:Flow`) UI adapter backed by ArticleViewModel
    val flowState = rememberArticleFlowDiscussionState(
        viewModel = viewModel,
        uiState = uiState,
        boardPageProvider = { resolvedTitle.ifBlank { cleanRequestTitle } }
    )

    // TOC tracking, in-page search, breadcrumbs, link routing, and deterministic scroll engine
    val readingNavState = rememberArticleReadingNavState(
        title = title,
        parsedRequestRef = parsedRequestRef,
        cleanRequestTitle = cleanRequestTitle,
        resolvedTitle = resolvedTitle,
        originLabel = originLabel,
        breadcrumbs = breadcrumbs,
        article = article,
        isDslArticle = isDslArticle,
        isHistoricalSnapshot = isHistoricalSnapshot,
        canOpenEditor = effectiveOnOpenEditor != null,
        collapsedSectionIndices = collapsedSectionIndices,
        onExpandCollapsedSection = viewModel::expandCollapsedSection,
        listState = listState,
        scope = scope,
        onReturnToOrigin = onReturnToOrigin,
        onBreadcrumbClick = onBreadcrumbClick,
        onOpenArticle = onOpenArticle,
        onUpdateArticleInPlace = onUpdateArticleInPlace,
        onOpenUserProfile = onOpenUserProfile
    )

    // Native Wikitext Editor entry & auth-handoff state (UI sheets/dialogs)
    var showEditScopeSheet by remember(title) { mutableStateOf(false) }
    var showEditLoginSheet by remember(title) { mutableStateOf(false) }
    var showHotCatSheet by remember(normalizedPageKey) { mutableStateOf(false) }
    var pendingEditAfterLogin by remember(title) { mutableStateOf<ArticleEditRequest?>(null) }

    // Overlays
    var viewerImage by remember { mutableStateOf<GalleryImage?>(null) }
    val openArticleImage: (GalleryImage) -> Unit = { img ->
        val masked = readingDisplayDefaults.contentRating.shouldMask(img.contentRating) &&
            !ratedImageRevealController.isRevealed(img.thumbnailUrl) &&
            !ratedImageRevealController.isRevealed(img.fullUrl)
        if (masked) {
            ratedImageRevealController.reveal(img.thumbnailUrl)
            ratedImageRevealController.reveal(img.fullUrl)
        } else {
            viewerImage = img
        }
    }
    var activeFootnote by remember { mutableStateOf<WikiFootnote?>(null) }
    var showTocSheet by remember { mutableStateOf(false) }
    var showNavboxSheet by remember { mutableStateOf(false) }
    var showFontSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember(title) { mutableStateOf(false) }
    var activeDiffTarget by remember(title) { mutableStateOf<RevisionDiffTarget?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is ArticleUiEffect.ShowSnackbar -> {
                    if (effect.actionLabel != null && (effect.requestLoginOnAction || effect.removeOfflineOnAction != null)) {
                        val result = snackbarHostState.showSnackbar(
                            message = effect.message,
                            actionLabel = effect.actionLabel,
                            duration = SnackbarDuration.Short
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            if (effect.requestLoginOnAction) {
                                pendingEditAfterLogin = null
                                showEditLoginSheet = true
                            }
                            effect.removeOfflineOnAction?.let { offlineTitle ->
                                viewModel.removeOfflineArticle(offlineTitle)
                            }
                        }
                    } else {
                        snackbarHostState.showSnackbar(effect.message)
                    }
                }
                is ArticleUiEffect.ShowToast -> {
                    Toast.makeText(context, effect.message, Toast.LENGTH_SHORT).show()
                }
                is ArticleUiEffect.PendingScrollAnchor -> {
                    readingNavState.pendingScrollTarget = PendingScrollTarget(
                        anchor = effect.anchor,
                        title = effect.anchor
                    )
                }
                ArticleUiEffect.ScrollToTop -> {
                    listState.scrollToItem(0, 0)
                }
                is ArticleUiEffect.RestoreScrollPosition -> {
                    listState.scrollToItem(effect.index, effect.offset)
                }
                ArticleUiEffect.RequestCommentInputFocus -> {
                    runCatching { commentsState.commentInputFocusRequester.requestFocus() }
                }
            }
        }
    }

    val loggedInUser = (authState as? AuthSessionState.LoggedIn)?.user
    LaunchedEffect(
        article?.isMissingPage,
        resolvedTitle,
        loggedInUser?.userId,
        editingCapabilities.canRunCreatePreflight,
        effectiveOnOpenEditor != null
    ) {
        val shouldRun = editingCapabilities.shouldRunMissingPagePreflight(
            article?.isMissingPage == true,
            resolvedTitle
        ) && effectiveOnOpenEditor != null
        viewModel.checkMissingPagePreflightIfNeeded(
            shouldRun = shouldRun,
            resolvedTitle = resolvedTitle,
            authUserId = loggedInUser?.userId
        )
    }

    val talkPair = remember(resolvedTitle) { WikiNamespaceMapper.resolvePair(resolvedTitle) }
    val isSiteDiscussionBoard = remember(resolvedTitle) { WikiNamespaceMapper.isSiteDiscussionBoard(resolvedTitle) }
    val canShowHistoryEntry = remember(resolvedTitle, article?.isEmptyTalkPage, article?.isMissingPage) {
        val nsId = WikiNamespaceMapper.resolveNamespaceId(resolvedTitle)
        nsId >= 0 && nsId != 2600 && article?.isEmptyTalkPage != true && article?.isMissingPage != true
    }
    val navboxes = article?.navboxes.orEmpty()
    val isFavorite by viewModel.isFavorite.collectAsStateWithLifecycle()
    val isSavedOffline by viewModel.isSavedOffline.collectAsStateWithLifecycle()
    val isOfflineSaving = uiState.isOfflineSaving
    val watchedStates by viewModel.watchedStates.collectAsStateWithLifecycle()
    val activeWatchTitle = resolvedTitle
    val isCurrentArticleWatched = watchedStates[
        WatchlistRepository.normalizeTitleKey(activeWatchTitle)
    ] == true

    LaunchedEffect(activeWatchTitle, loggedInUser?.userId, isHistoricalSnapshot) {
        viewModel.syncWatchStatusIfNeeded(
            activeWatchTitle = activeWatchTitle,
            loggedInUserId = loggedInUser?.userId,
            isHistoricalSnapshot = isHistoricalSnapshot
        )
    }
    val showBackToTop by remember { computedStateOf { listState.firstVisibleItemIndex > 2 } }
    val showStickyBar by remember {
        computedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 280 }
    }

    fun handleFootnoteClick(fnId: String) {
        val footnotesMap = article?.footnotes.orEmpty()
        val decoded = WikiTargetRef.decodeFragment(fnId)
        val found = footnotesMap[decoded]
            ?: footnotesMap[fnId]
            ?: footnotesMap.entries.firstOrNull {
                it.key.equals(decoded, ignoreCase = true) || it.key.endsWith("_$decoded")
            }?.value
        if (found != null) {
            activeFootnote = found
        } else {
            scope.launch { snackbarHostState.showSnackbar("未找到对应参考注释") }
        }
    }

    fun saveSessionSnapshot() {
        viewModel.saveSessionSnapshot(
            extractedHeroSeed = extractedHeroSeed,
            firstVisibleItemIndex = listState.firstVisibleItemIndex,
            firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
            popularCommentsScrollIndex = commentsState.popularCommentsListState.firstVisibleItemIndex,
            popularCommentsScrollOffset = commentsState.popularCommentsListState.firstVisibleItemScrollOffset,
            latestCommentsScrollIndex = commentsState.latestCommentsListState.firstVisibleItemIndex,
            latestCommentsScrollOffset = commentsState.latestCommentsListState.firstVisibleItemScrollOffset
        )
    }
    saveSessionRef.invoke = ::saveSessionSnapshot

    fun loadArticle(forceRefresh: Boolean = false) {
        readingNavState.clearSearchIndex()
        viewModel.loadArticle(forceRefresh = forceRefresh)
    }

    fun previewHistoricalRevision(snapshot: ArticleRevisionSnapshot) {
        saveSessionSnapshot()
        readingNavState.clearSearchIndex()
        viewModel.previewHistoricalRevision(snapshot)
    }

    fun returnToLatestVersion() {
        readingNavState.clearSearchIndex()
        viewModel.returnToLatestVersion()
    }

    DisposableEffect(normalizedPageKey) {
        onDispose { saveSessionSnapshot() }
    }

    fun shareCurrentArticle() {
        val summary = article?.summary ?: return
        shareArticleViaChooser(context, summary, parsedRequestRef)
    }

    fun openExternalUrl(url: String) {
        ExternalBrowserLauncher.openInExternalBrowser(context, url)
    }

    fun downloadFile(url: String, displayName: String) {
        val (enqueued, cleanName) = enqueueArticleFileDownload(context, url, displayName)
        scope.launch {
            snackbarHostState.showSnackbar(
                if (enqueued) "已开始下载：$cleanName" else "已在浏览器中打开下载：$cleanName"
            )
        }
    }

    fun requestOpenEditor(section: String? = null, sectionTitle: String? = null) {
        val data = article ?: return
        val callback = effectiveOnOpenEditor ?: return
        val req = ArticleEditRequest(
            title = data.summary.title,
            displayTitle = data.summary.displayTitle,
            section = section,
            sectionTitle = sectionTitle,
            availableSections = readingNavState.editableNumericSections
        )
        if (authState !is AuthSessionState.LoggedIn) {
            pendingEditAfterLogin = req
            showEditLoginSheet = true
        } else {
            callback(req)
        }
    }

    fun handleTopEditAction() {
        if (effectiveOnOpenEditor == null || article == null) return
        if (!isDslArticle && readingNavState.editableNumericSections.isNotEmpty()) {
            showEditScopeSheet = true
        } else {
            requestOpenEditor(section = null, sectionTitle = null)
        }
    }

    val heroImageForPalette = remember(article, readingDisplayDefaults.contentRating) {
        val summary = article?.summary ?: return@remember null
        val url = summary.thumbnailUrl
        if (readingDisplayDefaults.contentRating.shouldMask(summary.thumbnailContentRating)) {
            null
        } else if (!url.isNullOrBlank() && !isAudioFilePath(url)) {
            url
        } else {
            null
        }
    }

    LaunchedEffect(heroImageForPalette) {
        extractedHeroSeed = heroImageForPalette?.let { extractArticleHeroAccentColor(context, it) }
    }

    val toolbarChrome = rememberArticleToolbarChromeState()

    // Track whether the first-load editorial reveal has already played for this article page
    var revealedArticleTitle by remember(normalizedPageKey) {
        mutableStateOf<String?>(if (uiState.restoredFromCache) normalizedPageKey else null)
    }

    val adaptive = rememberThbAdaptiveMetrics()
    val supportingNavigator = rememberSupportingPaneScaffoldNavigator()
    var isSupportingPaneOpen by rememberSaveable { mutableStateOf(true) }
    var activeSupportingTab by rememberSaveable(title) { mutableIntStateOf(0) }
    val showDualPane = adaptive.showArticleSupportingPane && article != null
    val effectiveDirective = if (showDualPane && !isSupportingPaneOpen) {
        supportingNavigator.scaffoldDirective.copy(maxHorizontalPartitions = 1)
    } else {
        supportingNavigator.scaffoldDirective
    }

    LaunchedEffect(listState.isScrollInProgress, article?.summary?.title, isLoading) {
        if (!isLoading && article != null && !listState.isScrollInProgress) {
            viewModel.updateReadingPosition(
                scrollIndex = listState.firstVisibleItemIndex,
                scrollOffset = listState.firstVisibleItemScrollOffset,
                tocAnchor = readingNavState.pendingScrollTarget?.anchor ?: uiState.activeTocAnchor
            )
        }
    }

    val tableScrollStates = remember(normalizedPageKey) { mutableMapOf<String, ScrollState>() }
    val onToggleHeimuStable: (String) -> Unit = remember(viewModel) {
        { id -> viewModel.toggleHeimu(id) }
    }
    val onRedLinkClickStable: (String) -> Unit = remember(normalizedPageKey, viewModel) {
        { target ->
            if (target.isNotBlank()) {
                scope.launch {
                    if (viewModel.canNavigateToWikiTarget(target)) {
                        readingNavState.handleWikiLinkClick(target)
                    }
                }
            }
        }
    }
    val onExternalLinkClickStable: (String) -> Unit = remember(normalizedPageKey) {
        { url -> openExternalUrl(url) }
    }

    fun handleOfflineSaveOrUpdate(data: LoadedArticle) {
        viewModel.saveArticleOffline(
            data = data,
            scrollIndex = listState.firstVisibleItemIndex,
            scrollOffset = listState.firstVisibleItemScrollOffset
        )
    }

    fun handleRemoveOffline(data: LoadedArticle) {
        val targetTitle = data.summary.title.ifBlank { resolvedTitle }
        viewModel.removeOfflineArticle(targetTitle)
    }

    fun handleToggleWatch(data: LoadedArticle) {
        viewModel.toggleWatch(
            data = data,
            activeWatchTitle = activeWatchTitle,
            isCurrentlyWatched = isCurrentArticleWatched
        )
    }

    fun handleLoadMoreCategoryMembers(data: LoadedArticle, token: String) {
        viewModel.loadMoreCategoryMembers(data, token)
    }

    fun toggleLinkOpenMode(nextMode: Int) {
        viewModel.setLinkOpenMode(nextMode)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(if (nextMode == 1) "在原页面打开" else "在新页面打开")
        }
    }

    ThbImmersiveArticleTheme(
        seedColor = if (immersiveThemeEnabled) extractedHeroSeed else null
    ) {
        Box(modifier = modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalContentRatingPolicy provides readingDisplayDefaults.contentRating,
                LocalRatedImageRevealController provides ratedImageRevealController,
                LocalMusicSearchRequester provides { request -> activeMusicSearchRequest = request },
                LocalArticleTabberState provides ArticleTabberStateController(
                    activeTabs = uiState.activeTabberTabs,
                    onSelectTab = viewModel::setTabberTab
                )
            ) {
                SupportingPaneScaffold(
                    directive = effectiveDirective,
                    value = supportingNavigator.scaffoldValue,
                    modifier = Modifier.fillMaxSize(),
                    mainPane = {
                        AnimatedPane {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.background)
                                    .nestedScroll(toolbarChrome.nestedScrollConnection)
                            ) {
                                val loadStage = when {
                                    isLoading -> 0
                                    errorMsg != null -> 1
                                    article != null -> 2
                                    else -> 0
                                }
                                AnimatedContent(
                                    targetState = loadStage,
                                    transitionSpec = {
                                        if (targetState == 2) {
                                            fadeIn(animationSpec = tween(380, easing = FastOutSlowInEasing)) togetherWith
                                                (fadeOut(animationSpec = tween(220)) + scaleOut(targetScale = 0.92f, animationSpec = tween(220)))
                                        } else {
                                            fadeIn(animationSpec = tween(240)) togetherWith fadeOut(animationSpec = tween(180))
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                    label = "articleLoadTransition"
                                ) { stage ->
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        when (stage) {
                                            0 -> ExpressiveLoadingView(
                                                message = "少女祈祷中…",
                                                modifier = Modifier.align(Alignment.Center)
                                            )

                                            1 -> ArticleLoadErrorCard(
                                                errorMsg = errorMsg,
                                                onRetry = { loadArticle(forceRefresh = true) },
                                                modifier = Modifier.align(Alignment.Center)
                                            )

                                            2 -> {
                                                val data = article ?: return@Box
                                                val shouldAnimateEntrance = revealedArticleTitle != normalizedPageKey
                                                LaunchedEffect(normalizedPageKey) {
                                                    if (revealedArticleTitle != normalizedPageKey) {
                                                        delay(520)
                                                        revealedArticleTitle = normalizedPageKey
                                                    }
                                                }
                                                ArticleMainFeedContent(
                                                    title = title,
                                                    data = data,
                                                    listState = listState,
                                                    toolbarHazeState = toolbarChrome.hazeState,
                                                    adaptive = adaptive,
                                                    isFavorite = isFavorite,
                                                    extractedHeroSeed = extractedHeroSeed,
                                                    shouldAnimateEntrance = shouldAnimateEntrance,
                                                    isCurrentArticleWatched = isCurrentArticleWatched,
                                                    isWatchUpdating = isWatchUpdating,
                                                    isHistoricalSnapshot = isHistoricalSnapshot,
                                                    isSandboxPage = readingNavState.isSandboxPage,
                                                    hasEditableSections = readingNavState.editableNumericSections.isNotEmpty(),
                                                    canOpenEditor = effectiveOnOpenEditor != null,
                                                    isLoggedIn = authState is AuthSessionState.LoggedIn,
                                                    talkPair = talkPair,
                                                    isSiteDiscussionBoard = isSiteDiscussionBoard,
                                                    fontScale = fontScale,
                                                    revealedHeimuIds = revealedHeimuIds,
                                                    activeSearchHitKey = readingNavState.activeSearchHitKey,
                                                    leadFeedItems = readingNavState.leadFeedItems,
                                                    sectionFeedItems = readingNavState.sectionFeedItems,
                                                    tableScrollStates = tableScrollStates,
                                                    onTableSortChange = readingNavState::updateTableSort,
                                                    flowState = flowState,
                                                    categoryMembers = categoryMembers,
                                                    isLoadingMoreCategory = isLoadingMoreCategory,
                                                    showHiddenCategories = readingDisplayDefaults.showHiddenCategories,
                                                    onOpenArticle = onOpenArticle,
                                                    onToggleFavorite = {
                                                        viewModel.toggleFavorite(data.summary, isFavorite)
                                                    },
                                                    onToggleWatch = if (!isHistoricalSnapshot && !data.isEmptyTalkPage && !data.isMissingPage) {
                                                        { handleToggleWatch(data) }
                                                    } else null,
                                                    onShareClick = { shareCurrentArticle() },
                                                    onEditClick = if (
                                                        editingCapabilities.canShowArticleEditAction(
                                                            isHistoricalSnapshot = isHistoricalSnapshot,
                                                            isEmptyTalkPage = data.isEmptyTalkPage,
                                                            isMissingPage = data.isMissingPage,
                                                            hasCallback = effectiveOnOpenEditor != null
                                                        )
                                                    ) {
                                                        { handleTopEditAction() }
                                                    } else null,
                                                    onPropertiesClick = if (onPivotSemanticSearch != null && !data.isMissingPage) {
                                                        {
                                                            viewModel.loadSemanticProperties(data.summary.title.ifBlank { cleanRequestTitle })
                                                            showSemanticSheet = true
                                                        }
                                                    } else null,
                                                    onWhatLinksHereClick = if (!data.isEmptyTalkPage && !isSiteDiscussionBoard) {
                                                        {
                                                            val targetTitle = data.summary.title.ifBlank { activeWatchTitle }
                                                            onOpenArticle("特殊:链入页面/$targetTitle")
                                                        }
                                                    } else null,
                                                    onPageInfoClick = if (!data.isEmptyTalkPage && !data.isMissingPage && !isSiteDiscussionBoard) {
                                                        {
                                                            val targetTitle = data.summary.title.ifBlank { activeWatchTitle }
                                                            onOpenArticle("特殊:页面信息/$targetTitle")
                                                        }
                                                    } else null,
                                                    onRecentChangesLinkedClick = if (!data.isEmptyTalkPage && !data.isMissingPage && !isSiteDiscussionBoard) {
                                                        {
                                                            val targetTitle = data.summary.title.ifBlank { activeWatchTitle }
                                                            onOpenArticle("特殊:链出更改/$targetTitle")
                                                        }
                                                    } else null,
                                                    onCiteThisPageClick = if (!data.isEmptyTalkPage && !data.isMissingPage && !isSiteDiscussionBoard) {
                                                        {
                                                            val targetTitle = data.summary.title.ifBlank { activeWatchTitle }
                                                            val snapRevId = activeRevisionSnapshot?.revId?.takeIf { it > 0L }
                                                            val routeTarget = if (snapRevId != null) {
                                                                "特殊:引用此页面/$targetTitle?id=$snapRevId"
                                                            } else {
                                                                "特殊:引用此页面/$targetTitle"
                                                            }
                                                            onOpenArticle(routeTarget)
                                                        }
                                                    } else null,
                                                    onInspectAsTemplateClick = if (
                                                        onOpenTemplateInspector != null &&
                                                        !data.isEmptyTalkPage &&
                                                        !data.isMissingPage &&
                                                        !isSiteDiscussionBoard
                                                    ) {
                                                        {
                                                            val targetTitle = data.summary.title.ifBlank { activeWatchTitle }
                                                            onOpenTemplateInspector(
                                                                cc.thbwiki.reader.data.template.WikitextTemplateAnalyzer
                                                                    .encodeRawPageAsTemplateTarget(targetTitle)
                                                            )
                                                        }
                                                    } else null,
                                                    onSwitchTalkPeer = { peerTitle ->
                                                        saveSessionSnapshot()
                                                        (onSwitchNamespacePeer ?: onOpenArticle).invoke(peerTitle)
                                                    },
                                                    onHistoryClick = if (canShowHistoryEntry) {
                                                        { showHistorySheet = true }
                                                    } else null,
                                                    isSavedOffline = isSavedOffline,
                                                    isOfflineSaving = isOfflineSaving,
                                                    onOfflineClick = if (
                                                        !isHistoricalSnapshot &&
                                                        !data.isEmptyTalkPage &&
                                                        !data.isMissingPage &&
                                                        data.activeQueryParams.isEmpty()
                                                    ) {
                                                        { handleOfflineSaveOrUpdate(data) }
                                                    } else null,
                                                    onRemoveOfflineClick = if (
                                                        isSavedOffline &&
                                                        !isHistoricalSnapshot &&
                                                        !data.isEmptyTalkPage &&
                                                        !data.isMissingPage
                                                    ) {
                                                        { handleRemoveOffline(data) }
                                                    } else null,
                                                    onRefreshFromOffline = { loadArticle(forceRefresh = true) },
                                                    onDownloadFile = ::downloadFile,
                                                    onImageClick = openArticleImage,
                                                    onReturnToLatestVersion = ::returnToLatestVersion,
                                                    onInspectRevisionDiff = { activeDiffTarget = it },
                                                    onOpenHistorySheet = { showHistorySheet = true },
                                                    onOpenUserProfile = onOpenUserProfile,
                                                    onRequestOpenEditor = ::requestOpenEditor,
                                                    onOpenEditScopeSheet = { showEditScopeSheet = true },
                                                    onRedrawRandom = { loadArticle(forceRefresh = true) },
                                                    onExternalLinkClick = onExternalLinkClickStable,
                                                    onWikiLinkClick = { target ->
                                                        scope.launch {
                                                            if (viewModel.canNavigateToWikiTarget(target)) {
                                                                readingNavState.handleWikiLinkClick(target)
                                                            }
                                                        }
                                                    },
                                                    onToggleHeimu = onToggleHeimuStable,
                                                    onRedLinkClick = onRedLinkClickStable,
                                                    onFootnoteClick = ::handleFootnoteClick,
                                                    onToggleSectionCollapse = { idx ->
                                                        viewModel.toggleSectionCollapse(idx)
                                                    },
                                                    onReturnToSubjectFromEmptyTalk = { subject ->
                                                        (onSwitchNamespacePeer ?: onOpenArticle).invoke(subject)
                                                    },
                                                    onLoadMoreCategoryMembers = { token ->
                                                        handleLoadMoreCategoryMembers(data, token)
                                                    },
                                                    missingPagePreflight = missingPagePreflight,
                                                    isLoadingMissingPreflight = isLoadingMissingPreflight,
                                                    missingPreflightError = missingPreflightError,
                                                    onCreateMissingPage = { skeleton: CreatePageSkeleton ->
                                                        val target = missingPagePreflight?.canonicalTitle?.ifBlank { data.summary.title }
                                                            ?: data.summary.title
                                                        effectiveOnOpenEditor?.invoke(
                                                            ArticleEditRequest(
                                                                title = target,
                                                                displayTitle = target,
                                                                isCreateNewPage = true,
                                                                initialTemplateContent = skeleton.wikitext,
                                                                initialSummary = skeleton.defaultSummary
                                                            )
                                                        )
                                                    },
                                                    onRequestLoginForMissingPage = {
                                                        pendingEditAfterLogin = null
                                                        showEditLoginSheet = true
                                                    },
                                                    onRefreshMissingPage = { loadArticle(forceRefresh = true) },
                                                    onRetryMissingPreflight = {
                                                        viewModel.checkMissingPagePreflightIfNeeded(
                                                            shouldRun = editingCapabilities.shouldRunMissingPagePreflight(
                                                                article?.isMissingPage == true,
                                                                resolvedTitle
                                                            ) && effectiveOnOpenEditor != null,
                                                            resolvedTitle = resolvedTitle,
                                                            authUserId = loggedInUser?.userId,
                                                            force = true
                                                        )
                                                    },
                                                    onBackFromMissingPage = onBack,
                                                    onOpenHotCat = if (
                                                        editingCapabilities.canShowHotCatAction(
                                                            isHistoricalSnapshot = isHistoricalSnapshot,
                                                            isEmptyTalkPage = data.isEmptyTalkPage,
                                                            isMissingPage = data.isMissingPage,
                                                            namespaceId = data.summary.namespace,
                                                            hasCallback = effectiveOnOpenEditor != null
                                                        ) &&
                                                        HotCatEngine.isSupportedForPage(
                                                            data.summary.title,
                                                            data.summary.namespace
                                                        )
                                                    ) {
                                                        { showHotCatSheet = true }
                                                    } else null
                                                )

                                                if (!data.isMissingPage) {
                                                    ArticleBottomFloatingControls(
                                                    showBackToTop = showBackToTop,
                                                    toolbarProgress = toolbarChrome.toolbarProgress,
                                                    isDarkTheme = toolbarChrome.isDarkTheme,
                                                    toolbarHazeState = toolbarChrome.hazeState,
                                                    toolbarGlassStyle = toolbarChrome.glassStyle,
                                                    hasTocSections = readingNavState.tocSections.isNotEmpty(),
                                                    canShowInPageSearch = !isDslArticle && (data.leadBlocks.isNotEmpty() || data.parsedSections.isNotEmpty()),
                                                    showSearchBar = readingNavState.showSearchBar,
                                                    totalComments = commentsState.latestComments.size.coerceAtLeast(commentsState.popularComments.size),
                                                    showNavboxOrBreadcrumbAction = navboxes.isNotEmpty() || readingNavState.showBreadcrumbBar,
                                                    isFavorite = isFavorite,
                                                    onBackToTop = {
                                                        toolbarChrome.toolbarVisible = true
                                                        scope.launch { listState.animateScrollToItem(0) }
                                                    },
                                                    onTocClick = {
                                                        if (showDualPane) {
                                                            activeSupportingTab = 0
                                                            isSupportingPaneOpen = true
                                                        } else {
                                                            showTocSheet = true
                                                        }
                                                    },
                                                    onToggleSearchClick = readingNavState::toggleSearchBar,
                                                    onCommentsClick = {
                                                        if (showDualPane) {
                                                            activeSupportingTab = 2
                                                            isSupportingPaneOpen = true
                                                        } else {
                                                            commentsState.showCommentsSheet = true
                                                        }
                                                    },
                                                    onNavboxClick = {
                                                        if (showDualPane) {
                                                            activeSupportingTab = 1
                                                            isSupportingPaneOpen = true
                                                        } else {
                                                            showNavboxSheet = true
                                                        }
                                                    },
                                                    onToggleFavoriteClick = {
                                                        viewModel.toggleFavorite(data.summary, isFavorite)
                                                    },
                                                    onFontSheetClick = { showFontSheet = true }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                ArticleTopChromeOverlay(
                                    isInPlaceQueryLoading = isInPlaceQueryLoading,
                                    showStickyBar = showStickyBar,
                                    hasArticle = article != null,
                                    showSearchBar = readingNavState.showSearchBar,
                                    displayTitle = article?.summary?.displayTitle ?: cleanRequestTitle,
                                    revisionSnapshot = article?.revisionSnapshot,
                                    showDualPane = showDualPane,
                                    isSupportingPaneOpen = isSupportingPaneOpen,
                                    linkModeFabEnabled = linkModeFabEnabled,
                                    linkOpenMode = linkOpenMode,
                                    canShowEditAction = editingCapabilities.canShowArticleEditAction(
                                        isHistoricalSnapshot = isHistoricalSnapshot,
                                        isEmptyTalkPage = article?.isEmptyTalkPage == true,
                                        isMissingPage = article?.isMissingPage == true,
                                        hasCallback = effectiveOnOpenEditor != null
                                    ),
                                    isSandboxPage = readingNavState.isSandboxPage,
                                    searchQuery = readingNavState.searchQuery,
                                    safeSearchHitIdx = readingNavState.safeSearchHitIdx,
                                    totalSearchHits = readingNavState.searchHits.size,
                                    onReturnToLatestVersion = ::returnToLatestVersion,
                                    onToggleSupportingPane = { isSupportingPaneOpen = !isSupportingPaneOpen },
                                    onToggleLinkOpenMode = ::toggleLinkOpenMode,
                                    onDetachLinkModeFab = {
                                        viewModel.setLinkModeFabEnabled(
                                            enabled = true,
                                            snackbarMessage = "已转为可拖动悬浮按钮（长按可归位顶栏）"
                                        )
                                    },
                                    onEditClick = ::handleTopEditAction,
                                    onShareClick = ::shareCurrentArticle,
                                    onBack = onBack,
                                    onSearchQueryChange = { readingNavState.searchQuery = it },
                                    onPreviousSearchHit = { readingNavState.navigateSearchHit(-1) },
                                    onNextSearchHit = { readingNavState.navigateSearchHit(1) },
                                    onClearSearchQuery = readingNavState::clearSearchQuery,
                                    onCloseSearchBar = readingNavState::closeSearchBar
                                )

                                ArticleLinkModeDraggableFab(
                                    linkModeFabEnabled = linkModeFabEnabled,
                                    linkModeFabXFraction = linkModeFabXFraction,
                                    linkModeFabYFraction = linkModeFabYFraction,
                                    linkOpenMode = linkOpenMode,
                                    onToggleLinkOpenMode = ::toggleLinkOpenMode,
                                    onDockToTopBar = {
                                        viewModel.setLinkModeFabEnabled(
                                            enabled = false,
                                            snackbarMessage = "已归位至顶栏分享按钮左侧"
                                        )
                                    },
                                    onPersistPosition = { xFrac, yFrac ->
                                        viewModel.setLinkModeFabPosition(xFrac, yFrac)
                                    }
                                )

                                SnackbarHost(
                                    hostState = snackbarHostState,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .navigationBarsPadding()
                                        .padding(bottom = 86.dp)
                                )

                                if (showSemanticSheet && onPivotSemanticSearch != null) {
                                    val semanticTitle = article?.summary?.title ?: cleanRequestTitle
                                    LaunchedEffect(semanticTitle) {
                                        viewModel.loadSemanticProperties(semanticTitle)
                                    }
                                    ArticlePropertiesBottomSheet(
                                        articleTitle = semanticTitle,
                                        properties = uiState.semanticProperties,
                                        isLoading = uiState.isLoadingSemanticProperties,
                                        onDismiss = { showSemanticSheet = false },
                                        onPivotSearch = { req ->
                                            showSemanticSheet = false
                                            onPivotSemanticSearch(req)
                                        }
                                    )
                                }

                                activeMusicSearchRequest?.let { musicReq ->
                                    MusicSearchBottomSheet(
                                        request = musicReq,
                                        onDismiss = { activeMusicSearchRequest = null }
                                    )
                                }
                            }
                        }
                    },
                    supportingPane = {
                        if (showDualPane) {
                            AnimatedPane {
                                ArticleSupportingPane(
                                    title = title,
                                    pageId = article?.summary?.pageId ?: 0,
                                    tocSections = readingNavState.tocSections,
                                    navboxes = navboxes,
                                    breadcrumbs = if (readingNavState.showBreadcrumbBar) readingNavState.displayBreadcrumbs else emptyList(),
                                    onDismissBreadcrumbs = readingNavState::dismissBreadcrumbs,
                                    commentsState = commentsState,
                                    authState = authState,
                                    onRefreshComments = {
                                        article?.summary?.pageId?.let { pid -> commentsState.reloadComments(pid, forceRefresh = true) }
                                    },
                                    activeTab = activeSupportingTab,
                                    onActiveTabChange = { activeSupportingTab = it },
                                    onSectionClick = { index, anchor, secTitle ->
                                        readingNavState.scrollToSection(index, anchor, secTitle)
                                    },
                                    onOpenArticle = onOpenArticle,
                                    onOpenUserProfile = onOpenUserProfile,
                                    onClosePane = { isSupportingPaneOpen = false }
                                )
                            }
                        }
                    }
                )
            }

            ArticleOverlaysHost(
                context = context,
                scope = scope,
                authRepository = viewModel.authRepository,
                hotCatRepository = viewModel.hotCatRepository,
                extraApi = viewModel.extraApi,
                onFetchPageRevisions = { t, token -> viewModel.fetchPageRevisions(t, token) },
                onFontScaleChange = viewModel::setFontScale,
                onHeadingWeightOffsetChange = viewModel::setHeadingWeightOffset,
                onBodyWeightOffsetChange = viewModel::setBodyWeightOffset,
                onThemeModeSelect = viewModel::setThemeMode,
                onThemeSeedSelect = viewModel::setThemeSeedIndex,
                onImmersiveThemeToggle = viewModel::setImmersiveThemeEnabled,
                snackbarHostState = snackbarHostState,
                article = article,
                resolvedTitle = resolvedTitle,
                cleanRequestTitle = cleanRequestTitle,
                activeRevisionSnapshot = activeRevisionSnapshot,
                authState = authState,
                navboxes = navboxes,
                fontScale = fontScale,
                headingWeightOffset = headingWeightOffset,
                bodyWeightOffset = bodyWeightOffset,
                themeMode = themeMode,
                themeSeedIndex = themeSeedIndex,
                immersiveThemeEnabled = immersiveThemeEnabled,
                revealedHeimuIds = revealedHeimuIds,
                readingNavState = readingNavState,
                commentsState = commentsState,
                flowState = flowState,
                viewerImage = viewerImage,
                onDismissViewerImage = { viewerImage = null },
                activeFootnote = activeFootnote,
                onDismissFootnote = { activeFootnote = null },
                showTocSheet = showTocSheet,
                onDismissTocSheet = { showTocSheet = false },
                showNavboxSheet = showNavboxSheet,
                onDismissNavboxSheet = { showNavboxSheet = false },
                showHistorySheet = showHistorySheet,
                onDismissHistorySheet = { showHistorySheet = false },
                activeDiffTarget = activeDiffTarget,
                onActiveDiffTargetChange = { activeDiffTarget = it },
                showEditScopeSheet = showEditScopeSheet,
                onDismissEditScopeSheet = { showEditScopeSheet = false },
                showEditLoginSheet = showEditLoginSheet,
                pendingEditAfterLogin = pendingEditAfterLogin,
                onClearPendingEditAfterLogin = { pendingEditAfterLogin = null },
                onDismissEditLoginSheet = { showEditLoginSheet = false },
                showFontSheet = showFontSheet,
                onDismissFontSheet = { showFontSheet = false },
                showHotCatSheet = showHotCatSheet,
                onDismissHotCatSheet = { showHotCatSheet = false },
                onHotCatEditPublished = { loadArticle(forceRefresh = true) },
                onRequestHotCatLogin = {
                    pendingEditAfterLogin = null
                    showEditLoginSheet = true
                },
                onOpenEditor = effectiveOnOpenEditor,
                onRequestOpenEditor = ::requestOpenEditor,
                onPreviewHistoricalRevision = ::previewHistoricalRevision,
                onReturnToLatestVersion = ::returnToLatestVersion,
                onSaveSessionSnapshot = ::saveSessionSnapshot,
                onToggleHeimu = onToggleHeimuStable,
                onRedLinkClick = onRedLinkClickStable,
                onExternalLinkClick = onExternalLinkClickStable,
                onOpenArticle = onOpenArticle,
                onOpenUserProfile = onOpenUserProfile
            )
        }
    }
}
