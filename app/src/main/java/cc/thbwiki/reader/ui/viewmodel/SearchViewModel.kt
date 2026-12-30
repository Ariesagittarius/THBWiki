package cc.thbwiki.reader.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cc.thbwiki.reader.data.local.SearchHistoryEntity
import cc.thbwiki.reader.data.model.CirrusSearchScope
import cc.thbwiki.reader.data.model.SavedSmwPreset
import cc.thbwiki.reader.data.model.SearchResultItem
import cc.thbwiki.reader.data.model.SmwFilterCondition
import cc.thbwiki.reader.data.model.SmwQueryResponse
import cc.thbwiki.reader.data.model.SmwQuerySpec
import cc.thbwiki.reader.data.model.SmwResultItem
import cc.thbwiki.reader.data.model.SmwSearchCatalog
import cc.thbwiki.reader.data.model.SmwSearchTemplate
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.SearchGateway
import cc.thbwiki.reader.ui.screens.AdvancedSearchSessionCache
import cc.thbwiki.reader.ui.screens.SearchSessionCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

enum class SearchRootMode {
    FULL_TEXT,
    SEMANTIC
}

@Immutable
data class SearchUiState(
    val searchMode: SearchRootMode = SearchRootMode.FULL_TEXT,
    val activeScope: CirrusSearchScope = CirrusSearchScope.ALL,
    val titleOnly: Boolean = false,
    val query: String = "",
    val suggestions: List<String> = emptyList(),
    val results: List<SearchResultItem> = emptyList(),
    val isSearching: Boolean = false,
    val isLoadingMoreResults: Boolean = false,
    val hasMoreResults: Boolean = false,
    val hasSearched: Boolean = false,
    val fullTextError: String? = null,
    val randomKeywords: List<String> = emptyList(),
    val isRefreshingKeywords: Boolean = false,
    val refreshSpinCount: Int = 0,
    val initialScrollIndex: Int = 0,
    val initialScrollOffset: Int = 0,
    // SMW Semantic state
    val smwSelectedTemplateId: String = "custom",
    val smwConditions: List<SmwFilterCondition> = emptyList(),
    val smwSortProperty: String? = null,
    val smwSortDesc: Boolean = true,
    val smwResults: List<SmwResultItem> = emptyList(),
    val smwNextOffset: Int? = null,
    val smwQueryTimeSec: Float? = null,
    val smwHasExecuted: Boolean = false,
    val smwBuilderExpanded: Boolean = true,
    val smwIsLoading: Boolean = false,
    val smwIsLoadingMore: Boolean = false,
    val smwErrorMsg: String? = null,
    val smwInitialScrollIndex: Int = 0,
    val smwInitialScrollOffset: Int = 0
)

class SearchViewModel(
    private val gateway: SearchGateway,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val json = Json { ignoreUnknownKeys = true }

    val searchHistory: StateFlow<List<SearchHistoryEntity>> = gateway.observeSearchHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    val savedSmwPresets: StateFlow<List<SavedSmwPreset>> = gateway.savedSmwPresets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val prefixQueryFlow = MutableStateFlow("")
    private var fullTextJob: Job? = null
    private var smwJob: Job? = null
    private var randomKeywordsJob: Job? = null
    private var lastConsumedPivotVersion = 0

    init {
        viewModelScope.launch {
            prefixQueryFlow
                .debounce(220L)
                .distinctUntilChanged()
                .flatMapLatest { q ->
                    flow {
                        if (q.isBlank()) {
                            emit(q to emptyList<String>())
                        } else {
                            val fetched = runCatching { gateway.searchPrefix(q) }.getOrDefault(emptyList())
                            emit(q to fetched)
                        }
                    }
                }
                .collectLatest { (q, fetched) ->
                    if (_uiState.value.query == q && !_uiState.value.hasSearched) {
                        _uiState.update { it.copy(suggestions = fetched) }
                        syncFullTextCache()
                    }
                }
        }

        val state = _uiState.value
        if (AdvancedSearchSessionCache.autoRunPending) {
            consumePivotIfNeeded(AdvancedSearchSessionCache.pivotVersion)
        } else {
            if (state.hasSearched && state.results.isEmpty() && state.query.isNotBlank()) {
                executeSearch(state.query, state.activeScope, state.titleOnly)
            }
            if (state.smwHasExecuted && state.smwResults.isEmpty()) {
                runSmwQuery(appendOffset = 0)
            }
        }
        if (state.randomKeywords.isEmpty()) {
            refreshRandomKeywords()
        }
    }

    private fun buildInitialState(): SearchUiState {
        val isColdCache = SearchSessionCache.query.isBlank() &&
            !SearchSessionCache.hasSearched &&
            SearchSessionCache.results.isEmpty() &&
            !AdvancedSearchSessionCache.hasExecuted &&
            AdvancedSearchSessionCache.results.isEmpty() &&
            !AdvancedSearchSessionCache.autoRunPending

        val mode = if (AdvancedSearchSessionCache.autoRunPending || SearchSessionCache.mode == 1) {
            SearchRootMode.SEMANTIC
        } else if (isColdCache && savedStateHandle.contains(KEY_SEARCH_MODE)) {
            if (savedStateHandle.get<Int>(KEY_SEARCH_MODE) == 1) SearchRootMode.SEMANTIC else SearchRootMode.FULL_TEXT
        } else {
            if (SearchSessionCache.mode == 1) SearchRootMode.SEMANTIC else SearchRootMode.FULL_TEXT
        }

        val scope = if (isColdCache && savedStateHandle.contains(KEY_SCOPE_ID)) {
            val id = savedStateHandle.get<String>(KEY_SCOPE_ID)
            CirrusSearchScope.entries.firstOrNull { it.id == id } ?: SearchSessionCache.scope
        } else {
            SearchSessionCache.scope
        }

        val titleOnly = if (isColdCache && savedStateHandle.contains(KEY_TITLE_ONLY)) {
            savedStateHandle.get<Boolean>(KEY_TITLE_ONLY) ?: SearchSessionCache.titleOnly
        } else {
            SearchSessionCache.titleOnly
        }

        val query = if (isColdCache && savedStateHandle.contains(KEY_QUERY)) {
            savedStateHandle.get<String>(KEY_QUERY).orEmpty()
        } else {
            SearchSessionCache.query
        }

        val hasSearched = if (isColdCache && savedStateHandle.contains(KEY_HAS_SEARCHED)) {
            savedStateHandle.get<Boolean>(KEY_HAS_SEARCHED) ?: false
        } else {
            SearchSessionCache.hasSearched
        }

        val smwTplId = if (isColdCache && savedStateHandle.contains(KEY_SMW_TEMPLATE_ID)) {
            savedStateHandle.get<String>(KEY_SMW_TEMPLATE_ID) ?: AdvancedSearchSessionCache.selectedTemplateId
        } else {
            AdvancedSearchSessionCache.selectedTemplateId
        }

        val smwConditions = if (isColdCache && savedStateHandle.contains(KEY_SMW_CONDITIONS_JSON)) {
            savedStateHandle.get<String>(KEY_SMW_CONDITIONS_JSON)?.takeIf { it.isNotBlank() }?.let { raw ->
                runCatching { json.decodeFromString<List<SmwFilterCondition>>(raw) }.getOrNull()
            } ?: AdvancedSearchSessionCache.conditions
        } else {
            AdvancedSearchSessionCache.conditions
        }

        val smwSortProp = if (isColdCache && savedStateHandle.contains(KEY_SMW_SORT_PROPERTY)) {
            savedStateHandle.get<String>(KEY_SMW_SORT_PROPERTY)?.takeIf { it.isNotBlank() }
        } else {
            AdvancedSearchSessionCache.sortProperty
        }

        val smwSortDesc = if (isColdCache && savedStateHandle.contains(KEY_SMW_SORT_DESC)) {
            savedStateHandle.get<Boolean>(KEY_SMW_SORT_DESC) ?: AdvancedSearchSessionCache.sortDesc
        } else {
            AdvancedSearchSessionCache.sortDesc
        }

        val smwHasExecuted = if (isColdCache && savedStateHandle.contains(KEY_SMW_HAS_EXECUTED)) {
            savedStateHandle.get<Boolean>(KEY_SMW_HAS_EXECUTED) ?: AdvancedSearchSessionCache.hasExecuted
        } else {
            AdvancedSearchSessionCache.hasExecuted
        }

        val smwBuilderExpanded = if (isColdCache && savedStateHandle.contains(KEY_SMW_BUILDER_EXPANDED)) {
            savedStateHandle.get<Boolean>(KEY_SMW_BUILDER_EXPANDED) ?: AdvancedSearchSessionCache.builderExpanded
        } else {
            AdvancedSearchSessionCache.builderExpanded
        }

        return SearchUiState(
            searchMode = mode,
            activeScope = scope,
            titleOnly = titleOnly,
            query = query,
            suggestions = SearchSessionCache.suggestions,
            results = SearchSessionCache.results,
            hasMoreResults = SearchSessionCache.results.size >= 20,
            hasSearched = hasSearched,
            randomKeywords = SearchSessionCache.randomKeywords,
            initialScrollIndex = savedStateHandle.get<Int>(KEY_SCROLL_INDEX) ?: SearchSessionCache.scrollIndex,
            initialScrollOffset = savedStateHandle.get<Int>(KEY_SCROLL_OFFSET) ?: SearchSessionCache.scrollOffset,
            smwSelectedTemplateId = smwTplId,
            smwConditions = smwConditions,
            smwSortProperty = smwSortProp,
            smwSortDesc = smwSortDesc,
            smwResults = AdvancedSearchSessionCache.results,
            smwNextOffset = AdvancedSearchSessionCache.nextOffset,
            smwQueryTimeSec = AdvancedSearchSessionCache.queryTimeSec,
            smwHasExecuted = smwHasExecuted,
            smwBuilderExpanded = smwBuilderExpanded,
            smwInitialScrollIndex = AdvancedSearchSessionCache.scrollIndex,
            smwInitialScrollOffset = AdvancedSearchSessionCache.scrollOffset
        )
    }

    fun syncFromExternalNavigation() {
        consumePivotIfNeeded(AdvancedSearchSessionCache.pivotVersion)
        val extQuery = SearchSessionCache.query
        val extMode = if (SearchSessionCache.mode == 1) SearchRootMode.SEMANTIC else SearchRootMode.FULL_TEXT
        val cur = _uiState.value
        if (extQuery.isEmpty() && !SearchSessionCache.hasSearched && cur.query.isNotEmpty() && cur.hasSearched) {
            updateQuery("")
            setSearchMode(extMode)
        } else if (extMode != cur.searchMode && !AdvancedSearchSessionCache.autoRunPending) {
            setSearchMode(extMode)
        }
    }

    fun consumePivotIfNeeded(pivotVersion: Int) {
        if (!AdvancedSearchSessionCache.autoRunPending && pivotVersion <= lastConsumedPivotVersion) return
        if (!AdvancedSearchSessionCache.autoRunPending) return

        lastConsumedPivotVersion = AdvancedSearchSessionCache.pivotVersion
        AdvancedSearchSessionCache.autoRunPending = false
        savedStateHandle[KEY_SEARCH_MODE] = 1
        savedStateHandle[KEY_SMW_TEMPLATE_ID] = AdvancedSearchSessionCache.selectedTemplateId
        savedStateHandle[KEY_SMW_CONDITIONS_JSON] = json.encodeToString(AdvancedSearchSessionCache.conditions)
        savedStateHandle[KEY_SMW_SORT_PROPERTY] = AdvancedSearchSessionCache.sortProperty.orEmpty()
        savedStateHandle[KEY_SMW_SORT_DESC] = AdvancedSearchSessionCache.sortDesc
        savedStateHandle[KEY_SMW_HAS_EXECUTED] = false
        savedStateHandle[KEY_SMW_BUILDER_EXPANDED] = true

        _uiState.update {
            it.copy(
                searchMode = SearchRootMode.SEMANTIC,
                smwSelectedTemplateId = AdvancedSearchSessionCache.selectedTemplateId,
                smwConditions = AdvancedSearchSessionCache.conditions,
                smwSortProperty = AdvancedSearchSessionCache.sortProperty,
                smwSortDesc = AdvancedSearchSessionCache.sortDesc,
                smwResults = emptyList(),
                smwNextOffset = null,
                smwQueryTimeSec = null,
                smwHasExecuted = false,
                smwBuilderExpanded = true,
                smwErrorMsg = null
            )
        }
        syncFullTextCache()

        if (AdvancedSearchSessionCache.conditions.any { it.isValid() }) {
            val tpl = SmwSearchCatalog.findTemplate(AdvancedSearchSessionCache.selectedTemplateId)
            val pivotSpec = SmwQuerySpec(
                templateId = tpl.id,
                baseConditions = tpl.baseConditions,
                userConditions = AdvancedSearchSessionCache.conditions,
                printouts = tpl.defaultPrintouts,
                sortProperty = AdvancedSearchSessionCache.sortProperty,
                sortDesc = AdvancedSearchSessionCache.sortDesc,
                limit = 20,
                offset = 0
            )
            runSmwQuery(appendOffset = 0, specOverride = pivotSpec)
        }
    }

    fun setSearchMode(mode: SearchRootMode) {
        savedStateHandle[KEY_SEARCH_MODE] = if (mode == SearchRootMode.SEMANTIC) 1 else 0
        _uiState.update { it.copy(searchMode = mode) }
        syncFullTextCache()
    }

    fun updateQuery(newQuery: String) {
        savedStateHandle[KEY_QUERY] = newQuery
        if (newQuery.isBlank()) {
            savedStateHandle[KEY_HAS_SEARCHED] = false
            savedStateHandle[KEY_SCROLL_INDEX] = 0
            savedStateHandle[KEY_SCROLL_OFFSET] = 0
            _uiState.update {
                it.copy(
                    query = newQuery,
                    suggestions = emptyList(),
                    hasSearched = false,
                    results = emptyList(),
                    hasMoreResults = false,
                    fullTextError = null,
                    initialScrollIndex = 0,
                    initialScrollOffset = 0
                )
            }
            prefixQueryFlow.value = ""
            syncFullTextCache()
            return
        }
        _uiState.update {
            it.copy(
                query = newQuery,
                hasSearched = false,
                fullTextError = null
            )
        }
        syncFullTextCache()
        prefixQueryFlow.value = newQuery
    }

    fun selectScope(scope: CirrusSearchScope) {
        val current = _uiState.value
        if (current.activeScope == scope) return
        savedStateHandle[KEY_SCOPE_ID] = scope.id
        _uiState.update { it.copy(activeScope = scope) }
        syncFullTextCache()
        if (current.hasSearched && current.query.isNotBlank()) {
            executeSearch(current.query, targetScope = scope, targetTitleOnly = current.titleOnly)
        }
    }

    fun toggleTitleOnly() {
        val current = _uiState.value
        val next = !current.titleOnly
        savedStateHandle[KEY_TITLE_ONLY] = next
        _uiState.update { it.copy(titleOnly = next) }
        syncFullTextCache()
        if (current.hasSearched && current.query.isNotBlank()) {
            executeSearch(current.query, targetScope = current.activeScope, targetTitleOnly = next)
        }
    }

    fun executeSearch(
        q: String,
        targetScope: CirrusSearchScope = _uiState.value.activeScope,
        targetTitleOnly: Boolean = _uiState.value.titleOnly
    ) {
        val trimmed = q.trim()
        if (trimmed.isBlank()) return
        prefixQueryFlow.value = ""
        fullTextJob?.cancel()
        savedStateHandle[KEY_QUERY] = trimmed
        savedStateHandle[KEY_HAS_SEARCHED] = true
        savedStateHandle[KEY_SCROLL_INDEX] = 0
        savedStateHandle[KEY_SCROLL_OFFSET] = 0
        _uiState.update {
            it.copy(
                query = trimmed,
                isSearching = true,
                isLoadingMoreResults = false,
                hasSearched = true,
                fullTextError = null,
                initialScrollIndex = 0,
                initialScrollOffset = 0
            )
        }
        syncFullTextCache()

        fullTextJob = viewModelScope.launch {
            runCatching {
                gateway.searchFullText(
                    query = trimmed,
                    offset = 0,
                    namespaces = targetScope.namespaces,
                    titleOnly = targetTitleOnly
                )
            }.onSuccess { fetched ->
                _uiState.update {
                    it.copy(
                        results = fetched,
                        hasMoreResults = fetched.size >= 20,
                        isSearching = false,
                        fullTextError = null
                    )
                }
                syncFullTextCache()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update {
                    it.copy(
                        results = emptyList(),
                        hasMoreResults = false,
                        isSearching = false,
                        fullTextError = NetworkErrorFormatter.format(err, "全文搜索").toCompactMessage()
                    )
                }
                syncFullTextCache()
            }
        }
    }

    fun loadMoreFullTextResults() {
        val state = _uiState.value
        if (state.isSearching || state.isLoadingMoreResults || !state.hasMoreResults) return
        val trimmed = state.query.trim()
        if (trimmed.isBlank()) return
        val nextOffset = state.results.size
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoreResults = true) }
            runCatching {
                gateway.searchFullText(
                    query = trimmed,
                    offset = nextOffset,
                    namespaces = state.activeScope.namespaces,
                    titleOnly = state.titleOnly
                )
            }.onSuccess { more ->
                _uiState.update { cur ->
                    val existing = cur.results.mapTo(HashSet()) { "${it.pageId}_${it.title}" }
                    val fresh = more.filter { existing.add("${it.pageId}_${it.title}") }
                    cur.copy(
                        results = cur.results + fresh,
                        hasMoreResults = more.size >= 20 && fresh.isNotEmpty(),
                        isLoadingMoreResults = false
                    )
                }
                syncFullTextCache()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update { it.copy(isLoadingMoreResults = false) }
            }
        }
    }

    fun refreshRandomKeywords() {
        randomKeywordsJob?.cancel()
        _uiState.update { it.copy(refreshSpinCount = it.refreshSpinCount + 1, isRefreshingKeywords = true) }
        randomKeywordsJob = viewModelScope.launch {
            val fresh = runCatching { gateway.fetchRandomKeywords(10) }.getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    randomKeywords = if (fresh.isNotEmpty()) fresh else it.randomKeywords,
                    isRefreshingKeywords = false
                )
            }
            syncFullTextCache()
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            gateway.clearSearchHistory()
        }
    }

    fun saveFullTextScrollPosition(index: Int, offset: Int) {
        savedStateHandle[KEY_SCROLL_INDEX] = index
        savedStateHandle[KEY_SCROLL_OFFSET] = offset
        _uiState.update { it.copy(initialScrollIndex = index, initialScrollOffset = offset) }
        syncFullTextCache()
    }

    // --- SMW Advanced Search ---

    suspend fun browseSmwProperties(search: String = "", limit: Int = 40): List<String> =
        gateway.browseSmwProperties(search, limit)

    suspend fun browseSmwPropertyValues(property: String, search: String = "", limit: Int = 24): List<String> =
        gateway.browseSmwPropertyValues(property, search, limit)

    fun selectSmwTemplate(tpl: SmwSearchTemplate) {
        val nextConds = tpl.starterConditions.map { it.copy(id = UUID.randomUUID().toString()) }
        savedStateHandle[KEY_SMW_TEMPLATE_ID] = tpl.id
        savedStateHandle[KEY_SMW_CONDITIONS_JSON] = json.encodeToString(nextConds)
        savedStateHandle[KEY_SMW_SORT_PROPERTY] = tpl.defaultSort.orEmpty()
        savedStateHandle[KEY_SMW_SORT_DESC] = tpl.defaultSortDesc
        savedStateHandle[KEY_SMW_BUILDER_EXPANDED] = true
        _uiState.update {
            it.copy(
                smwSelectedTemplateId = tpl.id,
                smwConditions = nextConds,
                smwSortProperty = tpl.defaultSort,
                smwSortDesc = tpl.defaultSortDesc,
                smwBuilderExpanded = true,
                smwErrorMsg = null
            )
        }
        syncSmwCache()
    }

    fun applySmwPreset(preset: SavedSmwPreset) {
        val nextTplId = preset.templateId ?: "custom"
        val nextConds = preset.conditions.map { it.copy(id = UUID.randomUUID().toString()) }
        savedStateHandle[KEY_SMW_TEMPLATE_ID] = nextTplId
        savedStateHandle[KEY_SMW_CONDITIONS_JSON] = json.encodeToString(nextConds)
        savedStateHandle[KEY_SMW_SORT_PROPERTY] = preset.sortProperty.orEmpty()
        savedStateHandle[KEY_SMW_SORT_DESC] = preset.sortDesc
        savedStateHandle[KEY_SMW_BUILDER_EXPANDED] = true
        _uiState.update {
            it.copy(
                smwSelectedTemplateId = nextTplId,
                smwConditions = nextConds,
                smwSortProperty = preset.sortProperty,
                smwSortDesc = preset.sortDesc,
                smwBuilderExpanded = true,
                smwErrorMsg = null
            )
        }
        syncSmwCache()
    }

    fun upsertSmwCondition(newCond: SmwFilterCondition) {
        _uiState.update { state ->
            val idx = state.smwConditions.indexOfFirst { it.id == newCond.id }
            val next = if (idx >= 0) {
                state.smwConditions.toMutableList().apply { set(idx, newCond) }
            } else {
                state.smwConditions + newCond
            }
            savedStateHandle[KEY_SMW_CONDITIONS_JSON] = json.encodeToString(next)
            state.copy(smwConditions = next)
        }
        syncSmwCache()
    }

    fun removeSmwCondition(condId: String) {
        _uiState.update { state ->
            val next = state.smwConditions.filterNot { it.id == condId }
            savedStateHandle[KEY_SMW_CONDITIONS_JSON] = json.encodeToString(next)
            state.copy(smwConditions = next)
        }
        syncSmwCache()
    }

    fun setSmwSort(property: String?, desc: Boolean) {
        savedStateHandle[KEY_SMW_SORT_PROPERTY] = property.orEmpty()
        savedStateHandle[KEY_SMW_SORT_DESC] = desc
        _uiState.update { it.copy(smwSortProperty = property, smwSortDesc = desc) }
        syncSmwCache()
    }

    fun setSmwBuilderExpanded(expanded: Boolean) {
        savedStateHandle[KEY_SMW_BUILDER_EXPANDED] = expanded
        _uiState.update { it.copy(smwBuilderExpanded = expanded) }
        syncSmwCache()
    }

    fun saveSmwPreset(name: String) {
        val state = _uiState.value
        val activeTemplate = SmwSearchCatalog.findTemplate(state.smwSelectedTemplateId)
        val cleanName = name.trim().ifBlank { activeTemplate.name }
        val preset = SavedSmwPreset(
            name = cleanName,
            templateId = state.smwSelectedTemplateId,
            conditions = state.smwConditions.filter { it.isValid() },
            printouts = activeTemplate.defaultPrintouts,
            sortProperty = state.smwSortProperty,
            sortDesc = state.smwSortDesc
        )
        viewModelScope.launch {
            gateway.saveSmwPreset(preset)
        }
    }

    fun deleteSmwPreset(id: String) {
        viewModelScope.launch {
            gateway.deleteSmwPreset(id)
        }
    }

    fun currentSmwSpec(): SmwQuerySpec {
        val state = _uiState.value
        val tpl = SmwSearchCatalog.findTemplate(state.smwSelectedTemplateId)
        return SmwQuerySpec(
            templateId = tpl.id,
            baseConditions = tpl.baseConditions,
            userConditions = state.smwConditions,
            printouts = tpl.defaultPrintouts,
            sortProperty = state.smwSortProperty,
            sortDesc = state.smwSortDesc,
            limit = 20,
            offset = 0
        )
    }

    fun runSmwQuery(appendOffset: Int = 0, specOverride: SmwQuerySpec? = null) {
        val spec = (specOverride ?: currentSmwSpec()).copy(offset = appendOffset)
        if (spec.toAskQueryString().isBlank()) return
        smwJob?.cancel()
        smwJob = viewModelScope.launch {
            if (appendOffset == 0) {
                _uiState.update {
                    it.copy(
                        smwIsLoading = true,
                        smwIsLoadingMore = false,
                        smwErrorMsg = null,
                        smwInitialScrollIndex = 0,
                        smwInitialScrollOffset = 0
                    )
                }
            } else {
                _uiState.update { it.copy(smwIsLoadingMore = true) }
            }
            runCatching {
                gateway.executeSmwSearch(spec)
            }.onSuccess { resp ->
                _uiState.update { cur ->
                    if (appendOffset == 0) {
                        val collapsedBuilder = if (resp.items.isNotEmpty()) false else cur.smwBuilderExpanded
                        savedStateHandle[KEY_SMW_HAS_EXECUTED] = true
                        savedStateHandle[KEY_SMW_BUILDER_EXPANDED] = collapsedBuilder
                        cur.copy(
                            smwResults = resp.items,
                            smwHasExecuted = true,
                            smwBuilderExpanded = collapsedBuilder,
                            smwNextOffset = resp.nextOffset,
                            smwQueryTimeSec = resp.queryTimeSec,
                            smwErrorMsg = null,
                            smwIsLoading = false,
                            smwIsLoadingMore = false
                        )
                    } else {
                        val existingKeys = cur.smwResults.mapTo(HashSet()) { it.fullKey }
                        val merged = cur.smwResults + resp.items.filterNot { it.fullKey in existingKeys }
                        cur.copy(
                            smwResults = merged,
                            smwNextOffset = resp.nextOffset,
                            smwQueryTimeSec = resp.queryTimeSec,
                            smwErrorMsg = null,
                            smwIsLoading = false,
                            smwIsLoadingMore = false
                        )
                    }
                }
                syncSmwCache()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update { cur ->
                    if (appendOffset == 0) {
                        savedStateHandle[KEY_SMW_HAS_EXECUTED] = true
                        cur.copy(
                            smwErrorMsg = err.message?.takeIf { it.isNotBlank() } ?: "语义查询失败，请检查网络或条件语法",
                            smwHasExecuted = true,
                            smwIsLoading = false,
                            smwIsLoadingMore = false
                        )
                    } else {
                        cur.copy(smwIsLoading = false, smwIsLoadingMore = false)
                    }
                }
                syncSmwCache()
            }
        }
    }

    fun saveSmwScrollPosition(index: Int, offset: Int) {
        _uiState.update { it.copy(smwInitialScrollIndex = index, smwInitialScrollOffset = offset) }
        syncSmwCache()
    }

    private fun syncFullTextCache() {
        val state = _uiState.value
        SearchSessionCache.mode = if (state.searchMode == SearchRootMode.SEMANTIC) 1 else 0
        SearchSessionCache.scope = state.activeScope
        SearchSessionCache.titleOnly = state.titleOnly
        SearchSessionCache.query = state.query
        SearchSessionCache.suggestions = state.suggestions
        SearchSessionCache.results = state.results
        SearchSessionCache.hasSearched = state.hasSearched
        SearchSessionCache.randomKeywords = state.randomKeywords
        SearchSessionCache.scrollIndex = state.initialScrollIndex
        SearchSessionCache.scrollOffset = state.initialScrollOffset
    }

    private fun syncSmwCache() {
        val state = _uiState.value
        AdvancedSearchSessionCache.selectedTemplateId = state.smwSelectedTemplateId
        AdvancedSearchSessionCache.conditions = state.smwConditions
        AdvancedSearchSessionCache.sortProperty = state.smwSortProperty
        AdvancedSearchSessionCache.sortDesc = state.smwSortDesc
        AdvancedSearchSessionCache.results = state.smwResults
        AdvancedSearchSessionCache.nextOffset = state.smwNextOffset
        AdvancedSearchSessionCache.queryTimeSec = state.smwQueryTimeSec
        AdvancedSearchSessionCache.hasExecuted = state.smwHasExecuted
        AdvancedSearchSessionCache.builderExpanded = state.smwBuilderExpanded
        AdvancedSearchSessionCache.scrollIndex = state.smwInitialScrollIndex
        AdvancedSearchSessionCache.scrollOffset = state.smwInitialScrollOffset
    }

    companion object {
        const val KEY_SEARCH_MODE = "search_mode"
        const val KEY_QUERY = "search_query"
        const val KEY_SCOPE_ID = "search_scope_id"
        const val KEY_TITLE_ONLY = "search_title_only"
        const val KEY_HAS_SEARCHED = "search_has_searched"
        const val KEY_SCROLL_INDEX = "search_scroll_index"
        const val KEY_SCROLL_OFFSET = "search_scroll_offset"
        const val KEY_SMW_TEMPLATE_ID = "smw_template_id"
        const val KEY_SMW_CONDITIONS_JSON = "smw_conditions_json"
        const val KEY_SMW_SORT_PROPERTY = "smw_sort_property"
        const val KEY_SMW_SORT_DESC = "smw_sort_desc"
        const val KEY_SMW_HAS_EXECUTED = "smw_has_executed"
        const val KEY_SMW_BUILDER_EXPANDED = "smw_builder_expanded"
    }
}
