package cc.thbwiki.reader.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.LoadedUserProfile
import cc.thbwiki.reader.data.model.UserContributionItem
import cc.thbwiki.reader.data.model.UserPageContentState
import cc.thbwiki.reader.data.model.UserProfileExtras
import cc.thbwiki.reader.data.model.WikiUserAccountKind
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.network.UserProfileExtraApi
import cc.thbwiki.reader.data.repository.UserProfileGateway
import cc.thbwiki.reader.ui.components.FLOW_THREAD_MAX_COMMENT_LENGTH
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class UserProfileUiState(
    val normalizedName: String = "匿名访客",
    val initialUserId: Int = 0,
    val initialKind: WikiUserAccountKind = WikiUserAccountKind.ANONYMOUS_GUEST,
    val profile: LoadedUserProfile? = null,
    val extras: UserProfileExtras? = null,
    val isInitialLoading: Boolean = true,
    val isLoadingExtras: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingMoreContribs: Boolean = false,
    val fatalError: String? = null,
    val selectedTab: Int = 0,
    val revealedHeimuIds: Set<String> = emptySet(),
    val isUserWikiExpanded: Boolean = false,
    val onDemandUserWikiState: UserPageContentState? = null,
    val isLoadingUserWiki: Boolean = false,
    val visitorPopularComments: List<FlowThreadComment> = emptyList(),
    val visitorLatestComments: List<FlowThreadComment> = emptyList(),
    val visitorCommentsLoaded: Boolean = false,
    val isLoadingVisitorComments: Boolean = false,
    val showVisitorCommentsSheet: Boolean = false,
    val showLoginSheet: Boolean = false,
    val visitorCommentDraft: String = "",
    val visitorReplyTarget: FlowThreadComment? = null,
    val isSubmittingVisitorComment: Boolean = false,
    val visitorCommentError: String? = null
)

sealed interface UserProfileUiEffect {
    data class ShowSnackbar(val message: String) : UserProfileUiEffect
    data class OpenExternalUrl(val url: String) : UserProfileUiEffect
    data class CopyUrl(val url: String) : UserProfileUiEffect
    data class ShareProfile(val username: String, val url: String) : UserProfileUiEffect
    data object RequestVisitorCommentFocus : UserProfileUiEffect
}

class UserProfileViewModel(
    private val gateway: UserProfileGateway,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    val authRepository: AuthRepository get() = gateway.authRepository
    val extraApi: UserProfileExtraApi get() = gateway.extraApi
    val authSessionState: StateFlow<AuthSessionState> get() = gateway.authSessionState
    val liveTitleDisplay: StateFlow<String?> get() = gateway.resolvedAchievementTitleDisplay
    val fontScale: StateFlow<Float> = gateway.fontScale.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = 1.0f
    )

    private val _uiState = MutableStateFlow(restoreInitialState())
    val uiState: StateFlow<UserProfileUiState> = _uiState.asStateFlow()

    private val _effects = ThbEventChannel<UserProfileUiEffect>()
    val effects = _effects.events

    private var boundKey: String? = null
    private var hasAutoPickedTab: Boolean = savedStateHandle.get<Boolean>(KEY_AUTO_PICKED_TAB) ?: false
    private var loadProfileJob: Job? = null
    private var loadExtrasJob: Job? = null
    private var loadMoreContribsJob: Job? = null
    private var loadUserWikiJob: Job? = null
    private var loadVisitorCommentsJob: Job? = null

    private fun restoreInitialState(): UserProfileUiState {
        val savedName = savedStateHandle.get<String>(KEY_USERNAME).orEmpty().ifBlank { "匿名访客" }
        val savedUserId = savedStateHandle.get<Int>(KEY_INITIAL_USER_ID) ?: 0
        val kind = WikiUserIdentity.classifyInitial(savedName, savedUserId)
        val tab = savedStateHandle.get<Int>(KEY_SELECTED_TAB) ?: if (kind == WikiUserAccountKind.IP_ADDRESS) 1 else 0
        return UserProfileUiState(
            normalizedName = savedName,
            initialUserId = savedUserId,
            initialKind = kind,
            selectedTab = tab.coerceIn(0, 1),
            revealedHeimuIds = savedStateHandle.get<ArrayList<String>>(KEY_REVEALED_HEIMU)?.toSet() ?: emptySet(),
            visitorCommentDraft = savedStateHandle.get<String>(KEY_VISITOR_DRAFT).orEmpty(),
            showVisitorCommentsSheet = savedStateHandle.get<Boolean>(KEY_SHOW_VISITOR_COMMENTS) ?: false
        )
    }

    fun bindUser(username: String, initialUserId: Int, initialTab: Int) {
        val normalized = WikiUserIdentity.normalizeUsername(username).ifBlank { "匿名访客" }
        val kind = WikiUserIdentity.classifyInitial(normalized, initialUserId)
        val targetKey = "$normalized|$initialUserId"
        if (boundKey == targetKey && (_uiState.value.profile != null || _uiState.value.isInitialLoading)) {
            return
        }
        boundKey = targetKey
        savedStateHandle[KEY_USERNAME] = normalized
        savedStateHandle[KEY_INITIAL_USER_ID] = initialUserId

        val resolvedInitialTab = when {
            savedStateHandle.contains(KEY_SELECTED_TAB) ->
                (savedStateHandle.get<Int>(KEY_SELECTED_TAB) ?: 0).coerceIn(0, 1)
            initialTab in 0..1 && initialTab != 0 -> initialTab
            kind == WikiUserAccountKind.IP_ADDRESS -> 1
            else -> 0
        }
        hasAutoPickedTab = initialTab != 0 || (savedStateHandle.get<Boolean>(KEY_AUTO_PICKED_TAB) ?: false)
        savedStateHandle[KEY_AUTO_PICKED_TAB] = hasAutoPickedTab
        savedStateHandle[KEY_SELECTED_TAB] = resolvedInitialTab

        _uiState.update {
            it.copy(
                normalizedName = normalized,
                initialUserId = initialUserId,
                initialKind = kind,
                selectedTab = resolvedInitialTab,
                isLoadingExtras = kind != WikiUserAccountKind.ANONYMOUS_GUEST &&
                    kind != WikiUserAccountKind.IP_ADDRESS
            )
        }
        loadProfile(forceRefresh = false)
    }

    fun loadProfile(forceRefresh: Boolean = false) {
        val state = _uiState.value
        val normalizedName = state.normalizedName
        val initialUserId = state.initialUserId
        val initialKind = state.initialKind

        loadProfileJob?.cancel()
        loadExtrasJob?.cancel()

        if (forceRefresh) {
            loadUserWikiJob?.cancel()
            _uiState.update {
                it.copy(
                    isUserWikiExpanded = false,
                    onDemandUserWikiState = null,
                    isLoadingUserWiki = false
                )
            }
        }

        _uiState.update {
            it.copy(
                isInitialLoading = it.profile == null,
                isRefreshing = it.profile != null,
                fatalError = null
            )
        }

        loadProfileJob = viewModelScope.launch {
            try {
                val loaded = gateway.loadUserProfile(
                    rawUsername = normalizedName,
                    initialUserId = initialUserId,
                    forceRefresh = forceRefresh
                )
                _uiState.update { cur ->
                    var nextTab = cur.selectedTab
                    if (!hasAutoPickedTab) {
                        hasAutoPickedTab = true
                        savedStateHandle[KEY_AUTO_PICKED_TAB] = true
                        if (loaded.userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS &&
                            loaded.userPageState is UserPageContentState.NotCreated &&
                            loaded.contributions.isNotEmpty()
                        ) {
                            nextTab = 1
                            savedStateHandle[KEY_SELECTED_TAB] = 1
                        }
                    }
                    cur.copy(
                        profile = loaded,
                        isInitialLoading = false,
                        isRefreshing = false,
                        selectedTab = nextTab,
                        fatalError = null
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                val formatted = NetworkErrorFormatter.format(e, "用户「$normalizedName」主页")
                _uiState.update { cur ->
                    if (cur.profile == null) {
                        cur.copy(
                            fatalError = "${formatted.title}\n${formatted.reason}\n${formatted.hint}",
                            isInitialLoading = false,
                            isRefreshing = false
                        )
                    } else {
                        _effects.trySend(UserProfileUiEffect.ShowSnackbar(formatted.toCompactMessage()))
                        cur.copy(isInitialLoading = false, isRefreshing = false)
                    }
                }
            }
        }

        if (initialKind != WikiUserAccountKind.ANONYMOUS_GUEST &&
            initialKind != WikiUserAccountKind.IP_ADDRESS
        ) {
            loadExtrasJob = viewModelScope.launch {
                _uiState.update { it.copy(isLoadingExtras = true) }
                try {
                    val loadedExtras = gateway.loadUserExtras(
                        rawUsername = normalizedName,
                        forceRefresh = forceRefresh
                    )
                    _uiState.update { it.copy(extras = loadedExtras, isLoadingExtras = false) }
                    if (loadedExtras.userPageId > 0) {
                        loadVisitorComments(loadedExtras.userPageId, forceRefresh = forceRefresh)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    _uiState.update { it.copy(isLoadingExtras = false) }
                }
            }
        } else {
            _uiState.update { it.copy(isLoadingExtras = false) }
        }
    }

    fun loadMoreContributions() {
        val current = _uiState.value.profile ?: return
        val token = current.contributionsContinue ?: return
        if (_uiState.value.isLoadingMoreContribs) return
        loadMoreContribsJob?.cancel()
        loadMoreContribsJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoreContribs = true) }
            try {
                val more = gateway.loadMoreUserContributions(
                    rawUsername = current.userInfo.username,
                    continueToken = token,
                    limit = 30
                )
                _uiState.update { cur ->
                    val latestProfile = cur.profile ?: return@update cur.copy(isLoadingMoreContribs = false)
                    val seen = latestProfile.contributions.mapTo(HashSet()) {
                        "${it.revId}_${it.timestampIso}_${it.title}"
                    }
                    val merged = latestProfile.contributions + more.items.filter {
                        "${it.revId}_${it.timestampIso}_${it.title}" !in seen
                    }
                    cur.copy(
                        profile = latestProfile.copy(
                            contributions = merged,
                            contributionsContinue = more.nextContinue
                        ),
                        isLoadingMoreContribs = false
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                _effects.trySend(
                    UserProfileUiEffect.ShowSnackbar(
                        NetworkErrorFormatter.format(e, "更多编辑记录").toCompactMessage()
                    )
                )
                _uiState.update { it.copy(isLoadingMoreContribs = false) }
            }
        }
    }

    fun selectTab(tab: Int) {
        val clamped = tab.coerceIn(0, 1)
        savedStateHandle[KEY_SELECTED_TAB] = clamped
        _uiState.update { it.copy(selectedTab = clamped) }
    }

    fun toggleHeimu(id: String) {
        _uiState.update { cur ->
            val next = if (id in cur.revealedHeimuIds) cur.revealedHeimuIds - id else cur.revealedHeimuIds + id
            savedStateHandle[KEY_REVEALED_HEIMU] = ArrayList(next)
            cur.copy(revealedHeimuIds = next)
        }
    }

    fun loadOnDemandUserWiki(forceRefresh: Boolean = false) {
        val state = _uiState.value
        if (state.isLoadingUserWiki) return
        _uiState.update { it.copy(isUserWikiExpanded = true) }
        if (!forceRefresh && state.onDemandUserWikiState is UserPageContentState.Loaded) return
        loadUserWikiJob?.cancel()
        loadUserWikiJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingUserWiki = true,
                    onDemandUserWikiState = UserPageContentState.Loading
                )
            }
            val fetched = try {
                gateway.loadUserWikiPage(
                    rawUsername = state.normalizedName,
                    forceRefresh = forceRefresh
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                UserPageContentState.Error(t.message ?: "加载失败")
            }
            _uiState.update {
                it.copy(
                    onDemandUserWikiState = fetched,
                    isLoadingUserWiki = false
                )
            }
        }
    }

    fun collapseUserWiki() {
        _uiState.update { it.copy(isUserWikiExpanded = false) }
    }

    fun loadVisitorComments(pageId: Int, forceRefresh: Boolean = false) {
        if (pageId <= 0) return
        loadVisitorCommentsJob?.cancel()
        loadVisitorCommentsJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingVisitorComments = true) }
            try {
                val (popular, latest) = gateway.loadComments(pageId = pageId, forceRefresh = forceRefresh)
                _uiState.update {
                    it.copy(
                        visitorPopularComments = popular,
                        visitorLatestComments = latest,
                        visitorCommentsLoaded = true,
                        isLoadingVisitorComments = false
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _uiState.update { it.copy(isLoadingVisitorComments = false) }
            }
        }
    }

    fun openVisitorCommentsSheet() {
        savedStateHandle[KEY_SHOW_VISITOR_COMMENTS] = true
        _uiState.update { it.copy(showVisitorCommentsSheet = true) }
        val pageId = _uiState.value.extras?.userPageId ?: 0
        if (!_uiState.value.visitorCommentsLoaded && pageId > 0) {
            loadVisitorComments(pageId, forceRefresh = false)
        }
    }

    fun dismissVisitorCommentsSheet() {
        if (_uiState.value.isSubmittingVisitorComment) return
        savedStateHandle[KEY_SHOW_VISITOR_COMMENTS] = false
        _uiState.update { it.copy(showVisitorCommentsSheet = false) }
    }

    fun updateVisitorCommentDraft(draft: String) {
        savedStateHandle[KEY_VISITOR_DRAFT] = draft
        _uiState.update { it.copy(visitorCommentDraft = draft) }
    }

    fun selectVisitorReplyTarget(target: FlowThreadComment?) {
        _uiState.update { it.copy(visitorReplyTarget = target) }
        if (target != null) {
            _effects.trySend(UserProfileUiEffect.RequestVisitorCommentFocus)
        }
    }

    fun dismissVisitorCommentError() {
        _uiState.update { it.copy(visitorCommentError = null) }
    }

    fun submitVisitorComment() {
        val state = _uiState.value
        val pageId = state.extras?.userPageId ?: 0
        if (pageId <= 0 || state.isSubmittingVisitorComment) return
        val content = state.visitorCommentDraft.trim()
        if (content.isEmpty() || content.length > FLOW_THREAD_MAX_COMMENT_LENGTH) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingVisitorComment = true, visitorCommentError = null) }
            val res = gateway.postComment(
                pageId = pageId,
                content = content,
                parentPostId = state.visitorReplyTarget?.id
            )
            res.onSuccess {
                savedStateHandle[KEY_VISITOR_DRAFT] = ""
                _uiState.update {
                    it.copy(
                        visitorCommentDraft = "",
                        visitorReplyTarget = null,
                        isSubmittingVisitorComment = false
                    )
                }
                loadVisitorComments(pageId, forceRefresh = true)
            }.onFailure { e ->
                _uiState.update {
                    it.copy(
                        visitorCommentError = NetworkErrorFormatter.format(e, "提交留言").toCompactMessage(),
                        isSubmittingVisitorComment = false
                    )
                }
            }
        }
    }

    fun setShowLoginSheet(show: Boolean) {
        _uiState.update { it.copy(showLoginSheet = show) }
    }

    fun onLoginSuccess() {
        _uiState.update { it.copy(showLoginSheet = false) }
        _effects.trySend(UserProfileUiEffect.ShowSnackbar("登录成功，现在可以发表访客留言"))
    }

    fun copyProfileUrl() {
        val userInfo = effectiveUserInfo()
        val targetPage = if (userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS) {
            "特殊:用户贡献/${userInfo.username}"
        } else {
            "用户:${userInfo.username}"
        }
        val url = ThbWikiSiteConfig.articleUrl(targetPage)
        _effects.trySend(UserProfileUiEffect.CopyUrl(url))
        _effects.trySend(UserProfileUiEffect.ShowSnackbar("已复制链接：$url"))
    }

    fun shareProfile() {
        val userInfo = effectiveUserInfo()
        val targetPage = if (userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS) {
            "特殊:用户贡献/${userInfo.username}"
        } else {
            "用户:${userInfo.username}"
        }
        val url = ThbWikiSiteConfig.articleUrl(targetPage)
        _effects.trySend(UserProfileUiEffect.ShareProfile(userInfo.username, url))
    }

    fun showMessage(message: String) {
        _effects.trySend(UserProfileUiEffect.ShowSnackbar(message))
    }

    private fun effectiveUserInfo() = _uiState.value.profile?.userInfo ?: cc.thbwiki.reader.data.model.WikiUserInfo(
        userId = _uiState.value.initialUserId.coerceAtLeast(0),
        username = _uiState.value.normalizedName,
        accountKind = _uiState.value.initialKind
    )

    companion object {
        private const val KEY_USERNAME = "profile_username"
        private const val KEY_INITIAL_USER_ID = "profile_user_id"
        private const val KEY_SELECTED_TAB = "profile_selected_tab"
        private const val KEY_AUTO_PICKED_TAB = "profile_auto_picked_tab"
        private const val KEY_REVEALED_HEIMU = "profile_revealed_heimu"
        private const val KEY_VISITOR_DRAFT = "profile_visitor_draft"
        private const val KEY_SHOW_VISITOR_COMMENTS = "profile_show_visitor_comments"
    }
}
