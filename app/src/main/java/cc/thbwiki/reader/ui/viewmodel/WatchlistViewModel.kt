package cc.thbwiki.reader.ui.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.settings.FeedDefaultsSnapshot
import cc.thbwiki.reader.data.watchlist.WatchlistChangeItem
import cc.thbwiki.reader.data.watchlist.WatchlistChangesFilter
import cc.thbwiki.reader.data.watchlist.WatchlistRawItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WatchlistUiState(
    val activeTab: Int = 0,
    val changesFilter: WatchlistChangesFilter = WatchlistChangesFilter(),
    val changes: List<WatchlistChangeItem> = emptyList(),
    val changesContinue: String? = null,
    val isLoadingChanges: Boolean = false,
    val isLoadingMoreChanges: Boolean = false,
    val changesError: String? = null,
    val rawItems: List<WatchlistRawItem> = emptyList(),
    val rawContinue: String? = null,
    val rawLoadedOnce: Boolean = false,
    val isLoadingRaw: Boolean = false,
    val isLoadingMoreRaw: Boolean = false,
    val rawError: String? = null,
    val searchKeyword: String = "",
    val batchSelectMode: Boolean = false,
    val selectedTitles: Set<String> = emptySet(),
    val isAddingWatch: Boolean = false,
    val isUnwatching: Boolean = false
)

sealed interface WatchlistUiEffect {
    data class ShowSnackbar(val message: String) : WatchlistUiEffect
    data class ShowUndoUnwatchSnackbar(
        val message: String,
        val targets: List<String>,
        val removedSnapshot: List<WatchlistRawItem>
    ) : WatchlistUiEffect
    data object CloseAddWatchDialog : WatchlistUiEffect
}

class WatchlistViewModel(
    private val repository: WikiRepository,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<WatchlistUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<WatchlistUiEffect>(extraBufferCapacity = 8)
    val effects: SharedFlow<WatchlistUiEffect> = _effects.asSharedFlow()

    private var boundUserId: Int? = null
    private var lastAppliedDefaults: FeedDefaultsSnapshot? = null
    private var changesJob: Job? = null
    private var rawJob: Job? = null

    private fun buildInitialState(): WatchlistUiState {
        val defaults = repository.userSettings.feedDefaults.value
        lastAppliedDefaults = defaults
        val filter = WatchlistChangesFilter(
            days = savedStateHandle.get<Int>(KEY_DAYS) ?: defaults.watchlistDays,
            limit = savedStateHandle.get<Int>(KEY_LIMIT) ?: defaults.watchlistLimit,
            hideMinor = savedStateHandle.get<Boolean>(KEY_HIDE_MINOR) ?: defaults.watchlistHideMinor
        )
        return WatchlistUiState(
            activeTab = savedStateHandle.get<Int>(KEY_ACTIVE_TAB) ?: 0,
            changesFilter = filter,
            searchKeyword = savedStateHandle.get<String>(KEY_SEARCH_KEYWORD).orEmpty()
        )
    }

    fun syncAuthAndDefaults(userId: Int?, feedDefaults: FeedDefaultsSnapshot) {
        val userChanged = boundUserId != userId
        if (userChanged) {
            boundUserId = userId
            changesJob?.cancel()
            rawJob?.cancel()
            if (userId == null) {
                _uiState.update {
                    it.copy(
                        changes = emptyList(),
                        changesContinue = null,
                        isLoadingChanges = false,
                        isLoadingMoreChanges = false,
                        changesError = null,
                        rawItems = emptyList(),
                        rawContinue = null,
                        rawLoadedOnce = false,
                        isLoadingRaw = false,
                        isLoadingMoreRaw = false,
                        rawError = null,
                        selectedTitles = emptySet(),
                        batchSelectMode = false
                    )
                }
                return
            } else {
                _uiState.update {
                    it.copy(
                        changes = emptyList(),
                        changesContinue = null,
                        rawItems = emptyList(),
                        rawContinue = null,
                        rawLoadedOnce = false,
                        selectedTitles = emptySet(),
                        batchSelectMode = false
                    )
                }
                loadChangesInitial()
                if (_uiState.value.activeTab == 1) {
                    loadRawInitial()
                }
            }
        }

        if (lastAppliedDefaults != feedDefaults) {
            lastAppliedDefaults = feedDefaults
            val updated = _uiState.value.changesFilter.copy(
                days = feedDefaults.watchlistDays,
                limit = feedDefaults.watchlistLimit,
                hideMinor = feedDefaults.watchlistHideMinor
            )
            persistFilter(updated)
            _uiState.update { it.copy(changesFilter = updated) }
            if (userId != null && !userChanged) {
                loadChangesInitial()
            }
        }
    }

    fun selectTab(tabIndex: Int) {
        savedStateHandle[KEY_ACTIVE_TAB] = tabIndex
        _uiState.update { state ->
            state.copy(
                activeTab = tabIndex,
                batchSelectMode = if (tabIndex != 1) false else state.batchSelectMode,
                selectedTitles = if (tabIndex != 1) emptySet() else state.selectedTitles
            )
        }
        val state = _uiState.value
        if (boundUserId != null && tabIndex == 1 && !state.rawLoadedOnce && !state.isLoadingRaw) {
            loadRawInitial()
        }
    }

    fun updateChangesFilter(filter: WatchlistChangesFilter) {
        if (filter == _uiState.value.changesFilter) return
        persistFilter(filter)
        _uiState.update { it.copy(changesFilter = filter) }
        if (boundUserId != null) {
            loadChangesInitial()
        }
    }

    fun updateSearchKeyword(keyword: String) {
        savedStateHandle[KEY_SEARCH_KEYWORD] = keyword
        _uiState.update { it.copy(searchKeyword = keyword) }
    }

    fun toggleBatchSelectMode() {
        _uiState.update { state ->
            val next = !state.batchSelectMode
            state.copy(
                batchSelectMode = next,
                selectedTitles = if (next) state.selectedTitles else emptySet()
            )
        }
    }

    fun toggleSelectTitle(title: String) {
        _uiState.update { state ->
            val next = if (title in state.selectedTitles) {
                state.selectedTitles - title
            } else {
                state.selectedTitles + title
            }
            state.copy(selectedTitles = next)
        }
    }

    fun toggleSelectAll(visibleTitles: Set<String>) {
        _uiState.update { state ->
            val next = if (state.selectedTitles.containsAll(visibleTitles)) {
                state.selectedTitles - visibleTitles
            } else {
                state.selectedTitles + visibleTitles
            }
            state.copy(selectedTitles = next)
        }
    }

    fun refreshActiveTab() {
        if (_uiState.value.activeTab == 0) {
            loadChangesInitial()
        } else {
            loadRawInitial()
        }
    }

    fun loadChangesInitial() {
        if (boundUserId == null) return
        val activeFilter = _uiState.value.changesFilter
        changesJob?.cancel()
        changesJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingChanges = true, changesError = null) }
            runCatching {
                repository.watchlist.fetchWatchlistChanges(filter = activeFilter, continueToken = null)
            }.onSuccess { page ->
                _uiState.update {
                    it.copy(
                        changes = page.items,
                        changesContinue = page.nextContinue,
                        isLoadingChanges = false
                    )
                }
            }.onFailure { e ->
                if (e is CancellationException) throw e
                _uiState.update {
                    it.copy(
                        changesError = NetworkErrorFormatter.format(e, "监视列表变动").toCompactMessage(),
                        isLoadingChanges = false
                    )
                }
            }
        }
    }

    fun loadMoreChanges() {
        val state = _uiState.value
        val token = state.changesContinue ?: return
        if (state.isLoadingChanges || state.isLoadingMoreChanges || boundUserId == null) return
        val activeFilter = state.changesFilter
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoreChanges = true) }
            runCatching {
                repository.watchlist.fetchWatchlistChanges(filter = activeFilter, continueToken = token)
            }.onSuccess { page ->
                _uiState.update { cur ->
                    val seen = cur.changes.mapTo(HashSet()) { it.stableKey }
                    val fresh = page.items.filter { it.stableKey !in seen }
                    val nextTok = if (page.nextContinue == token || fresh.isEmpty()) null else page.nextContinue
                    cur.copy(
                        changes = cur.changes + fresh,
                        changesContinue = nextTok,
                        isLoadingMoreChanges = false
                    )
                }
            }.onFailure { e ->
                if (e is CancellationException) throw e
                _uiState.update { it.copy(isLoadingMoreChanges = false) }
                _effects.tryEmit(
                    WatchlistUiEffect.ShowSnackbar(
                        NetworkErrorFormatter.format(e, "加载更多监视变动").toCompactMessage()
                    )
                )
            }
        }
    }

    fun loadRawInitial() {
        if (boundUserId == null) return
        rawJob?.cancel()
        rawJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingRaw = true, rawError = null) }
            runCatching {
                repository.watchlist.fetchWatchlistRaw(continueToken = null)
            }.onSuccess { page ->
                _uiState.update { cur ->
                    cur.copy(
                        rawItems = page.items,
                        rawContinue = page.nextContinue,
                        rawLoadedOnce = true,
                        selectedTitles = cur.selectedTitles.intersect(page.items.mapTo(HashSet()) { it.title }),
                        isLoadingRaw = false
                    )
                }
            }.onFailure { e ->
                if (e is CancellationException) throw e
                _uiState.update {
                    it.copy(
                        rawError = NetworkErrorFormatter.format(e, "已监视词条").toCompactMessage(),
                        isLoadingRaw = false
                    )
                }
            }
        }
    }

    fun loadMoreRaw() {
        val state = _uiState.value
        val token = state.rawContinue ?: return
        if (state.isLoadingRaw || state.isLoadingMoreRaw || boundUserId == null) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoreRaw = true) }
            runCatching {
                repository.watchlist.fetchWatchlistRaw(continueToken = token)
            }.onSuccess { page ->
                _uiState.update { cur ->
                    val seen = cur.rawItems.mapTo(HashSet()) { it.title }
                    val fresh = page.items.filter { it.title !in seen }
                    val nextTok = if (page.nextContinue == token || fresh.isEmpty()) null else page.nextContinue
                    cur.copy(
                        rawItems = cur.rawItems + fresh,
                        rawContinue = nextTok,
                        isLoadingMoreRaw = false
                    )
                }
            }.onFailure { e ->
                if (e is CancellationException) throw e
                _uiState.update { it.copy(isLoadingMoreRaw = false) }
                _effects.tryEmit(
                    WatchlistUiEffect.ShowSnackbar(
                        NetworkErrorFormatter.format(e, "加载更多监视词条").toCompactMessage()
                    )
                )
            }
        }
    }

    fun addWatchTargets(rawInput: String) {
        val targets = rawInput
            .split('\n', '、', ',', '，')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (targets.isEmpty() || _uiState.value.isAddingWatch) return
        viewModelScope.launch {
            _uiState.update { it.copy(isAddingWatch = true) }
            try {
                val confirmed = repository.watchlist.watchTitles(targets)
                _uiState.update { it.copy(isAddingWatch = false) }
                _effects.tryEmit(WatchlistUiEffect.CloseAddWatchDialog)
                loadRawInitial()
                loadChangesInitial()
                _effects.tryEmit(
                    WatchlistUiEffect.ShowSnackbar(
                        if (confirmed.size == 1) {
                            "已监视「${confirmed.first()}」"
                        } else {
                            "已添加 ${confirmed.size} 个词条到监视列表"
                        }
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.update { it.copy(isAddingWatch = false) }
                _effects.tryEmit(
                    WatchlistUiEffect.ShowSnackbar(
                        NetworkErrorFormatter.format(e, "添加监视").toCompactMessage()
                    )
                )
            }
        }
    }

    fun executeUnwatch(targets: List<String>) {
        val clean = targets.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val state = _uiState.value
        if (clean.isEmpty() || state.isUnwatching) return
        val removedSnapshot = state.rawItems.filter { it.title in clean }
        val previousRaw = state.rawItems
        val previousChanges = state.changes
        val cleanSet = clean.toSet()

        _uiState.update { cur ->
            val nextSelected = cur.selectedTitles - cleanSet
            cur.copy(
                rawItems = cur.rawItems.filterNot { it.title in cleanSet },
                changes = cur.changes.filterNot { it.title in cleanSet },
                selectedTitles = nextSelected,
                batchSelectMode = if (nextSelected.isEmpty()) false else cur.batchSelectMode,
                isUnwatching = true
            )
        }

        viewModelScope.launch {
            runCatching {
                repository.watchlist.unwatchTitles(clean)
            }.onSuccess {
                _uiState.update { it.copy(isUnwatching = false) }
                val msg = if (clean.size == 1) {
                    "已取消监视「${clean.first()}」"
                } else {
                    "已取消监视 ${clean.size} 个词条"
                }
                _effects.tryEmit(
                    WatchlistUiEffect.ShowUndoUnwatchSnackbar(
                        message = msg,
                        targets = clean,
                        removedSnapshot = removedSnapshot
                    )
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update {
                    it.copy(
                        rawItems = previousRaw,
                        changes = previousChanges,
                        isUnwatching = false
                    )
                }
                _effects.tryEmit(
                    WatchlistUiEffect.ShowSnackbar(
                        NetworkErrorFormatter.format(err, "取消监视").toCompactMessage()
                    )
                )
            }
        }
    }

    fun undoUnwatch(targets: List<String>, removedSnapshot: List<WatchlistRawItem>) {
        viewModelScope.launch {
            runCatching {
                repository.watchlist.watchTitles(targets)
            }.onSuccess {
                if (removedSnapshot.isNotEmpty()) {
                    _uiState.update { cur ->
                        cur.copy(rawItems = (removedSnapshot + cur.rawItems).distinctBy { it.title })
                    }
                } else {
                    loadRawInitial()
                }
                _effects.tryEmit(WatchlistUiEffect.ShowSnackbar("已恢复监视"))
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _effects.tryEmit(
                    WatchlistUiEffect.ShowSnackbar(
                        NetworkErrorFormatter.format(err, "恢复监视").toCompactMessage()
                    )
                )
            }
        }
    }

    private fun persistFilter(filter: WatchlistChangesFilter) {
        savedStateHandle[KEY_DAYS] = filter.days
        savedStateHandle[KEY_LIMIT] = filter.limit
        savedStateHandle[KEY_HIDE_MINOR] = filter.hideMinor
    }

    companion object {
        const val KEY_ACTIVE_TAB = "wl_active_tab"
        const val KEY_SEARCH_KEYWORD = "wl_search_keyword"
        const val KEY_DAYS = "wl_days"
        const val KEY_LIMIT = "wl_limit"
        const val KEY_HIDE_MINOR = "wl_hide_minor"
    }
}
