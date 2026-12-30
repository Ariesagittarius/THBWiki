package cc.thbwiki.reader.ui.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cc.thbwiki.reader.data.model.RecentChangeEntry
import cc.thbwiki.reader.data.model.RecentChangesFilter
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.settings.FeedDefaultsSnapshot
import cc.thbwiki.reader.ui.screens.RecentChangesSessionCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RecentChangesUiState(
    val filter: RecentChangesFilter = RecentChangesFilter(),
    val items: List<RecentChangeEntry> = emptyList(),
    val nextContinue: String? = null,
    val isLoadingInitial: Boolean = true,
    val isLoadingMore: Boolean = false,
    val errorMsg: String? = null,
    val loadMoreError: String? = null,
    val scrollIndex: Int = 0,
    val scrollOffset: Int = 0
)

class RecentChangesViewModel(
    private val repository: WikiRepository,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<RecentChangesUiState> = _uiState.asStateFlow()

    private var initialLoadJob: Job? = null
    private var loadMoreJob: Job? = null

    init {
        val state = _uiState.value
        val reqKey = state.filter.cacheKey
        if (RecentChangesSessionCache.lastLoadedKey != reqKey || state.items.isEmpty()) {
            loadInitial(force = false)
        }
    }

    private fun buildInitialState(): RecentChangesUiState {
        val defaults = repository.userSettings.feedDefaults.value
        val restoredFilter = if (savedStateHandle.contains(KEY_MAIN_NS_ONLY)) {
            RecentChangesFilter(
                days = savedStateHandle.get<Int>(KEY_DAYS) ?: defaults.recentChangesDays,
                limit = savedStateHandle.get<Int>(KEY_LIMIT) ?: defaults.recentChangesLimit,
                hideMinor = savedStateHandle.get<Boolean>(KEY_HIDE_MINOR) ?: defaults.recentChangesHideMinor,
                hideBots = savedStateHandle.get<Boolean>(KEY_HIDE_BOTS) ?: true,
                mainNamespaceOnly = savedStateHandle.get<Boolean>(KEY_MAIN_NS_ONLY) ?: false,
                editsAndNewOnly = savedStateHandle.get<Boolean>(KEY_EDITS_AND_NEW_ONLY) ?: true,
                newPagesOnly = savedStateHandle.get<Boolean>(KEY_NEW_PAGES_ONLY) ?: false
            )
        } else if (RecentChangesSessionCache.lastAppliedDefaults == null) {
            RecentChangesFilter(
                days = defaults.recentChangesDays,
                limit = defaults.recentChangesLimit,
                hideMinor = defaults.recentChangesHideMinor
            ).also {
                RecentChangesSessionCache.filter = it
                RecentChangesSessionCache.lastAppliedDefaults = defaults
            }
        } else {
            RecentChangesSessionCache.filter
        }

        val cachedItems = if (RecentChangesSessionCache.lastLoadedKey == restoredFilter.cacheKey) {
            RecentChangesSessionCache.items
        } else {
            emptyList()
        }
        return RecentChangesUiState(
            filter = restoredFilter,
            items = cachedItems,
            nextContinue = if (cachedItems.isNotEmpty()) RecentChangesSessionCache.nextContinue else null,
            isLoadingInitial = cachedItems.isEmpty(),
            scrollIndex = RecentChangesSessionCache.scrollIndex,
            scrollOffset = RecentChangesSessionCache.scrollOffset
        )
    }

    fun applyFeedDefaultsIfChanged(feedDefaults: FeedDefaultsSnapshot) {
        if (RecentChangesSessionCache.lastAppliedDefaults != feedDefaults) {
            val updated = _uiState.value.filter.copy(
                days = feedDefaults.recentChangesDays,
                limit = feedDefaults.recentChangesLimit,
                hideMinor = feedDefaults.recentChangesHideMinor
            )
            RecentChangesSessionCache.lastAppliedDefaults = feedDefaults
            updateFilter(updated)
        }
    }

    fun updateFilter(newFilter: RecentChangesFilter) {
        if (newFilter == _uiState.value.filter) return
        persistFilter(newFilter)
        RecentChangesSessionCache.filter = newFilter
        _uiState.update { it.copy(filter = newFilter) }
        loadInitial(force = true)
    }

    fun refresh() {
        loadInitial(force = true)
    }

    private fun loadInitial(force: Boolean) {
        val filter = _uiState.value.filter
        val reqKey = filter.cacheKey
        if (!force && RecentChangesSessionCache.lastLoadedKey == reqKey && _uiState.value.items.isNotEmpty()) {
            _uiState.update { it.copy(isLoadingInitial = false) }
            return
        }
        initialLoadJob?.cancel()
        loadMoreJob?.cancel()
        initialLoadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingInitial = true,
                    isLoadingMore = false,
                    errorMsg = null,
                    loadMoreError = null
                )
            }
            runCatching {
                repository.fetchRecentChangesPage(
                    filter = filter,
                    continueToken = null,
                    limit = filter.effectiveLimit
                )
            }.onSuccess { page ->
                RecentChangesSessionCache.items = page.items
                RecentChangesSessionCache.nextContinue = page.nextContinue
                RecentChangesSessionCache.lastLoadedKey = reqKey
                RecentChangesSessionCache.scrollIndex = 0
                RecentChangesSessionCache.scrollOffset = 0
                _uiState.update {
                    it.copy(
                        items = page.items,
                        nextContinue = page.nextContinue,
                        isLoadingInitial = false,
                        errorMsg = null,
                        scrollIndex = 0,
                        scrollOffset = 0
                    )
                }
            }.onFailure { e ->
                if (e is CancellationException) throw e
                _uiState.update {
                    it.copy(
                        errorMsg = NetworkErrorFormatter.format(e, "全站近期更改").toCompactMessage(),
                        isLoadingInitial = false
                    )
                }
            }
        }
    }

    fun loadMore() {
        val state = _uiState.value
        val token = state.nextContinue ?: return
        if (state.isLoadingMore || state.isLoadingInitial) return
        val activeFilter = state.filter
        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true, loadMoreError = null) }
            runCatching {
                repository.fetchRecentChangesPage(
                    filter = activeFilter,
                    continueToken = token,
                    limit = activeFilter.effectiveLimit
                )
            }.onSuccess { page ->
                if (activeFilter == _uiState.value.filter) {
                    _uiState.update { cur ->
                        val seen = cur.items.mapTo(HashSet()) { "${it.rcId}_${it.revId}_${it.timestampIso}" }
                        val fresh = page.items.filter { "${it.rcId}_${it.revId}_${it.timestampIso}" !in seen }
                        val merged = cur.items + fresh
                        val nextTok = if (page.nextContinue == token || fresh.isEmpty()) null else page.nextContinue
                        RecentChangesSessionCache.items = merged
                        RecentChangesSessionCache.nextContinue = nextTok
                        cur.copy(items = merged, nextContinue = nextTok, isLoadingMore = false)
                    }
                } else {
                    _uiState.update { it.copy(isLoadingMore = false) }
                }
            }.onFailure { e ->
                if (e is CancellationException) throw e
                _uiState.update {
                    it.copy(
                        loadMoreError = NetworkErrorFormatter.format(e, "更多近期更改").toCompactMessage(),
                        isLoadingMore = false
                    )
                }
            }
        }
    }

    fun saveScrollPosition(index: Int, offset: Int) {
        RecentChangesSessionCache.filter = _uiState.value.filter
        RecentChangesSessionCache.items = _uiState.value.items
        RecentChangesSessionCache.nextContinue = _uiState.value.nextContinue
        RecentChangesSessionCache.scrollIndex = index
        RecentChangesSessionCache.scrollOffset = offset
        _uiState.update { it.copy(scrollIndex = index, scrollOffset = offset) }
    }

    private fun persistFilter(filter: RecentChangesFilter) {
        savedStateHandle[KEY_DAYS] = filter.days
        savedStateHandle[KEY_LIMIT] = filter.limit
        savedStateHandle[KEY_HIDE_MINOR] = filter.hideMinor
        savedStateHandle[KEY_HIDE_BOTS] = filter.hideBots
        savedStateHandle[KEY_MAIN_NS_ONLY] = filter.mainNamespaceOnly
        savedStateHandle[KEY_EDITS_AND_NEW_ONLY] = filter.editsAndNewOnly
        savedStateHandle[KEY_NEW_PAGES_ONLY] = filter.newPagesOnly
    }

    companion object {
        const val KEY_DAYS = "rc_days"
        const val KEY_LIMIT = "rc_limit"
        const val KEY_HIDE_MINOR = "rc_hide_minor"
        const val KEY_HIDE_BOTS = "rc_hide_bots"
        const val KEY_MAIN_NS_ONLY = "rc_main_ns_only"
        const val KEY_EDITS_AND_NEW_ONLY = "rc_edits_new_only"
        const val KEY_NEW_PAGES_ONLY = "rc_new_pages_only"
    }
}
