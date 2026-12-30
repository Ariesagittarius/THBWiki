package cc.thbwiki.reader.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.editor.CreatePagePreflightResult
import cc.thbwiki.reader.data.editor.HotCatRepository
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.CategoryMembersPage
import cc.thbwiki.reader.data.model.ContentOrigin
import cc.thbwiki.reader.data.model.FlowPostItem
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.FlowTopicItem
import cc.thbwiki.reader.data.model.OfflineReadingState
import cc.thbwiki.reader.data.model.PageRevisionsPage
import cc.thbwiki.reader.data.model.SubjectSemanticProperty
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.network.UserProfileExtraApi
import cc.thbwiki.reader.data.parser.templates.flow.FlowTopicPageResult
import cc.thbwiki.reader.data.repository.ArticleGateway
import cc.thbwiki.reader.data.repository.LoadedArticle
import cc.thbwiki.reader.data.repository.OfflineSaveResult
import cc.thbwiki.reader.data.settings.ReadingDisplayDefaultsSnapshot
import cc.thbwiki.reader.ui.components.FLOW_THREAD_MAX_COMMENT_LENGTH
import cc.thbwiki.reader.ui.screens.ArticleSessionCache
import cc.thbwiki.reader.ui.screens.CachedArticleSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class SavedRevisionSnapshotDto(
    val title: String,
    val revId: Long,
    val parentId: Long = 0L,
    val namespace: Int = 0,
    val user: String = "",
    val userId: Int = 0,
    val timestampIso: String = "",
    val comment: String = "",
    val sizeBytes: Int? = null,
    val sizeDiff: Int? = null,
    val isMinor: Boolean = false,
    val isNewPage: Boolean = parentId <= 0L,
    val tags: List<String> = emptyList()
)

@Immutable
data class ArticleUiState(
    val requestTitle: String = "",
    val parsedRequestRef: WikiTargetRef = WikiTargetRef(""),
    val activeRevisionSnapshot: ArticleRevisionSnapshot? = null,
    val article: LoadedArticle? = null,
    val loadedRouteTarget: String? = null,
    val isLoading: Boolean = true,
    val isInPlaceQueryLoading: Boolean = false,
    val errorMsg: String? = null,
    val categoryMembers: CategoryMembersPage? = null,
    val isLoadingMoreCategory: Boolean = false,
    val isWatchUpdating: Boolean = false,
    val isOfflineSaving: Boolean = false,
    val revealedHeimuIds: Set<String> = emptySet(),
    val collapsedSectionIndices: Set<String> = emptySet(),
    val activeTabberTabs: Map<String, Int> = emptyMap(),
    val activeTocAnchor: String? = null,
    val restoredHeroSeed: Color? = null,
    val initialScrollIndex: Int = 0,
    val initialScrollOffset: Int = 0,
    val initialPopularScrollIndex: Int = 0,
    val initialPopularScrollOffset: Int = 0,
    val initialLatestScrollIndex: Int = 0,
    val initialLatestScrollOffset: Int = 0,
    val restoredFromCache: Boolean = false,
    // Missing-page creation preflight
    val missingPagePreflight: CreatePagePreflightResult? = null,
    val isLoadingMissingPreflight: Boolean = false,
    val missingPreflightError: String? = null,
    // SMW Semantic Properties
    val semanticProperties: List<SubjectSemanticProperty> = emptyList(),
    val isLoadingSemanticProperties: Boolean = false,
    val semanticPropertiesLoadedForTitle: String? = null,
    // FlowThread comments
    val popularComments: List<FlowThreadComment> = emptyList(),
    val latestComments: List<FlowThreadComment> = emptyList(),
    val commentsLoaded: Boolean = false,
    val isLoadingComments: Boolean = false,
    val commentDraft: String = "",
    val replyTargetComment: FlowThreadComment? = null,
    val isSubmittingComment: Boolean = false,
    val commentSubmitError: String? = null,
    val showCommentsSheet: Boolean = false,
    val commentTabIndex: Int = 0,
    val expandedCommentThreadIds: List<String> = emptyList(),
    val showCommentLoginSheet: Boolean = false,
    val reopenCommentsSheetAfterLogin: Boolean = false,
    val pendingReplyAfterLogin: FlowThreadComment? = null,
    val pendingFlowNewTopicAfterLogin: Boolean = false,
    val openedProfileFromComments: Boolean = false,
    // StructuredDiscussions (Extension:Flow)
    val flowExtraTopics: List<FlowTopicItem> = emptyList(),
    val flowNextOffset: String? = null,
    val flowNextOffsetId: String? = null,
    val flowHasMoreTopics: Boolean = false,
    val flowIsLoadingMore: Boolean = false,
    val flowLoadMoreError: String? = null,
    val flowComposerOpen: Boolean = false,
    val flowComposerIsNewTopic: Boolean = false,
    val flowReplyTopic: FlowTopicItem? = null,
    val flowReplyPost: FlowPostItem? = null,
    val flowTopicTitleDraft: String = "",
    val flowBodyDraft: String = "",
    val isSubmittingFlow: Boolean = false,
    val flowSubmitError: String? = null
)

sealed interface ArticleUiEffect {
    data class ShowSnackbar(
        val message: String,
        val actionLabel: String? = null,
        val requestLoginOnAction: Boolean = false,
        val removeOfflineOnAction: String? = null
    ) : ArticleUiEffect

    data class ShowToast(val message: String) : ArticleUiEffect
    data class PendingScrollAnchor(val anchor: String) : ArticleUiEffect
    data class RestoreScrollPosition(val index: Int, val offset: Int) : ArticleUiEffect
    data object ScrollToTop : ArticleUiEffect
    data object RequestCommentInputFocus : ArticleUiEffect
}

class ArticleViewModel(
    private val gateway: ArticleGateway,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    val authRepository: AuthRepository get() = gateway.authRepository
    val hotCatRepository: HotCatRepository get() = gateway.hotCatRepository
    val extraApi: UserProfileExtraApi get() = gateway.extraApi

    val authSessionState: StateFlow<AuthSessionState> get() = gateway.authSessionState
    val watchedStates: StateFlow<Map<String, Boolean>> get() = gateway.watchedStates
    val readingDisplayDefaults: StateFlow<ReadingDisplayDefaultsSnapshot> get() = gateway.readingDisplayDefaults

    val fontScale: StateFlow<Float> = gateway.fontScale
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 1.0f)
    val themeSeedIndex: StateFlow<Int> = gateway.themeSeedIndex
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0)
    val themeMode: StateFlow<Int> = gateway.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0)
    val linkOpenMode: StateFlow<Int> = gateway.linkOpenMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0)
    val linkModeFabEnabled: StateFlow<Boolean> = gateway.linkModeFabEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)
    val linkModeFabXFraction: StateFlow<Float> = gateway.linkModeFabXFraction
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 1f)
    val linkModeFabYFraction: StateFlow<Float> = gateway.linkModeFabYFraction
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0.58f)
    val headingWeightOffset: StateFlow<Int> = gateway.headingWeightOffset
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0)
    val bodyWeightOffset: StateFlow<Int> = gateway.bodyWeightOffset
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0)
    val immersiveThemeEnabled: StateFlow<Boolean> = gateway.immersiveThemeEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)

    private val json = Json { ignoreUnknownKeys = true }
    private val tabberMapSerializer = MapSerializer(String.serializer(), Int.serializer())

    private val _uiState = MutableStateFlow(restoreInitialState())
    val uiState: StateFlow<ArticleUiState> = _uiState.asStateFlow()

    val isFavorite: StateFlow<Boolean> = _uiState
        .map { state ->
            state.article?.summary?.title?.takeIf { it.isNotBlank() }
                ?: state.parsedRequestRef.pageTitle.ifBlank { state.requestTitle }
        }
        .distinctUntilChanged()
        .flatMapLatest { title ->
            if (title.isBlank()) flowOf(false) else gateway.observeIsFavorite(title)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)

    val isSavedOffline: StateFlow<Boolean> = _uiState
        .map { state ->
            state.article?.summary?.title?.takeIf { it.isNotBlank() }
                ?: state.parsedRequestRef.pageTitle.ifBlank { state.requestTitle }
        }
        .distinctUntilChanged()
        .flatMapLatest { title ->
            if (title.isBlank()) flowOf(false) else gateway.observeIsOffline(title)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)

    private val _effects = ThbEventChannel<ArticleUiEffect>()
    val effects = _effects.events

    private var activeLoadJob: Job? = null
    private var commentsLoadJob: Job? = null
    private var preflightJob: Job? = null
    private var semanticPropsJob: Job? = null
    private var hasInitializedRoute = false
    private var handledInPlaceReloadNonce = 0
    private var handledExternalRefreshNonce = 0
    private var lastPreflightKey: String? = null
    private var lastWatchStatusKey: String? = null

    private fun restoreInitialState(): ArticleUiState {
        val savedTitle = savedStateHandle.get<String>(KEY_TITLE).orEmpty()
        val parsed = if (savedTitle.isNotBlank()) WikiTargetRef.parse(savedTitle) else WikiTargetRef("")
        val savedRev = savedStateHandle.get<String>(KEY_REVISION_JSON)?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching {
                val dto = json.decodeFromString<SavedRevisionSnapshotDto>(raw)
                ArticleRevisionSnapshot(
                    title = dto.title,
                    revId = dto.revId,
                    parentId = dto.parentId,
                    namespace = dto.namespace,
                    user = dto.user,
                    userId = dto.userId,
                    timestampIso = dto.timestampIso,
                    comment = dto.comment,
                    sizeBytes = dto.sizeBytes,
                    sizeDiff = dto.sizeDiff,
                    isMinor = dto.isMinor,
                    isNewPage = dto.isNewPage,
                    tags = dto.tags
                )
            }.getOrNull()
        }
        val savedTabbers = savedStateHandle.getJson(KEY_TABBER_TABS_JSON, tabberMapSerializer).orEmpty()
        return ArticleUiState(
            requestTitle = savedTitle,
            parsedRequestRef = parsed,
            activeRevisionSnapshot = savedRev,
            collapsedSectionIndices = savedStateHandle.get<ArrayList<String>>(KEY_COLLAPSED_SECTIONS)?.toSet() ?: emptySet(),
            revealedHeimuIds = savedStateHandle.get<ArrayList<String>>(KEY_REVEALED_HEIMU)?.toSet() ?: emptySet(),
            activeTabberTabs = savedTabbers,
            activeTocAnchor = savedStateHandle.get<String>(KEY_ACTIVE_TOC_ANCHOR)?.takeIf { it.isNotBlank() },
            initialScrollIndex = savedStateHandle.get<Int>(KEY_SCROLL_INDEX) ?: 0,
            initialScrollOffset = savedStateHandle.get<Int>(KEY_SCROLL_OFFSET) ?: 0,
            commentDraft = savedStateHandle.get<String>(KEY_COMMENT_DRAFT).orEmpty(),
            commentTabIndex = savedStateHandle.get<Int>(KEY_COMMENT_TAB_INDEX) ?: 0,
            showCommentsSheet = savedStateHandle.get<Boolean>(KEY_COMMENTS_SHEET_OPEN) ?: false,
            expandedCommentThreadIds = savedStateHandle.get<ArrayList<String>>(KEY_EXPANDED_THREADS) ?: emptyList(),
            flowComposerOpen = savedStateHandle.get<Boolean>(KEY_FLOW_COMPOSER_OPEN) ?: false,
            flowComposerIsNewTopic = savedStateHandle.get<Boolean>(KEY_FLOW_COMPOSER_IS_NEW) ?: false,
            flowTopicTitleDraft = savedStateHandle.get<String>(KEY_FLOW_TOPIC_TITLE_DRAFT).orEmpty(),
            flowBodyDraft = savedStateHandle.get<String>(KEY_FLOW_BODY_DRAFT).orEmpty()
        )
    }

    fun bindRoute(
        title: String,
        initialRevisionSnapshot: ArticleRevisionSnapshot? = null,
        inPlaceReloadNonce: Int = 0,
        externalRefreshNonce: Int = 0
    ) {
        val parsed = WikiTargetRef.parse(title)
        val current = _uiState.value

        if (!hasInitializedRoute) {
            hasInitializedRoute = true
            handledInPlaceReloadNonce = inPlaceReloadNonce
            handledExternalRefreshNonce = externalRefreshNonce
            val effectiveRev = current.activeRevisionSnapshot ?: initialRevisionSnapshot
            persistRouteToHandle(title, effectiveRev)
            _uiState.update {
                it.copy(
                    requestTitle = title,
                    parsedRequestRef = parsed,
                    activeRevisionSnapshot = effectiveRev
                )
            }
            if (effectiveRev != null) {
                loadArticle(forceRefresh = false)
            } else {
                val cached = if (!parsed.hasQueryParams) ArticleSessionCache.get(title) else null
                if (cached != null) {
                    applyWarmCacheSession(title, parsed, cached)
                    val targetAnchor = parsed.fragment ?: cached.article.initialAnchor
                    if (!targetAnchor.isNullOrBlank()) {
                        _effects.trySend(ArticleUiEffect.PendingScrollAnchor(targetAnchor))
                    }
                    if (!cached.article.isEmptyTalkPage && !cached.article.isMissingPage) {
                        loadCommentsIfNeeded(cached.article)
                    }
                } else {
                    loadArticle(forceRefresh = parsed.hasQueryParams)
                }
            }
            return
        }

        if (externalRefreshNonce > handledExternalRefreshNonce) {
            handledExternalRefreshNonce = externalRefreshNonce
            loadArticle(forceRefresh = true)
            return
        }

        val reloadNonceChanged = inPlaceReloadNonce != handledInPlaceReloadNonce
        if (reloadNonceChanged) {
            handledInPlaceReloadNonce = inPlaceReloadNonce
        }
        val titleChanged = current.requestTitle != title
        if (titleChanged || reloadNonceChanged) {
            persistRouteToHandle(title, current.activeRevisionSnapshot)
            _uiState.update {
                it.copy(
                    requestTitle = title,
                    parsedRequestRef = parsed
                )
            }
            if (current.article != null && current.article.revisionSnapshot == null) {
                loadArticle(
                    forceRefresh = parsed.hasQueryParams || reloadNonceChanged,
                    keepExistingContent = true
                )
            } else {
                loadArticle(forceRefresh = parsed.hasQueryParams || reloadNonceChanged)
            }
        }
    }

    private fun applyWarmCacheSession(
        title: String,
        parsed: WikiTargetRef,
        cached: CachedArticleSession
    ) {
        val primaryFlow = findPrimaryFlowBlock(cached.article)
        val mergedHeimu = _uiState.value.revealedHeimuIds + cached.revealedHeimuIds
        val mergedCollapsed = _uiState.value.collapsedSectionIndices + cached.collapsedSectionIndices
        val mergedTabbers = cached.activeTabberTabs + _uiState.value.activeTabberTabs
        _uiState.update {
            it.copy(
                requestTitle = title,
                parsedRequestRef = parsed,
                article = cached.article,
                loadedRouteTarget = title,
                categoryMembers = cached.categoryMembers,
                popularComments = cached.popularComments,
                latestComments = cached.latestComments,
                commentsLoaded = cached.commentsLoaded,
                isLoading = false,
                isInPlaceQueryLoading = false,
                errorMsg = null,
                revealedHeimuIds = mergedHeimu,
                collapsedSectionIndices = mergedCollapsed,
                activeTabberTabs = mergedTabbers,
                restoredHeroSeed = cached.extractedHeroSeed,
                initialScrollIndex = if (parsed.fragment != null) 0 else {
                    savedStateHandle.get<Int>(KEY_SCROLL_INDEX) ?: cached.firstVisibleItemIndex
                },
                initialScrollOffset = if (parsed.fragment != null) 0 else {
                    savedStateHandle.get<Int>(KEY_SCROLL_OFFSET) ?: cached.firstVisibleItemScrollOffset
                },
                showCommentsSheet = it.showCommentsSheet || cached.commentsSheetOpen,
                commentTabIndex = if (savedStateHandle.contains(KEY_COMMENT_TAB_INDEX)) it.commentTabIndex else cached.commentTabIndex,
                initialPopularScrollIndex = cached.popularCommentsScrollIndex,
                initialPopularScrollOffset = cached.popularCommentsScrollOffset,
                initialLatestScrollIndex = cached.latestCommentsScrollIndex,
                initialLatestScrollOffset = cached.latestCommentsScrollOffset,
                restoredFromCache = true,
                flowExtraTopics = emptyList(),
                flowNextOffset = primaryFlow?.nextOffset,
                flowNextOffsetId = primaryFlow?.nextOffsetId,
                flowHasMoreTopics = hasMoreFlowTopicsFor(primaryFlow),
                flowIsLoadingMore = false,
                flowLoadMoreError = null
            )
        }
    }

    fun loadArticle(
        forceRefresh: Boolean = false,
        keepExistingContent: Boolean = false
    ) {
        val current = _uiState.value
        val requestTitleSnapshot = current.requestTitle
        if (requestTitleSnapshot.isBlank()) return
        val requestRefSnapshot = current.parsedRequestRef
        val cleanRequestTitle = requestRefSnapshot.pageTitle.ifBlank { requestTitleSnapshot.trim() }
        val targetSnapshot = current.activeRevisionSnapshot

        if (targetSnapshot != null) {
            activeLoadJob?.cancel()
            activeLoadJob = viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        isLoading = true,
                        isInPlaceQueryLoading = false,
                        errorMsg = null,
                        collapsedSectionIndices = emptySet()
                    )
                }
                savedStateHandle[KEY_COLLAPSED_SECTIONS] = ArrayList<String>()
                runCatching {
                    gateway.loadArticleRevision(
                        oldId = targetSnapshot.revId,
                        fallbackTitle = cleanRequestTitle,
                        suppliedSnapshot = targetSnapshot
                    )
                }.onSuccess { data ->
                    val enriched = data.revisionSnapshot ?: targetSnapshot
                    persistRouteToHandle(requestTitleSnapshot, enriched)
                    val primaryFlow = findPrimaryFlowBlock(data)
                    _uiState.update {
                        it.copy(
                            article = data,
                            loadedRouteTarget = requestTitleSnapshot,
                            categoryMembers = null,
                            activeRevisionSnapshot = enriched,
                            isLoading = false,
                            isInPlaceQueryLoading = false,
                            errorMsg = null,
                            flowExtraTopics = emptyList(),
                            flowNextOffset = primaryFlow?.nextOffset,
                            flowNextOffsetId = primaryFlow?.nextOffsetId,
                            flowHasMoreTopics = hasMoreFlowTopicsFor(primaryFlow),
                            flowIsLoadingMore = false,
                            flowLoadMoreError = null
                        )
                    }
                }.onFailure { e ->
                    if (e is CancellationException) throw e
                    val friendly = NetworkErrorFormatter.format(e, "历史修订 #${targetSnapshot.revId}")
                    _uiState.update {
                        it.copy(
                            errorMsg = "${friendly.title}\n${friendly.reason}\n${friendly.hint}",
                            isLoading = false,
                            isInPlaceQueryLoading = false
                        )
                    }
                }
            }
            return
        }

        val preserveVisible = keepExistingContent && current.article != null
        if (forceRefresh && !requestRefSnapshot.hasQueryParams) {
            ArticleSessionCache.remove(requestTitleSnapshot)
            gateway.evictArticleCache(requestTitleSnapshot)
        }

        activeLoadJob?.cancel()
        activeLoadJob = viewModelScope.launch {
            if (preserveVisible) {
                _uiState.update { it.copy(isInPlaceQueryLoading = true) }
            } else {
                _uiState.update {
                    it.copy(
                        isLoading = true,
                        isInPlaceQueryLoading = false,
                        errorMsg = null,
                        popularComments = emptyList(),
                        latestComments = emptyList(),
                        commentsLoaded = false
                    )
                }
            }

            var receivedFirstEmission = false
            gateway.observeArticleLoad(
                rawTitle = requestTitleSnapshot,
                forceRefresh = forceRefresh || requestRefSnapshot.hasQueryParams,
                extraQueryParams = requestRefSnapshot.queryParams
            ).catch { e ->
                if (e is CancellationException) throw e
                val friendly = NetworkErrorFormatter.format(e, "词条「$cleanRequestTitle」")
                _uiState.update { it.copy(isInPlaceQueryLoading = false) }
                if (preserveVisible || receivedFirstEmission) {
                    _effects.trySend(ArticleUiEffect.ShowSnackbar("状态刷新失败：${friendly.reason}"))
                } else {
                    _uiState.update {
                        it.copy(
                            errorMsg = "${friendly.title}\n${friendly.reason}\n${friendly.hint}",
                            isLoading = false
                        )
                    }
                }
            }.collect { data ->
                val isSilentUpdate = receivedFirstEmission
                receivedFirstEmission = true
                val primaryFlow = findPrimaryFlowBlock(data)
                val restored = data.restoredReadingState

                _uiState.update { cur ->
                    val mergedCollapsed = if (!isSilentUpdate && restored != null && cur.collapsedSectionIndices.isEmpty()) {
                        restored.collapsedSectionIndices
                    } else {
                        cur.collapsedSectionIndices
                    }
                    val mergedHeimu = if (!isSilentUpdate && restored != null) {
                        cur.revealedHeimuIds + restored.revealedHeimuIds
                    } else {
                        cur.revealedHeimuIds
                    }
                    val mergedTabbers = if (!isSilentUpdate && restored != null) {
                        restored.activeTabberTabs + cur.activeTabberTabs
                    } else {
                        cur.activeTabberTabs
                    }
                    val nextScrollIdx = if (!isSilentUpdate && requestRefSnapshot.fragment == null && cur.initialScrollIndex == 0 && restored != null) {
                        restored.firstVisibleItemIndex
                    } else {
                        cur.initialScrollIndex
                    }
                    val nextScrollOff = if (!isSilentUpdate && requestRefSnapshot.fragment == null && cur.initialScrollIndex == 0 && cur.initialScrollOffset == 0 && restored != null) {
                        restored.firstVisibleItemScrollOffset
                    } else {
                        cur.initialScrollOffset
                    }
                    savedStateHandle[KEY_COLLAPSED_SECTIONS] = ArrayList(mergedCollapsed)
                    savedStateHandle[KEY_REVEALED_HEIMU] = ArrayList(mergedHeimu)
                    savedStateHandle.setJson(KEY_TABBER_TABS_JSON, mergedTabbers, tabberMapSerializer)

                    cur.copy(
                        article = data,
                        loadedRouteTarget = requestTitleSnapshot,
                        categoryMembers = data.categoryMembers,
                        isLoading = false,
                        isInPlaceQueryLoading = false,
                        errorMsg = null,
                        collapsedSectionIndices = mergedCollapsed,
                        revealedHeimuIds = mergedHeimu,
                        activeTabberTabs = mergedTabbers,
                        activeTocAnchor = cur.activeTocAnchor ?: restored?.activeTocAnchor,
                        initialScrollIndex = nextScrollIdx,
                        initialScrollOffset = nextScrollOff,
                        flowExtraTopics = emptyList(),
                        flowNextOffset = primaryFlow?.nextOffset,
                        flowNextOffsetId = primaryFlow?.nextOffsetId,
                        flowHasMoreTopics = hasMoreFlowTopicsFor(primaryFlow),
                        flowIsLoadingMore = false,
                        flowLoadMoreError = null
                    )
                }

                if (!isSilentUpdate) {
                    if (requestRefSnapshot.fragment != null) {
                        _effects.trySend(ArticleUiEffect.PendingScrollAnchor(requestRefSnapshot.fragment))
                    } else if (restored != null && (restored.firstVisibleItemIndex > 0 || restored.firstVisibleItemScrollOffset > 0)) {
                        _effects.trySend(
                            ArticleUiEffect.RestoreScrollPosition(
                                index = restored.firstVisibleItemIndex,
                                offset = restored.firstVisibleItemScrollOffset
                            )
                        )
                    } else if (!data.initialAnchor.isNullOrBlank()) {
                        _effects.trySend(ArticleUiEffect.PendingScrollAnchor(data.initialAnchor))
                    }
                    if (!data.isEmptyTalkPage && !data.isMissingPage && !preserveVisible) {
                        loadCommentsIfNeeded(data)
                    }
                } else if (data.contentOrigin == ContentOrigin.ONLINE) {
                    _effects.trySend(ArticleUiEffect.ShowSnackbar("已静默更新至最新修订"))
                }
            }
        }
    }

    /**
     * Checks whether a Wiki link click can proceed under current network conditions.
     * In offline mode, cached articles open immediately, while uncached articles show a light
     * hint and preserve the navigation stack.
     */
    suspend fun canNavigateToWikiTarget(rawTarget: String): Boolean {
        if (gateway.isNetworkAvailable()) return true
        val parsed = WikiTargetRef.parse(rawTarget)
        val clean = parsed.pageTitle.ifBlank { rawTarget.trim() }
        if (clean.isBlank() || parsed.isSamePageAnchor || parsed.isSamePageQuery) return true
        val hasLocal = gateway.hasOfflineSnapshot(clean)
        if (!hasLocal) {
            _effects.trySend(ArticleUiEffect.ShowSnackbar("「$clean」尚未离线保存，当前无法联网打开"))
        }
        return hasLocal
    }

    fun saveArticleOffline(
        data: LoadedArticle,
        scrollIndex: Int,
        scrollOffset: Int
    ) {
        if (_uiState.value.isOfflineSaving) return
        val targetTitle = data.summary.title.ifBlank { _uiState.value.requestTitle }
        val wasSaved = isSavedOffline.value
        val readingState = buildReadingState(scrollIndex, scrollOffset)
        _uiState.update { it.copy(isOfflineSaving = true) }

        viewModelScope.launch {
            val outcome = gateway.saveArticleOffline(targetTitle, readingState = readingState)
            _uiState.update { it.copy(isOfflineSaving = false) }
            when (outcome) {
                is OfflineSaveResult.Saved -> {
                    if (wasSaved) {
                        _effects.trySend(
                            ArticleUiEffect.ShowSnackbar(
                                message = "已更新离线快照",
                                actionLabel = "移除",
                                removeOfflineOnAction = targetTitle
                            )
                        )
                    } else {
                        _effects.trySend(ArticleUiEffect.ShowSnackbar("已离线保存，断网时也可阅读"))
                    }
                }
                is OfflineSaveResult.RejectedTooLarge -> {
                    _effects.trySend(ArticleUiEffect.ShowSnackbar("词条体积过大，暂不支持离线保存"))
                }
                is OfflineSaveResult.RejectedQuotaExceeded -> {
                    _effects.trySend(ArticleUiEffect.ShowSnackbar("离线存储空间已满，请先清理部分缓存"))
                }
                is OfflineSaveResult.Failed -> {
                    _effects.trySend(ArticleUiEffect.ShowSnackbar("离线保存失败：${outcome.message}"))
                }
            }
        }
    }

    fun removeOfflineArticle(rawTitle: String) {
        viewModelScope.launch {
            gateway.deleteOfflineArticle(rawTitle)
            _effects.trySend(ArticleUiEffect.ShowSnackbar("已移除离线快照"))
        }
    }

    fun updateReadingPosition(scrollIndex: Int, scrollOffset: Int, tocAnchor: String? = _uiState.value.activeTocAnchor) {
        savedStateHandle[KEY_SCROLL_INDEX] = scrollIndex
        savedStateHandle[KEY_SCROLL_OFFSET] = scrollOffset
        if (tocAnchor != null) {
            savedStateHandle[KEY_ACTIVE_TOC_ANCHOR] = tocAnchor
        }
        _uiState.update {
            it.copy(
                initialScrollIndex = scrollIndex,
                initialScrollOffset = scrollOffset,
                activeTocAnchor = tocAnchor ?: it.activeTocAnchor
            )
        }
    }

    fun setTabberTab(tabberKey: String, tabIndex: Int) {
        _uiState.update { cur ->
            val next = cur.activeTabberTabs + (tabberKey to tabIndex)
            savedStateHandle.setJson(KEY_TABBER_TABS_JSON, next, tabberMapSerializer)
            cur.copy(activeTabberTabs = next)
        }
    }

    private fun buildReadingState(scrollIndex: Int, scrollOffset: Int): OfflineReadingState {
        val state = _uiState.value
        return OfflineReadingState(
            firstVisibleItemIndex = scrollIndex,
            firstVisibleItemScrollOffset = scrollOffset,
            collapsedSectionIndices = state.collapsedSectionIndices,
            activeTabberTabs = state.activeTabberTabs,
            activeTocAnchor = state.activeTocAnchor,
            revealedHeimuIds = state.revealedHeimuIds,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun previewHistoricalRevision(snapshot: ArticleRevisionSnapshot) {
        persistRouteToHandle(_uiState.value.requestTitle, snapshot)
        _uiState.update { it.copy(activeRevisionSnapshot = snapshot) }
        _effects.trySend(ArticleUiEffect.ScrollToTop)
        loadArticle(forceRefresh = false)
    }

    fun returnToLatestVersion() {
        val current = _uiState.value
        persistRouteToHandle(current.requestTitle, null)
        _uiState.update { it.copy(activeRevisionSnapshot = null) }
        _effects.trySend(ArticleUiEffect.ScrollToTop)
        val cached = if (!current.parsedRequestRef.hasQueryParams) {
            ArticleSessionCache.get(current.requestTitle)
        } else null
        if (cached != null) {
            applyWarmCacheSession(current.requestTitle, current.parsedRequestRef, cached)
            if (!cached.article.isEmptyTalkPage && !cached.article.isMissingPage) {
                loadCommentsIfNeeded(cached.article)
            }
        } else {
            loadArticle(forceRefresh = current.parsedRequestRef.hasQueryParams)
        }
    }

    fun syncWatchStatusIfNeeded(
        activeWatchTitle: String,
        loggedInUserId: Int?,
        isHistoricalSnapshot: Boolean
    ) {
        if (loggedInUserId == null) {
            lastWatchStatusKey = null
            gateway.clearCachedWatchStates()
            return
        }
        if (isHistoricalSnapshot || activeWatchTitle.isBlank()) return
        val key = "$loggedInUserId|$activeWatchTitle"
        if (lastWatchStatusKey == key) return
        lastWatchStatusKey = key
        viewModelScope.launch {
            runCatching { gateway.fetchWatchStatus(activeWatchTitle) }
        }
    }

    fun toggleWatch(data: LoadedArticle, activeWatchTitle: String, isCurrentlyWatched: Boolean) {
        if (gateway.authSessionState.value !is AuthSessionState.LoggedIn) {
            _effects.trySend(
                ArticleUiEffect.ShowSnackbar(
                    message = "请先登录 THBWiki 账号后再监视词条",
                    actionLabel = "登录",
                    requestLoginOnAction = true
                )
            )
            return
        }
        if (_uiState.value.isWatchUpdating) return
        val targetTitle = data.summary.title.ifBlank { activeWatchTitle }
        val desiredWatched = !isCurrentlyWatched
        _uiState.update { it.copy(isWatchUpdating = true) }
        gateway.recordLocalWatchState(targetTitle, desiredWatched)
        viewModelScope.launch {
            try {
                if (desiredWatched) {
                    gateway.watchTitles(listOf(targetTitle))
                } else {
                    gateway.unwatchTitles(listOf(targetTitle))
                }
                _effects.trySend(
                    ArticleUiEffect.ShowSnackbar(if (desiredWatched) "已加入监视列表" else "已取消监视")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                gateway.recordLocalWatchState(targetTitle, isCurrentlyWatched)
                val friendly = NetworkErrorFormatter.format(e, if (desiredWatched) "监视词条" else "取消监视")
                _effects.trySend(ArticleUiEffect.ShowSnackbar(friendly.toCompactMessage()))
            } finally {
                _uiState.update { it.copy(isWatchUpdating = false) }
            }
        }
    }

    fun toggleFavorite(summary: WikiPageSummary, currentlyFav: Boolean) {
        viewModelScope.launch {
            gateway.toggleFavorite(summary, currentlyFav)
            _effects.trySend(
                ArticleUiEffect.ShowSnackbar(if (currentlyFav) "已从收藏夹移除" else "已加入收藏夹")
            )
        }
    }

    fun loadMoreCategoryMembers(data: LoadedArticle, token: String) {
        val cm = _uiState.value.categoryMembers ?: return
        if (_uiState.value.isLoadingMoreCategory) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoreCategory = true) }
            runCatching {
                gateway.loadMoreCategoryMembers(data.summary.title, token)
            }.onSuccess { more ->
                _uiState.update { state ->
                    val currentCm = state.categoryMembers ?: cm
                    state.copy(
                        categoryMembers = CategoryMembersPage(
                            subcategories = (currentCm.subcategories + more.subcategories).distinct(),
                            pages = (currentCm.pages + more.pages).distinct(),
                            files = (currentCm.files + more.files).distinctBy { it.title },
                            nextContinue = more.nextContinue
                        )
                    )
                }
            }
            _uiState.update { it.copy(isLoadingMoreCategory = false) }
        }
    }

    fun checkMissingPagePreflightIfNeeded(
        shouldRun: Boolean,
        resolvedTitle: String,
        authUserId: Int?,
        force: Boolean = false
    ) {
        if (!shouldRun || resolvedTitle.isBlank()) {
            preflightJob?.cancel()
            lastPreflightKey = null
            _uiState.update {
                it.copy(
                    missingPagePreflight = null,
                    missingPreflightError = null,
                    isLoadingMissingPreflight = false
                )
            }
            return
        }
        val key = "$resolvedTitle|$authUserId"
        if (!force && lastPreflightKey == key && (_uiState.value.missingPagePreflight != null || _uiState.value.isLoadingMissingPreflight)) {
            return
        }
        lastPreflightKey = key
        preflightJob?.cancel()
        preflightJob = viewModelScope.launch {
            _uiState.update {
                it.copy(isLoadingMissingPreflight = true, missingPreflightError = null)
            }
            try {
                val res = gateway.checkCreatePagePreflight(resolvedTitle)
                _uiState.update {
                    it.copy(
                        missingPagePreflight = res,
                        missingPreflightError = null,
                        isLoadingMissingPreflight = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(
                        missingPagePreflight = null,
                        missingPreflightError = NetworkErrorFormatter.format(e, "新建页面权限校验").toCompactMessage(),
                        isLoadingMissingPreflight = false
                    )
                }
            }
        }
    }

    fun loadSemanticProperties(articleTitle: String) {
        val clean = articleTitle.trim()
        if (clean.isBlank()) return
        val current = _uiState.value
        if (current.semanticPropertiesLoadedForTitle == clean && !current.isLoadingSemanticProperties) return
        semanticPropsJob?.cancel()
        semanticPropsJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSemanticProperties = true) }
            val props = runCatching { gateway.fetchSubjectSemanticProperties(clean) }.getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    semanticProperties = props,
                    isLoadingSemanticProperties = false,
                    semanticPropertiesLoadedForTitle = clean
                )
            }
        }
    }

    suspend fun fetchPageRevisions(title: String, continueToken: String? = null, limit: Int = 30): PageRevisionsPage =
        gateway.fetchPageRevisions(title, continueToken, limit)

    fun toggleHeimu(id: String) {
        _uiState.update { state ->
            val next = if (id in state.revealedHeimuIds) state.revealedHeimuIds - id else state.revealedHeimuIds + id
            savedStateHandle[KEY_REVEALED_HEIMU] = ArrayList(next)
            state.copy(revealedHeimuIds = next)
        }
    }

    fun toggleSectionCollapse(sectionIndex: String) {
        _uiState.update { state ->
            val next = if (sectionIndex in state.collapsedSectionIndices) {
                state.collapsedSectionIndices - sectionIndex
            } else {
                state.collapsedSectionIndices + sectionIndex
            }
            savedStateHandle[KEY_COLLAPSED_SECTIONS] = ArrayList(next)
            state.copy(collapsedSectionIndices = next)
        }
    }

    fun expandCollapsedSection(sectionIndex: String) {
        if (sectionIndex !in _uiState.value.collapsedSectionIndices) return
        _uiState.update { state ->
            val next = state.collapsedSectionIndices - sectionIndex
            savedStateHandle[KEY_COLLAPSED_SECTIONS] = ArrayList(next)
            state.copy(collapsedSectionIndices = next)
        }
    }

    fun setLinkOpenMode(mode: Int) {
        viewModelScope.launch {
            gateway.setLinkOpenMode(mode)
            _effects.trySend(
                ArticleUiEffect.ShowSnackbar(if (mode == 1) "在原页面打开" else "在新页面打开")
            )
        }
    }

    fun setLinkModeFabEnabled(enabled: Boolean, snackbarMessage: String? = null) {
        viewModelScope.launch {
            gateway.setLinkModeFabEnabled(enabled)
            if (!snackbarMessage.isNullOrBlank()) {
                _effects.trySend(ArticleUiEffect.ShowSnackbar(snackbarMessage))
            }
        }
    }

    fun setLinkModeFabPosition(xFraction: Float, yFraction: Float) {
        viewModelScope.launch {
            gateway.setLinkModeFabPosition(xFraction, yFraction)
        }
    }

    fun setFontScale(scale: Float) = viewModelScope.launch { gateway.setFontScale(scale) }
    fun setThemeSeedIndex(index: Int) = viewModelScope.launch { gateway.setThemeSeedIndex(index) }
    fun setThemeMode(mode: Int) = viewModelScope.launch { gateway.setThemeMode(mode) }
    fun setHeadingWeightOffset(offset: Int) = viewModelScope.launch { gateway.setHeadingWeightOffset(offset) }
    fun setBodyWeightOffset(offset: Int) = viewModelScope.launch { gateway.setBodyWeightOffset(offset) }
    fun setImmersiveThemeEnabled(enabled: Boolean) = viewModelScope.launch { gateway.setImmersiveThemeEnabled(enabled) }

    // --- FlowThread Comments ---

    fun loadCommentsIfNeeded(data: LoadedArticle) {
        val state = _uiState.value
        if (!state.commentsLoaded && !state.isLoadingComments && data.summary.pageId > 0) {
            reloadComments(data.summary.pageId, forceRefresh = false)
        }
    }

    fun reloadComments(pageId: Int, forceRefresh: Boolean = true, onReloaded: (() -> Unit)? = null) {
        if (pageId <= 0) return
        if (!forceRefresh && _uiState.value.isLoadingComments) return
        commentsLoadJob?.cancel()
        commentsLoadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingComments = true) }
            try {
                val (pop, posts) = gateway.loadComments(pageId, forceRefresh = forceRefresh)
                _uiState.update {
                    it.copy(
                        popularComments = pop,
                        latestComments = posts,
                        commentsLoaded = true,
                        isLoadingComments = false
                    )
                }
                onReloaded?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                _uiState.update { it.copy(isLoadingComments = false) }
            }
        }
    }

    fun updateCommentDraft(draft: String) {
        savedStateHandle[KEY_COMMENT_DRAFT] = draft
        _uiState.update { it.copy(commentDraft = draft) }
    }

    fun setReplyTargetComment(target: FlowThreadComment?) {
        _uiState.update { it.copy(replyTargetComment = target) }
    }

    fun setCommentSubmitError(error: String?) {
        _uiState.update { it.copy(commentSubmitError = error) }
    }

    fun setShowCommentsSheet(open: Boolean) {
        savedStateHandle[KEY_COMMENTS_SHEET_OPEN] = open
        _uiState.update { it.copy(showCommentsSheet = open) }
    }

    fun setCommentTabIndex(index: Int) {
        savedStateHandle[KEY_COMMENT_TAB_INDEX] = index
        _uiState.update { it.copy(commentTabIndex = index) }
    }

    fun setShowCommentLoginSheet(show: Boolean) {
        _uiState.update { it.copy(showCommentLoginSheet = show) }
    }

    fun setReopenCommentsSheetAfterLogin(reopen: Boolean) {
        _uiState.update { it.copy(reopenCommentsSheetAfterLogin = reopen) }
    }

    fun setPendingReplyAfterLogin(target: FlowThreadComment?) {
        _uiState.update { it.copy(pendingReplyAfterLogin = target) }
    }

    fun setPendingFlowNewTopicAfterLogin(pending: Boolean) {
        _uiState.update { it.copy(pendingFlowNewTopicAfterLogin = pending) }
    }

    fun setOpenedProfileFromComments(opened: Boolean) {
        _uiState.update { it.copy(openedProfileFromComments = opened) }
    }

    fun requestCommentLogin(pendingReply: FlowThreadComment? = null) {
        _uiState.update { state ->
            val reopen = state.showCommentsSheet || state.reopenCommentsSheetAfterLogin
            if (state.showCommentsSheet) {
                savedStateHandle[KEY_COMMENTS_SHEET_OPEN] = false
            }
            state.copy(
                pendingReplyAfterLogin = pendingReply,
                reopenCommentsSheetAfterLogin = reopen,
                showCommentsSheet = false,
                showCommentLoginSheet = true
            )
        }
    }

    fun handleReplyCommentClick(target: FlowThreadComment) {
        if (gateway.authSessionState.value !is AuthSessionState.LoggedIn) {
            requestCommentLogin(pendingReply = target)
            return
        }
        _uiState.update {
            it.copy(replyTargetComment = target, commentSubmitError = null)
        }
        _effects.trySend(ArticleUiEffect.RequestCommentInputFocus)
    }

    fun submitFlowThreadComment(onCommentsReloaded: (() -> Unit)? = null) {
        val state = _uiState.value
        val pageId = state.article?.summary?.pageId ?: 0
        if (pageId <= 0 || state.isSubmittingComment) return
        val trimmed = state.commentDraft.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(commentSubmitError = "评论内容不能为空") }
            return
        }
        if (state.commentDraft.length > FLOW_THREAD_MAX_COMMENT_LENGTH) {
            _uiState.update {
                it.copy(commentSubmitError = "评论字数超出上限（最多 $FLOW_THREAD_MAX_COMMENT_LENGTH 字）")
            }
            return
        }
        if (gateway.authSessionState.value !is AuthSessionState.LoggedIn) {
            requestCommentLogin(pendingReply = state.replyTargetComment)
            return
        }
        val activeReply = state.replyTargetComment
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingComment = true, commentSubmitError = null) }
            val result = gateway.postComment(
                pageId = pageId,
                content = trimmed,
                parentPostId = activeReply?.id
            )
            result.onSuccess {
                savedStateHandle[KEY_COMMENT_DRAFT] = ""
                val nextTab = if (_uiState.value.popularComments.isNotEmpty() || _uiState.value.latestComments.isNotEmpty()) {
                    savedStateHandle[KEY_COMMENT_TAB_INDEX] = 1
                    1
                } else {
                    _uiState.value.commentTabIndex
                }
                _uiState.update {
                    it.copy(
                        commentDraft = "",
                        replyTargetComment = null,
                        isSubmittingComment = false,
                        commentTabIndex = nextTab
                    )
                }
                _effects.trySend(
                    ArticleUiEffect.ShowToast(if (activeReply != null) "回复已发表" else "评论已发表")
                )
                reloadComments(pageId, forceRefresh = true, onReloaded = onCommentsReloaded)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        commentSubmitError = NetworkErrorFormatter.format(err, "评论").toCompactMessage(),
                        isSubmittingComment = false
                    )
                }
            }
        }
    }

    fun toggleThreadExpand(threadId: String) {
        _uiState.update { state ->
            val next = if (threadId in state.expandedCommentThreadIds) {
                state.expandedCommentThreadIds - threadId
            } else {
                state.expandedCommentThreadIds + threadId
            }
            savedStateHandle[KEY_EXPANDED_THREADS] = ArrayList(next)
            state.copy(expandedCommentThreadIds = next)
        }
    }

    // --- StructuredDiscussions (Extension:Flow) ---

    fun setFlowComposerOpen(open: Boolean) {
        savedStateHandle[KEY_FLOW_COMPOSER_OPEN] = open
        _uiState.update { it.copy(flowComposerOpen = open) }
    }

    fun updateFlowTopicTitleDraft(title: String) {
        savedStateHandle[KEY_FLOW_TOPIC_TITLE_DRAFT] = title
        _uiState.update { it.copy(flowTopicTitleDraft = title) }
    }

    fun updateFlowBodyDraft(body: String) {
        savedStateHandle[KEY_FLOW_BODY_DRAFT] = body
        _uiState.update { it.copy(flowBodyDraft = body) }
    }

    fun loadMoreFlowTopics(boardPage: String) {
        val state = _uiState.value
        val data = state.article ?: return
        val flowBlock = findPrimaryFlowBlock(data) ?: return
        if (state.flowIsLoadingMore || !state.flowHasMoreTopics) return
        viewModelScope.launch {
            _uiState.update { it.copy(flowIsLoadingMore = true, flowLoadMoreError = null) }
            val res = gateway.loadMoreFlowTopics(
                boardPage = boardPage,
                offset = _uiState.value.flowNextOffset,
                offsetId = _uiState.value.flowNextOffsetId,
                sortBy = flowBlock.sortBy,
                limit = 10
            )
            res.onSuccess { page ->
                _uiState.update { cur ->
                    val existingIds = HashSet<String>(flowBlock.topics.size + cur.flowExtraTopics.size).apply {
                        flowBlock.topics.forEach { add(it.topicId) }
                        cur.flowExtraTopics.forEach { add(it.topicId) }
                    }
                    val fresh = page.topics.filter { existingIds.add(it.topicId) }
                    cur.copy(
                        flowIsLoadingMore = false,
                        flowExtraTopics = if (fresh.isNotEmpty()) cur.flowExtraTopics + fresh else cur.flowExtraTopics,
                        flowNextOffset = page.nextOffset,
                        flowNextOffsetId = page.nextOffsetId,
                        flowHasMoreTopics = page.hasMore && fresh.isNotEmpty()
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        flowIsLoadingMore = false,
                        flowLoadMoreError = err.message ?: "加载更多话题失败，请重试"
                    )
                }
            }
        }
    }

    fun openFlowReplyComposer(topic: FlowTopicItem, post: FlowPostItem?) {
        if (gateway.authSessionState.value !is AuthSessionState.LoggedIn) {
            setPendingFlowNewTopicAfterLogin(false)
            requestCommentLogin(null)
            return
        }
        savedStateHandle[KEY_FLOW_COMPOSER_IS_NEW] = false
        savedStateHandle[KEY_FLOW_COMPOSER_OPEN] = true
        _uiState.update {
            it.copy(
                flowComposerIsNewTopic = false,
                flowReplyTopic = topic,
                flowReplyPost = post,
                flowSubmitError = null,
                flowComposerOpen = true
            )
        }
    }

    fun openFlowNewTopicComposer() {
        if (gateway.authSessionState.value !is AuthSessionState.LoggedIn) {
            setPendingFlowNewTopicAfterLogin(true)
            requestCommentLogin(null)
            return
        }
        openNewTopicComposerDirectly()
    }

    fun openNewTopicComposerDirectly() {
        savedStateHandle[KEY_FLOW_COMPOSER_IS_NEW] = true
        savedStateHandle[KEY_FLOW_COMPOSER_OPEN] = true
        _uiState.update {
            it.copy(
                flowComposerIsNewTopic = true,
                flowReplyTopic = null,
                flowReplyPost = null,
                flowSubmitError = null,
                flowComposerOpen = true
            )
        }
    }

    fun submitFlowComposer(boardPage: String) {
        val state = _uiState.value
        if (state.isSubmittingFlow) return
        val body = state.flowBodyDraft.trim()
        if (body.isEmpty()) {
            _uiState.update { it.copy(flowSubmitError = "内容不能为空") }
            return
        }
        if (state.flowComposerIsNewTopic && state.flowTopicTitleDraft.trim().isEmpty()) {
            _uiState.update { it.copy(flowSubmitError = "请输入话题标题") }
            return
        }
        if (gateway.authSessionState.value !is AuthSessionState.LoggedIn) {
            setFlowComposerOpen(false)
            setPendingFlowNewTopicAfterLogin(false)
            requestCommentLogin(null)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingFlow = true, flowSubmitError = null) }
            val res = if (state.flowComposerIsNewTopic) {
                gateway.createFlowTopic(
                    boardPage = boardPage,
                    topicTitle = state.flowTopicTitleDraft.trim(),
                    content = body
                )
            } else {
                val targetTopic = state.flowReplyTopic
                val topicPage = targetTopic?.topicPageTarget
                    ?.takeIf { it.isNotBlank() }
                    ?: boardPage
                val replyToId = state.flowReplyPost?.postId
                    ?.takeIf { it.isNotBlank() }
                    ?: targetTopic?.topicId
                    ?: ""
                if (replyToId.isBlank()) {
                    Result.failure(IllegalStateException("无法定位回复目标 ID"))
                } else {
                    gateway.postFlowReply(
                        topicPage = topicPage,
                        replyToId = replyToId,
                        content = body
                    )
                }
            }
            res.onSuccess {
                val wasNew = state.flowComposerIsNewTopic
                savedStateHandle[KEY_FLOW_COMPOSER_OPEN] = false
                savedStateHandle[KEY_FLOW_TOPIC_TITLE_DRAFT] = ""
                savedStateHandle[KEY_FLOW_BODY_DRAFT] = ""
                _uiState.update {
                    it.copy(
                        isSubmittingFlow = false,
                        flowComposerOpen = false,
                        flowTopicTitleDraft = "",
                        flowBodyDraft = "",
                        flowSubmitError = null
                    )
                }
                _effects.trySend(
                    ArticleUiEffect.ShowSnackbar(if (wasNew) "新话题已发布" else "回复已发布")
                )
                loadArticle(forceRefresh = true)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSubmittingFlow = false,
                        flowSubmitError = err.message ?: "提交失败，请稍后重试"
                    )
                }
            }
        }
    }

    fun saveSessionSnapshot(
        extractedHeroSeed: Color?,
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
        popularCommentsScrollIndex: Int,
        popularCommentsScrollOffset: Int,
        latestCommentsScrollIndex: Int,
        latestCommentsScrollOffset: Int
    ) {
        updateReadingPosition(firstVisibleItemIndex, firstVisibleItemScrollOffset)
        val state = _uiState.value
        val data = state.article ?: return

        if (!state.parsedRequestRef.hasQueryParams &&
            state.activeRevisionSnapshot == null &&
            !data.isMissingPage &&
            !data.isEmptyTalkPage &&
            data.summary.title.isNotBlank()
        ) {
            val readingState = buildReadingState(firstVisibleItemIndex, firstVisibleItemScrollOffset)
            viewModelScope.launch {
                runCatching {
                    gateway.saveOfflineReadingState(data.summary.title, readingState)
                }
            }
        }

        if (state.activeRevisionSnapshot != null || state.parsedRequestRef.hasQueryParams) return
        if (data.revisionSnapshot != null || data.isEmptyTalkPage || data.isMissingPage || data.activeQueryParams.isNotEmpty() || data.isOfflineSnapshot) {
            return
        }
        ArticleSessionCache.put(
            title = state.requestTitle,
            session = CachedArticleSession(
                article = data,
                popularComments = state.popularComments,
                latestComments = state.latestComments,
                commentsLoaded = state.commentsLoaded,
                categoryMembers = state.categoryMembers,
                revealedHeimuIds = state.revealedHeimuIds,
                collapsedSectionIndices = state.collapsedSectionIndices,
                activeTabberTabs = state.activeTabberTabs,
                extractedHeroSeed = extractedHeroSeed,
                firstVisibleItemIndex = firstVisibleItemIndex,
                firstVisibleItemScrollOffset = firstVisibleItemScrollOffset,
                cachedAtMs = System.currentTimeMillis(),
                commentsSheetOpen = state.showCommentsSheet,
                commentTabIndex = state.commentTabIndex,
                popularCommentsScrollIndex = popularCommentsScrollIndex,
                popularCommentsScrollOffset = popularCommentsScrollOffset,
                latestCommentsScrollIndex = latestCommentsScrollIndex,
                latestCommentsScrollOffset = latestCommentsScrollOffset
            )
        )
    }

    private fun persistRouteToHandle(title: String, rev: ArticleRevisionSnapshot?) {
        savedStateHandle[KEY_TITLE] = title
        savedStateHandle[KEY_REVISION_JSON] = rev?.let {
            json.encodeToString(
                SavedRevisionSnapshotDto(
                    title = it.title,
                    revId = it.revId,
                    parentId = it.parentId,
                    namespace = it.namespace,
                    user = it.user,
                    userId = it.userId,
                    timestampIso = it.timestampIso,
                    comment = it.comment,
                    sizeBytes = it.sizeBytes,
                    sizeDiff = it.sizeDiff,
                    isMinor = it.isMinor,
                    isNewPage = it.isNewPage,
                    tags = it.tags
                )
            )
        } ?: ""
    }

    private fun findPrimaryFlowBlock(data: LoadedArticle): WikiBlock.FlowDiscussion? {
        return data.leadBlocks.firstOrNull { it is WikiBlock.FlowDiscussion } as? WikiBlock.FlowDiscussion
            ?: data.parsedSections.asSequence()
                .flatMap { it.blocks.asSequence() }
                .firstOrNull { it is WikiBlock.FlowDiscussion } as? WikiBlock.FlowDiscussion
    }

    private fun hasMoreFlowTopicsFor(block: WikiBlock.FlowDiscussion?): Boolean {
        return block != null &&
            !block.isSingleTopic &&
            (!block.nextOffset.isNullOrBlank() || !block.nextOffsetId.isNullOrBlank())
    }

    companion object {
        const val KEY_TITLE = "article_title"
        const val KEY_REVISION_JSON = "article_revision_snapshot_json"
        const val KEY_COLLAPSED_SECTIONS = "article_collapsed_sections"
        const val KEY_REVEALED_HEIMU = "article_revealed_heimu"
        const val KEY_TABBER_TABS_JSON = "article_tabber_tabs_json"
        const val KEY_ACTIVE_TOC_ANCHOR = "article_active_toc_anchor"
        const val KEY_SCROLL_INDEX = "article_scroll_index"
        const val KEY_SCROLL_OFFSET = "article_scroll_offset"
        const val KEY_COMMENT_DRAFT = "article_comment_draft"
        const val KEY_COMMENT_TAB_INDEX = "article_comment_tab"
        const val KEY_COMMENTS_SHEET_OPEN = "article_comments_sheet_open"
        const val KEY_EXPANDED_THREADS = "article_expanded_threads"
        const val KEY_FLOW_COMPOSER_OPEN = "article_flow_composer_open"
        const val KEY_FLOW_COMPOSER_IS_NEW = "article_flow_composer_is_new"
        const val KEY_FLOW_TOPIC_TITLE_DRAFT = "article_flow_topic_title"
        const val KEY_FLOW_BODY_DRAFT = "article_flow_body"
    }
}
