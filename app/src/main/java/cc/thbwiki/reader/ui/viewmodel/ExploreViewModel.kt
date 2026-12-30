package cc.thbwiki.reader.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.model.WikiSiteUserStats
import cc.thbwiki.reader.data.repository.ExploreFeedGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

@Serializable
data class ExploreTabScrollPos(
    val index: Int = 0,
    val offset: Int = 0
)

@Immutable
data class ExploreUiState(
    val selectedTab: Int = 0,
    val categoryPages: Map<Int, List<WikiPageSummary>> = emptyMap(),
    val nextTokens: Map<Int, String?> = emptyMap(),
    val exhaustedTabs: Map<Int, Boolean> = emptyMap(),
    val tabSearchQueries: Map<Int, String> = emptyMap(),
    val tabSearchResults: Map<Int, List<WikiPageSummary>> = emptyMap(),
    val isLoadingInitial: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isSearching: Boolean = false,
    val errorMsg: String? = null,
    val siteStats: WikiSiteUserStats? = null,
    val scrollToTopSeq: Int = 0,
    val scrollToTopSmooth: Boolean = false,
    val tabScrollPositions: Map<Int, ExploreTabScrollPos> = emptyMap()
) {
    val activeQuery: String
        get() = tabSearchQueries[selectedTab].orEmpty()
}

class ExploreViewModel(
    private val gateway: ExploreFeedGateway,
    private val savedStateHandle: SavedStateHandle,
    private val tabCount: Int = 8
) : ViewModel() {

    private val stringMapSerializer = MapSerializer(Int.serializer(), String.serializer())
    private val scrollMapSerializer = MapSerializer(Int.serializer(), ExploreTabScrollPos.serializer())

    private val _uiState = MutableStateFlow(restoreInitialState())
    val uiState: StateFlow<ExploreUiState> = _uiState.asStateFlow()

    private val searchTriggerFlow = MutableStateFlow(
        _uiState.value.selectedTab to _uiState.value.activeQuery
    )
    private var lastConsumedTabRequestSeq = savedStateHandle.get<Int>(KEY_LAST_REQUEST_SEQ) ?: 0
    private var initialLoadJob: Job? = null
    private var loadMoreJob: Job? = null
    private val lastSearchedQueryByTab = mutableMapOf<Int, String>()

    init {
        viewModelScope.launch {
            runCatching { gateway.fetchSiteUserStats() }
                .onSuccess { fetched -> _uiState.update { it.copy(siteStats = fetched) } }
        }

        // Structured debounced category search with flatMapLatest cancellation
        viewModelScope.launch {
            searchTriggerFlow
                .debounce(320L)
                .distinctUntilChanged()
                .flatMapLatest { (tab, rawQuery) ->
                    flow {
                        val q = rawQuery.trim()
                        if (q.isBlank()) {
                            lastSearchedQueryByTab.remove(tab)
                            emit(Triple(tab, q, emptyList<WikiPageSummary>()))
                            return@flow
                        }
                        val cached = _uiState.value.tabSearchResults[tab]
                        if (lastSearchedQueryByTab[tab] == q && cached != null) {
                            emit(Triple(tab, q, cached))
                            return@flow
                        }
                        val remote = runCatching {
                            gateway.searchExploreCategory(tab, q, limit = 24)
                        }.getOrDefault(emptyList())
                        val resolved = if (remote.isNotEmpty()) {
                            remote
                        } else {
                            _uiState.value.categoryPages[tab].orEmpty().filter {
                                it.displayTitle.contains(q, ignoreCase = true) ||
                                    it.title.contains(q, ignoreCase = true) ||
                                    it.description.contains(q, ignoreCase = true)
                            }
                        }
                        emit(Triple(tab, q, resolved))
                    }
                }
                .collectLatest { (tab, q, results) ->
                    if (q.isBlank()) {
                        _uiState.update { cur ->
                            cur.copy(
                                tabSearchResults = cur.tabSearchResults - tab,
                                isSearching = false
                            )
                        }
                    } else {
                        lastSearchedQueryByTab[tab] = q
                        _uiState.update { cur ->
                            cur.copy(
                                tabSearchResults = cur.tabSearchResults + (tab to results),
                                isSearching = false
                            )
                        }
                    }
                }
        }

        loadInitialTab(_uiState.value.selectedTab)
    }

    private fun restoreInitialState(): ExploreUiState {
        val tab = (savedStateHandle.get<Int>(KEY_SELECTED_TAB) ?: 0).coerceIn(0, tabCount - 1)
        val queries = savedStateHandle.getJson(KEY_TAB_QUERIES, stringMapSerializer).orEmpty()
        val scrolls = savedStateHandle.getJson(KEY_TAB_SCROLLS, scrollMapSerializer).orEmpty()
        return ExploreUiState(
            selectedTab = tab,
            tabSearchQueries = queries,
            tabScrollPositions = scrolls
        )
    }

    fun bindExternalTabRequest(initialTab: Int, tabRequestSeq: Int) {
        if (tabRequestSeq > lastConsumedTabRequestSeq) {
            lastConsumedTabRequestSeq = tabRequestSeq
            savedStateHandle[KEY_LAST_REQUEST_SEQ] = tabRequestSeq
            val target = initialTab.coerceIn(0, tabCount - 1)
            selectTabInternal(target, resetScroll = true, smooth = false, triggerSeq = true)
        }
    }

    fun onTabClick(idx: Int, reduceMotion: Boolean) {
        val clamped = idx.coerceIn(0, tabCount - 1)
        if (_uiState.value.selectedTab != clamped) {
            selectTabInternal(clamped, resetScroll = true, smooth = false, triggerSeq = true)
        } else {
            _uiState.update {
                val updatedScrolls = it.tabScrollPositions + (clamped to ExploreTabScrollPos(0, 0))
                savedStateHandle.setJson(KEY_TAB_SCROLLS, updatedScrolls, scrollMapSerializer)
                it.copy(
                    tabScrollPositions = updatedScrolls,
                    scrollToTopSmooth = !reduceMotion,
                    scrollToTopSeq = it.scrollToTopSeq + 1
                )
            }
        }
    }

    private fun selectTabInternal(
        target: Int,
        resetScroll: Boolean,
        smooth: Boolean,
        triggerSeq: Boolean
    ) {
        savedStateHandle[KEY_SELECTED_TAB] = target
        _uiState.update { cur ->
            val updatedScrolls = if (resetScroll) {
                cur.tabScrollPositions + (target to ExploreTabScrollPos(0, 0))
            } else {
                cur.tabScrollPositions
            }
            if (resetScroll) {
                savedStateHandle.setJson(KEY_TAB_SCROLLS, updatedScrolls, scrollMapSerializer)
            }
            cur.copy(
                selectedTab = target,
                tabScrollPositions = updatedScrolls,
                scrollToTopSmooth = smooth,
                scrollToTopSeq = if (triggerSeq) cur.scrollToTopSeq + 1 else cur.scrollToTopSeq
            )
        }
        val q = _uiState.value.tabSearchQueries[target].orEmpty()
        searchTriggerFlow.value = target to q
        loadInitialTab(target)
    }

    fun updateSearchQuery(query: String) {
        val tab = _uiState.value.selectedTab
        if (query == _uiState.value.tabSearchQueries[tab].orEmpty()) return
        val nextQueries = _uiState.value.tabSearchQueries + (tab to query)
        val nextScrolls = _uiState.value.tabScrollPositions + (tab to ExploreTabScrollPos(0, 0))
        savedStateHandle.setJson(KEY_TAB_QUERIES, nextQueries, stringMapSerializer)
        savedStateHandle.setJson(KEY_TAB_SCROLLS, nextScrolls, scrollMapSerializer)

        val trimmed = query.trim()
        val needsRemote = trimmed.isNotBlank() &&
            !(lastSearchedQueryByTab[tab] == trimmed && _uiState.value.tabSearchResults[tab] != null)

        _uiState.update { cur ->
            cur.copy(
                tabSearchQueries = nextQueries,
                tabScrollPositions = nextScrolls,
                scrollToTopSmooth = false,
                scrollToTopSeq = cur.scrollToTopSeq + 1,
                isSearching = needsRemote,
                tabSearchResults = if (trimmed.isBlank()) cur.tabSearchResults - tab else cur.tabSearchResults
            )
        }
        searchTriggerFlow.value = tab to query
    }

    fun saveTabScrollPosition(tab: Int, index: Int, offset: Int) {
        val updated = _uiState.value.tabScrollPositions + (tab to ExploreTabScrollPos(index, offset))
        savedStateHandle.setJson(KEY_TAB_SCROLLS, updated, scrollMapSerializer)
        _uiState.update { it.copy(tabScrollPositions = updated) }
    }

    fun loadInitialTab(idx: Int, force: Boolean = false) {
        val state = _uiState.value
        if (!force && state.categoryPages.containsKey(idx)) return
        initialLoadJob?.cancel()
        initialLoadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingInitial = true, errorMsg = null) }
            try {
                val (list, next) = gateway.loadExploreCategoryPage(idx, continueToken = null, limit = 24)
                _uiState.update { cur ->
                    cur.copy(
                        categoryPages = cur.categoryPages + (idx to list),
                        nextTokens = cur.nextTokens + (idx to next),
                        exhaustedTabs = cur.exhaustedTabs + (idx to (next == null)),
                        isLoadingInitial = false,
                        errorMsg = null
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingInitial = false,
                        errorMsg = e.message ?: "无法加载图鉴列表"
                    )
                }
            }
        }
    }

    fun loadMoreTab(idx: Int) {
        val state = _uiState.value
        if (state.isLoadingMore || state.isLoadingInitial) return
        if (state.exhaustedTabs[idx] == true) return
        val token = state.nextTokens[idx] ?: return

        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            try {
                val (more, next) = gateway.loadExploreCategoryPage(idx, continueToken = token, limit = 24)
                _uiState.update { cur ->
                    val existing = cur.categoryPages[idx].orEmpty()
                    val existingTitles = existing.mapTo(HashSet()) { it.title }
                    val merged = existing + more.filter { it.title !in existingTitles }
                    val exhausted = next == null || more.isEmpty()
                    cur.copy(
                        categoryPages = cur.categoryPages + (idx to merged),
                        nextTokens = cur.nextTokens + (idx to next),
                        exhaustedTabs = cur.exhaustedTabs + (idx to exhausted),
                        isLoadingMore = false
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _uiState.update { it.copy(isLoadingMore = false) }
            }
        }
    }

    companion object {
        private const val KEY_SELECTED_TAB = "explore_selected_tab"
        private const val KEY_LAST_REQUEST_SEQ = "explore_last_req_seq"
        private const val KEY_TAB_QUERIES = "explore_tab_queries_json"
        private const val KEY_TAB_SCROLLS = "explore_tab_scrolls_json"
    }
}
