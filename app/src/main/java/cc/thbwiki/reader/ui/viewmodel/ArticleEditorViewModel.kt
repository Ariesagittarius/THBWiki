package cc.thbwiki.reader.ui.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.editor.ActiveParserFunctionContext
import cc.thbwiki.reader.data.editor.ActiveTemplateCallContext
import cc.thbwiki.reader.data.editor.ArticleEditRequest
import cc.thbwiki.reader.data.editor.CachedEditToolsSnapshot
import cc.thbwiki.reader.data.editor.CreatePagePolicy
import cc.thbwiki.reader.data.editor.CursorSectionMatch
import cc.thbwiki.reader.data.editor.EditConflictPrecheckResult
import cc.thbwiki.reader.data.editor.EditSubmissionDecision
import cc.thbwiki.reader.data.editor.EditSubmissionPolicy
import cc.thbwiki.reader.data.editor.EditSubmitOutcome
import cc.thbwiki.reader.data.editor.EditorCaptchaAnswer
import cc.thbwiki.reader.data.editor.EditorCaptchaChallenge
import cc.thbwiki.reader.data.editor.EditorCompletionItem
import cc.thbwiki.reader.data.editor.EditorDiffMode
import cc.thbwiki.reader.data.editor.EditorDocumentMode
import cc.thbwiki.reader.data.json.JsonDiagnosticSeverity
import cc.thbwiki.reader.data.json.JsonDocumentEngine
import cc.thbwiki.reader.data.editor.EditorDraftRecord
import cc.thbwiki.reader.data.editor.WikitextLintSeverity
import cc.thbwiki.reader.data.lua.analysis.LuaLintSeverity
import cc.thbwiki.reader.data.lua.analysis.LuaModuleAnalysisReport
import cc.thbwiki.reader.data.lua.analysis.LuaModuleAnalyzer
import cc.thbwiki.reader.data.lua.console.LuaUnitTestCase
import cc.thbwiki.reader.data.lua.console.LuaUnitTestResult
import cc.thbwiki.reader.data.lua.console.ScribuntoConsoleEntry
import cc.thbwiki.reader.data.editor.EditorPagePermissionState
import cc.thbwiki.reader.data.editor.EditorPreviewResult
import cc.thbwiki.reader.data.editor.EditorUploadOutcome
import cc.thbwiki.reader.data.editor.EditorWorkflowParsers
import cc.thbwiki.reader.data.editor.EditorWorkflowRepository
import cc.thbwiki.reader.data.editor.LoadedEditableWikitext
import cc.thbwiki.reader.data.editor.LocalEditorPreferences
import cc.thbwiki.reader.data.editor.ParserFunctionDocRepository
import cc.thbwiki.reader.data.editor.ParserFunctionDocStatus
import cc.thbwiki.reader.data.editor.ScannedWikitextLink
import cc.thbwiki.reader.data.editor.ServerCompareDiffResult
import cc.thbwiki.reader.data.editor.TemplateCallSemanticSummary
import cc.thbwiki.reader.data.editor.TemplateParamInfo
import cc.thbwiki.reader.data.editor.ThbActiveFormAssist
import cc.thbwiki.reader.data.editor.ThbFormEditRepository
import cc.thbwiki.reader.data.editor.WikitextCursorContext
import cc.thbwiki.reader.data.editor.WikitextDiffResult
import cc.thbwiki.reader.data.editor.WikitextLineDiff
import cc.thbwiki.reader.data.editor.WikitextLinkScanner
import cc.thbwiki.reader.data.editor.WikitextLintIssue
import cc.thbwiki.reader.data.editor.WikitextLocalLinter
import cc.thbwiki.reader.data.editor.WikitextParserFunctionCallContextResolver
import cc.thbwiki.reader.data.editor.WikitextSiteInfo
import cc.thbwiki.reader.data.editor.WikitextTemplateCallContextResolver
import cc.thbwiki.reader.data.editor.computePreviewContentHash
import cc.thbwiki.reader.data.editor.detectWikitextCursorContext
import cc.thbwiki.reader.data.editor.extractCursorSectionSlice
import cc.thbwiki.reader.data.editor.resolveCursorSectionHeading
import cc.thbwiki.reader.data.editor.revertDiffHunk
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.ArticleEditorGateway
import cc.thbwiki.reader.data.settings.EditorDefaultsSnapshot
import cc.thbwiki.reader.data.template.TemplateInspectionReport
import cc.thbwiki.reader.data.watchlist.WatchlistRepository
import cc.thbwiki.reader.ui.components.editor.EditorSubmitNotice
import cc.thbwiki.reader.ui.components.editor.EditorViewMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
private data class SavedEditorSectionDto(
    val index: String,
    val level: Int,
    val title: String,
    val number: String,
    val anchor: String,
    val htmlLevel: Int = level + 1
)

@Serializable
private data class SavedEditRequestDto(
    val title: String,
    val displayTitle: String = title,
    val section: String? = null,
    val sectionTitle: String? = null,
    val availableSections: List<SavedEditorSectionDto> = emptyList(),
    val isCreateNewPage: Boolean = false,
    val initialSummary: String? = null
)

data class EditorLinkDiagnosticsState(
    val expectedText: String,
    val scannedLinks: List<ScannedWikitextLink>,
    val missingTitles: Set<String>
)

data class EditorLintDiagnosticsState(
    val expectedText: String,
    val issues: List<WikitextLintIssue>
)

data class LuaConsoleWikiRenderState(
    val isLoading: Boolean = false,
    val result: EditorPreviewResult? = null,
    val errorMessage: String? = null,
    val showRendered: Boolean = true
)

data class ArticleEditorUiState(
    val activeRequest: ArticleEditRequest = ArticleEditRequest(title = ""),
    val documentMode: EditorDocumentMode = EditorDocumentMode.WIKITEXT,
    val activeTab: EditorViewMode = EditorViewMode.EDIT,
    val loadedSource: LoadedEditableWikitext? = null,
    val isLoadingSource: Boolean = true,
    val loadError: String? = null,
    val originalWikitext: String = "",
    val currentWikitext: String = "",
    val editSummary: String = "",
    val isMinorEdit: Boolean = false,
    val userTouchedMinor: Boolean = false,
    val watchThisPage: Boolean = false,
    val userTouchedWatch: Boolean = false,
    val siteInfo: WikitextSiteInfo = WikitextSiteInfo.BUILTIN_FALLBACK,
    val pagePermissionState: EditorPagePermissionState? = null,
    val recentUserSummaries: List<String> = emptyList(),
    val editToolsSnapshot: CachedEditToolsSnapshot = EditorWorkflowParsers.DEFAULT_EDIT_TOOLS_SNAPSHOT,
    val isRefreshingEditTools: Boolean = false,
    val recoverableDraft: EditorDraftRecord? = null,
    val draftStatusLabel: String? = null,
    // Preview
    val previewResult: EditorPreviewResult? = null,
    val isLoadingPreview: Boolean = false,
    val previewError: String? = null,
    val singleSectionPreviewOnly: Boolean = false,
    val previewCursorMatch: CursorSectionMatch? = null,
    val previewScopeLabel: String? = null,
    val previewScrollToken: Int = 0,
    // Diff & Conflict
    val diffMode: EditorDiffMode = EditorDiffMode.LOCAL_INSTANT,
    val localDiffResult: WikitextDiffResult = WikitextDiffResult(emptyList(), 0, 0),
    val serverCompareResult: ServerCompareDiffResult? = null,
    val serverCompareSignature: String? = null,
    val isLoadingServerCompare: Boolean = false,
    val serverCompareError: String? = null,
    val conflictPrecheck: EditConflictPrecheckResult? = null,
    // Intelligence & Diagnostics
    val activeCursorContext: WikitextCursorContext? = null,
    val activeTemplateCall: ActiveTemplateCallContext? = null,
    val activeTemplateSummary: TemplateCallSemanticSummary? = null,
    val activeFormAssist: ThbActiveFormAssist? = null,
    val activeParserFunctionContext: ActiveParserFunctionContext? = null,
    val completionItems: List<EditorCompletionItem> = emptyList(),
    val isLoadingCompletions: Boolean = false,
    val linkDiagnostics: EditorLinkDiagnosticsState? = null,
    val localLintDiagnostics: EditorLintDiagnosticsState? = null,
    val templateDiagnostics: EditorLintDiagnosticsState? = null,
    // Publish & Safety
    val isSubmitting: Boolean = false,
    val pendingCaptcha: EditorCaptchaChallenge? = null,
    val captchaInput: String = "",
    val activeSubmitNotice: EditorSubmitNotice? = null,
    val submitErrorBanner: String? = null,
    val isUploadingImage: Boolean = false,
    val uploadOutcome: EditorUploadOutcome? = null,
    // Scribunto Lua Module IDE State
    val luaAnalysisReport: LuaModuleAnalysisReport? = null,
    val luaConsoleEntries: List<ScribuntoConsoleEntry> = emptyList(),
    val luaConsoleWikiRenders: Map<Long, LuaConsoleWikiRenderState> = emptyMap(),
    val isRunningLuaConsole: Boolean = false,
    val luaConsoleSessionSize: Int = 0,
    val luaConsoleSessionMaxSize: Int = 0,
    val luaUnitTests: List<LuaUnitTestCase> = emptyList(),
    val luaUnitTestResults: List<LuaUnitTestResult> = emptyList(),
    val isRunningLuaTests: Boolean = false
) {
    val resolvedTitle: String
        get() = loadedSource?.title?.ifBlank { activeRequest.title } ?: activeRequest.title

    val hasUnsavedChanges: Boolean
        get() = loadedSource != null && currentWikitext != originalWikitext
}

sealed interface ArticleEditorUiEffect {
    data class SyncEditorText(val text: String, val undoable: Boolean = false) : ArticleEditorUiEffect
    data class ShowSnackbar(val message: String) : ArticleEditorUiEffect
    data class ShowToast(val message: String) : ArticleEditorUiEffect
    data class Published(val canonicalTitle: String, val noChange: Boolean) : ArticleEditorUiEffect
    data object CloseEditor : ArticleEditorUiEffect
    data object ShowDiscardDialog : ArticleEditorUiEffect
    data object ShowSummaryDialogForPublish : ArticleEditorUiEffect
    data object ShowReloginSheet : ArticleEditorUiEffect
    data object ShowWebEditGuideDialog : ArticleEditorUiEffect
    data class ImageUploadedInsert(val wikilink: String) : ArticleEditorUiEffect
}

class ArticleEditorViewModel(
    private val gateway: ArticleEditorGateway,
    private val savedStateHandle: SavedStateHandle,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default
) : ViewModel() {

    val authRepository: AuthRepository get() = gateway.authRepository
    val editorWorkflowRepository: EditorWorkflowRepository get() = gateway.editorWorkflowRepository
    val formEditRepository: ThbFormEditRepository get() = gateway.formEditRepository
    val parserFunctionDocRepository: ParserFunctionDocRepository get() = gateway.parserFunctionDocRepository
    val parserFunctionDocStatus: StateFlow<ParserFunctionDocStatus> get() = gateway.parserFunctionDocRepository.status
    val authSessionState: StateFlow<AuthSessionState> get() = gateway.authSessionState
    val editorDefaults: StateFlow<EditorDefaultsSnapshot> get() = gateway.editorDefaults
    val fontScale: StateFlow<Float> = gateway.fontScale
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 1.0f)
    val localEditorPreferences: StateFlow<LocalEditorPreferences> = gateway.localEditorPreferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), LocalEditorPreferences())

    private val json = Json { ignoreUnknownKeys = true }

    private val _uiState = MutableStateFlow(restoreInitialState())
    val uiState: StateFlow<ArticleEditorUiState> = _uiState.asStateFlow()

    private val _effects = ThbEventChannel<ArticleEditorUiEffect>()
    val effects = _effects.events

    private val templateReportCache = HashMap<String, TemplateInspectionReport>()
    private var hasBoundInitialRequest = false
    private var submitNoticeSeq = 0
    private var lastCompletionBucketKey: String? = null
    private var lastPermissionLoadKey: String? = null
    private var lastRecentSummariesUser: String? = null

    private var loadSourceJob: Job? = null
    private var autoSaveJob: Job? = null
    private var previewJob: Job? = null
    private var serverCompareJob: Job? = null
    private var stashPrewarmJob: Job? = null
    private var completionJob: Job? = null
    private var formAssistJob: Job? = null
    private var templateMetaJob: Job? = null
    private var linkDiagJob: Job? = null
    private var localLintJob: Job? = null
    private var templateDiagJob: Job? = null
    private var localDiffJob: Job? = null

    init {
        viewModelScope.launch {
            val info = runCatching { gateway.getSiteInfo() }.getOrNull()
            if (info != null) {
                _uiState.update { it.copy(siteInfo = info) }
            }
        }
        viewModelScope.launch {
            runCatching {
                gateway.parserFunctionDocRepository.ensureLoaded()
                gateway.parserFunctionDocRepository.checkForUpdates(force = false)
            }
        }
        viewModelScope.launch {
            gateway.parserFunctionDocRepository.status.collect {
                val cur = _uiState.value.activeParserFunctionContext ?: return@collect
                val refreshedDoc = gateway.parserFunctionDocRepository.lookup(cur.normalizedName)
                if (refreshedDoc != cur.docEntry) {
                    _uiState.update { st ->
                        st.copy(
                            activeParserFunctionContext = st.activeParserFunctionContext?.copy(
                                docEntry = refreshedDoc
                            )
                        )
                    }
                }
            }
        }
    }

    fun downloadParserFunctionDocs() {
        viewModelScope.launch {
            val result = gateway.parserFunctionDocRepository.downloadLatest()
            if (result.isSuccess) {
                _effects.trySend(ArticleEditorUiEffect.ShowSnackbar("已更新解析函数文档"))
            }
        }
    }

    fun checkParserFunctionDocUpdates(force: Boolean = true) {
        viewModelScope.launch {
            gateway.parserFunctionDocRepository.checkForUpdates(force = force)
        }
    }

    fun clearParserFunctionDocCache() {
        viewModelScope.launch {
            gateway.parserFunctionDocRepository.clearCache()
            _effects.trySend(ArticleEditorUiEffect.ShowSnackbar("已清除解析函数文档缓存"))
        }
    }

    private fun restoreInitialState(): ArticleEditorUiState {
        val restoredReq = savedStateHandle.get<String>(KEY_REQUEST_JSON)?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching {
                val dto = json.decodeFromString<SavedEditRequestDto>(raw)
                ArticleEditRequest(
                    title = dto.title,
                    displayTitle = dto.displayTitle,
                    section = dto.section,
                    sectionTitle = dto.sectionTitle,
                    availableSections = dto.availableSections.map { s ->
                        WikiSection(
                            index = s.index,
                            level = s.level,
                            title = s.title,
                            number = s.number,
                            anchor = s.anchor,
                            htmlLevel = s.htmlLevel
                        )
                    },
                    isCreateNewPage = dto.isCreateNewPage,
                    initialTemplateContent = null,
                    initialSummary = dto.initialSummary
                )
            }.getOrNull()
        } ?: ArticleEditRequest(title = "")

        val savedTab = savedStateHandle.get<String>(KEY_ACTIVE_TAB)?.let { name ->
            runCatching { EditorViewMode.valueOf(name) }.getOrDefault(EditorViewMode.EDIT)
        } ?: EditorViewMode.EDIT

        val savedDiffMode = savedStateHandle.get<String>(KEY_DIFF_MODE)?.let { name ->
            runCatching { EditorDiffMode.valueOf(name) }.getOrDefault(EditorDiffMode.LOCAL_INSTANT)
        } ?: EditorDiffMode.LOCAL_INSTANT

        val defaults = gateway.editorDefaults.value
        val touchedMinor = savedStateHandle.get<Boolean>(KEY_USER_TOUCHED_MINOR) ?: false
        val touchedWatch = savedStateHandle.get<Boolean>(KEY_USER_TOUCHED_WATCH) ?: false

        return ArticleEditorUiState(
            activeRequest = restoredReq,
            activeTab = savedTab,
            editSummary = savedStateHandle.get<String>(KEY_EDIT_SUMMARY).orEmpty(),
            isMinorEdit = savedStateHandle.get<Boolean>(KEY_IS_MINOR) ?: defaults.minorDefault,
            userTouchedMinor = touchedMinor,
            watchThisPage = savedStateHandle.get<Boolean>(KEY_WATCH_THIS_PAGE) ?: defaults.watchDefault,
            userTouchedWatch = touchedWatch,
            diffMode = savedDiffMode,
            singleSectionPreviewOnly = savedStateHandle.get<Boolean>(KEY_SINGLE_SECTION_PREVIEW) ?: false
        )
    }

    fun bindRequest(request: ArticleEditRequest) {
        if (!hasBoundInitialRequest) {
            hasBoundInitialRequest = true
            val current = _uiState.value
            val effectiveReq = if (current.activeRequest.title.isNotBlank()) {
                current.activeRequest
            } else {
                request
            }
            persistRequest(effectiveReq)
            _uiState.update { it.copy(activeRequest = effectiveReq) }
            if (current.loadedSource == null) {
                loadSource()
            }
            return
        }

        val currentReq = _uiState.value.activeRequest
        if (currentReq.title != request.title ||
            currentReq.section != request.section ||
            currentReq.isCreateNewPage != request.isCreateNewPage
        ) {
            persistRequest(request)
            _uiState.update { it.copy(activeRequest = request) }
            loadSource()
        }
    }

    fun loadSource() {
        val req = _uiState.value.activeRequest
        if (req.title.isBlank()) return
        loadSourceJob?.cancel()
        loadSourceJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingSource = true,
                    loadError = null,
                    recoverableDraft = null,
                    submitErrorBanner = null,
                    activeSubmitNotice = null,
                    previewResult = null,
                    previewError = null,
                    singleSectionPreviewOnly = false,
                    previewCursorMatch = null,
                    previewScopeLabel = null,
                    serverCompareResult = null,
                    serverCompareSignature = null,
                    serverCompareError = null,
                    conflictPrecheck = null
                )
            }
            savedStateHandle[KEY_SINGLE_SECTION_PREVIEW] = false

            runCatching {
                gateway.loadEditableWikitext(
                    title = req.title,
                    section = if (req.isCreateNewPage) null else req.section,
                    sectionTitle = if (req.isCreateNewPage) null else req.sectionTitle
                )
            }.onSuccess { fetched ->
                val templateStarter = req.initialTemplateContent
                val initialText = if (fetched.isNewPage && !templateStarter.isNullOrEmpty()) {
                    templateStarter
                } else {
                    fetched.wikitext
                }
                val current = _uiState.value
                var updatedReq = current.activeRequest
                var nextSummary = current.editSummary
                var nextMinor = current.isMinorEdit
                var snackbarNote: String? = null

                if (fetched.isNewPage) {
                    nextMinor = false
                    if (nextSummary.isBlank()) {
                        nextSummary = req.initialSummary?.takeIf { it.isNotBlank() }
                            ?: CreatePagePolicy.DEFAULT_CREATE_SUMMARY
                    }
                } else if (updatedReq.isCreateNewPage) {
                    updatedReq = updatedReq.copy(
                        isCreateNewPage = false,
                        initialTemplateContent = null
                    )
                    persistRequest(updatedReq)
                    snackbarNote = "页面「${fetched.title}」已存在，已安全载入现存源码以便编辑"
                }

                savedStateHandle[KEY_EDIT_SUMMARY] = nextSummary
                savedStateHandle[KEY_IS_MINOR] = nextMinor

                val resolvedMode = EditorDocumentMode.resolve(fetched.title, fetched.contentModel)
                val initialLuaReport = if (resolvedMode == EditorDocumentMode.SCRIBUNTO_LUA && initialText.isNotBlank()) {
                    withContext(computeDispatcher) {
                        LuaModuleAnalyzer.analyze(fetched.title, initialText)
                    }
                } else null

                _uiState.update {
                    it.copy(
                        activeRequest = updatedReq,
                        documentMode = resolvedMode,
                        loadedSource = fetched,
                        originalWikitext = fetched.wikitext,
                        currentWikitext = initialText,
                        editSummary = nextSummary,
                        isMinorEdit = nextMinor,
                        isLoadingSource = false,
                        loadError = null,
                        luaAnalysisReport = initialLuaReport,
                        luaConsoleEntries = emptyList(),
                        luaUnitTestResults = emptyList()
                    )
                }
                if (resolvedMode == EditorDocumentMode.SCRIBUNTO_LUA) {
                    viewModelScope.launch {
                        val savedTests = gateway.scribuntoConsoleRepository?.loadTestCases(fetched.title).orEmpty()
                        _uiState.update { it.copy(luaUnitTests = savedTests) }
                    }
                }
                _effects.trySend(ArticleEditorUiEffect.SyncEditorText(initialText, undoable = false))
                if (snackbarNote != null) {
                    _effects.trySend(ArticleEditorUiEffect.ShowSnackbar(snackbarNote))
                }

                val savedDraft = runCatching {
                    gateway.loadDraft(fetched.title, fetched.section)
                        ?: gateway.loadDraft(updatedReq.title, updatedReq.section)
                }.getOrNull()
                if (savedDraft != null &&
                    savedDraft.wikitext != initialText &&
                    savedDraft.wikitext != fetched.wikitext
                ) {
                    _uiState.update { it.copy(recoverableDraft = savedDraft) }
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                val friendly = NetworkErrorFormatter.format(err, "词条源码")
                _uiState.update {
                    it.copy(
                        loadError = "${friendly.title}\n${friendly.reason}\n${friendly.hint}",
                        isLoadingSource = false
                    )
                }
            }
        }
    }

    fun syncPermissionsAndDefaults(
        authState: AuthSessionState,
        editorDefaults: EditorDefaultsSnapshot
    ) {
        val state = _uiState.value
        val src = state.loadedSource
        if (src != null) {
            if (src.isNewPage) {
                if (state.isMinorEdit) {
                    savedStateHandle[KEY_IS_MINOR] = false
                    _uiState.update { it.copy(isMinorEdit = false) }
                }
            } else if (!state.userTouchedMinor && state.isMinorEdit != editorDefaults.minorDefault) {
                savedStateHandle[KEY_IS_MINOR] = editorDefaults.minorDefault
                _uiState.update { it.copy(isMinorEdit = editorDefaults.minorDefault) }
            }

            val permKey = "${src.title}|${src.isNewPage}|${(authState as? AuthSessionState.LoggedIn)?.user?.userId}"
            if (lastPermissionLoadKey != permKey) {
                lastPermissionLoadKey = permKey
                viewModelScope.launch {
                    val perm = runCatching {
                        gateway.fetchPagePermissionState(title = src.title, isNewPage = src.isNewPage)
                    }.getOrNull()
                    val watchKey = WatchlistRepository.normalizeTitleKey(src.title)
                    val resolvedWatched = if (perm != null) {
                        gateway.recordLocalWatchState(perm.title, perm.isWatched)
                        perm.isWatched
                    } else {
                        gateway.watchedStates.value[watchKey] ?: if (!src.isNewPage) {
                            runCatching { gateway.fetchWatchStatus(src.title) }.getOrDefault(false)
                        } else {
                            false
                        }
                    }
                    _uiState.update { cur ->
                        val nextWatch = if (!cur.userTouchedWatch) {
                            if (src.isNewPage) editorDefaults.watchCreations
                            else resolvedWatched || editorDefaults.watchDefault
                        } else {
                            cur.watchThisPage
                        }
                        savedStateHandle[KEY_WATCH_THIS_PAGE] = nextWatch
                        cur.copy(
                            pagePermissionState = perm,
                            watchThisPage = nextWatch
                        )
                    }
                }
            }
        }

        val username = (authState as? AuthSessionState.LoggedIn)?.user?.username?.takeIf { it.isNotBlank() }
        if (lastRecentSummariesUser != username) {
            lastRecentSummariesUser = username
            if (username == null) {
                _uiState.update { it.copy(recentUserSummaries = emptyList()) }
            } else {
                viewModelScope.launch {
                    val summaries = runCatching {
                        gateway.fetchRecentUserSummaries(username)
                    }.getOrDefault(emptyList())
                    _uiState.update { it.copy(recentUserSummaries = summaries) }
                }
            }
        }
    }

    fun onUserTextChanged(updated: String) {
        val prev = _uiState.value
        val changed = prev.currentWikitext != updated
        if (changed || prev.submitErrorBanner != null) {
            _uiState.update {
                it.copy(
                    currentWikitext = updated,
                    submitErrorBanner = null
                )
            }
        }
        if (changed) {
            scheduleAutoSaveDraft()
            if (_uiState.value.activeTab == EditorViewMode.DIFF) {
                recomputeLocalDiff()
                if (_uiState.value.diffMode == EditorDiffMode.SERVER_PST) {
                    triggerServerCompare(force = false)
                }
            }
            schedulePrewarmIfNeeded()
        }
    }

    fun applyVisualJsonText(updatedJson: String) {
        val prev = _uiState.value
        if (prev.currentWikitext == updatedJson) return
        _uiState.update {
            it.copy(
                currentWikitext = updatedJson,
                submitErrorBanner = null
            )
        }
        _effects.trySend(ArticleEditorUiEffect.SyncEditorText(updatedJson, undoable = true))
        scheduleAutoSaveDraft()
        scheduleLocalLint(
            snapshot = updatedJson,
            loadedSource = prev.loadedSource,
            isLoadingSource = prev.isLoadingSource,
            siteInfo = prev.siteInfo,
            enableLocalLint = true
        )
    }

    fun formatJsonDocument(minify: Boolean = false, sortKeys: Boolean = false) {
        val state = _uiState.value
        if (state.documentMode != EditorDocumentMode.JSON) return
        val indentUnit = JsonDocumentEngine.detectIndentStyle(state.currentWikitext).unit
        val formatted = JsonDocumentEngine.format(
            source = state.currentWikitext,
            indentUnit = indentUnit,
            minify = minify,
            sortKeys = sortKeys
        )
        formatted.onSuccess { text ->
            if (text != state.currentWikitext) {
                applyVisualJsonText(text)
            }
            val msg = when {
                minify -> "已压缩"
                sortKeys -> "已按键排序"
                else -> "已格式化"
            }
            _effects.trySend(ArticleEditorUiEffect.ShowSnackbar(msg))
        }.onFailure { err ->
            _effects.trySend(ArticleEditorUiEffect.ShowSnackbar(err.message ?: "JSON 语法错误"))
        }
    }

    fun updateLocalEditorPreferences(transform: (LocalEditorPreferences) -> LocalEditorPreferences) {
        viewModelScope.launch {
            gateway.updateLocalEditorPreferences(transform)
        }
    }

    fun getCachedTemplateReport(templateName: String): TemplateInspectionReport? =
        templateReportCache[templateName]

    val savedCursorOffset: Int
        get() = savedStateHandle.get<Int>(KEY_CURSOR_OFFSET) ?: 0

    fun onCursorOrDocumentChanged(
        text: String,
        cursorOffset: Int,
        selectionEnd: Int,
        isSelected: Boolean,
        isComposingIme: Boolean,
        enableLocalLint: Boolean
    ) {
        savedStateHandle[KEY_CURSOR_OFFSET] = cursorOffset
        val state = _uiState.value
        val activeTab = state.activeTab
        val loaded = state.loadedSource != null && !state.isLoadingSource

        // Strict isolation: never run Wikitext link/template/parser-function scanners on Lua or JSON
        if (state.documentMode == EditorDocumentMode.SCRIBUNTO_LUA || state.documentMode == EditorDocumentMode.JSON) {
            completionJob?.cancel()
            templateMetaJob?.cancel()
            formAssistJob?.cancel()
            linkDiagJob?.cancel()
            templateDiagJob?.cancel()
            lastCompletionBucketKey = null
            _uiState.update {
                it.copy(
                    activeCursorContext = null,
                    activeTemplateCall = null,
                    activeTemplateSummary = null,
                    activeFormAssist = null,
                    activeParserFunctionContext = null,
                    completionItems = emptyList(),
                    isLoadingCompletions = false,
                    linkDiagnostics = null,
                    templateDiagnostics = null
                )
            }
            scheduleLocalLint(text, state.loadedSource, state.isLoadingSource, state.siteInfo, enableLocalLint)
            return
        }

        // 1. Cursor completion context
        val cursorCtx = if (activeTab != EditorViewMode.EDIT || !loaded || isSelected) {
            null
        } else {
            detectWikitextCursorContext(
                text = text,
                cursorIndex = cursorOffset,
                isComposingIme = isComposingIme
            )
        }
        val templateCall = if (activeTab != EditorViewMode.EDIT || !loaded || isComposingIme) {
            null
        } else {
            WikitextTemplateCallContextResolver.detectAtCursor(text, cursorOffset)
        }

        val tplSummary = templateCall?.let { call ->
            val report = templateReportCache[call.templateName]
            WikitextTemplateCallContextResolver.evaluateSemantics(
                context = call,
                report = report,
                isLoading = report == null
            )
        }

        val parserFnCtx = if (activeTab != EditorViewMode.EDIT || !loaded || isComposingIme) {
            null
        } else {
            WikitextParserFunctionCallContextResolver.resolve(
                text = text,
                cursorIndex = cursorOffset,
                isComposingIme = isComposingIme,
                knownFunctionLookup = { gateway.parserFunctionDocRepository.lookup(it) },
                siteInfoFunctionHooks = state.siteInfo.functionHooks
            )
        }

        _uiState.update {
            it.copy(
                activeCursorContext = cursorCtx,
                activeTemplateCall = templateCall,
                activeTemplateSummary = tplSummary,
                activeParserFunctionContext = parserFnCtx
            )
        }

        scheduleCompletions(cursorCtx, text, state.resolvedTitle)
        scheduleTemplateMeta(templateCall)
        scheduleFormAssist(activeTab, loaded, isComposingIme, text, state.resolvedTitle, templateCall, cursorOffset)
        scheduleLinkDiagnostics(text, state.loadedSource, state.isLoadingSource, state.siteInfo, state.resolvedTitle)
        scheduleLocalLint(text, state.loadedSource, state.isLoadingSource, state.siteInfo, enableLocalLint)
        scheduleTemplateDiagnostics(text, state.loadedSource, state.isLoadingSource, enableLocalLint)
    }

    private fun scheduleAutoSaveDraft() {
        val state = _uiState.value
        val src = state.loadedSource ?: return
        autoSaveJob?.cancel()
        if (state.currentWikitext == state.originalWikitext) {
            if (state.recoverableDraft == null) {
                viewModelScope.launch {
                    runCatching { gateway.deleteDraft(src.title, src.section) }
                    _uiState.update { it.copy(draftStatusLabel = null) }
                }
            }
            return
        }
        autoSaveJob = viewModelScope.launch {
            delay(800L)
            val cur = _uiState.value
            val activeSrc = cur.loadedSource ?: return@launch
            if (cur.currentWikitext == cur.originalWikitext) return@launch
            val now = System.currentTimeMillis()
            val draftRecord = EditorDraftRecord(
                title = activeSrc.title,
                section = activeSrc.section,
                sectionTitle = activeSrc.sectionTitle,
                wikitext = cur.currentWikitext,
                summary = cur.editSummary,
                minor = cur.isMinorEdit,
                baseTimestamp = activeSrc.baseTimestamp,
                savedAtMs = now
            )
            savedStateHandle[KEY_DRAFT_KEY] = draftRecord.draftKey
            runCatching {
                gateway.saveDraft(draftRecord)
            }.onSuccess {
                val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now))
                _uiState.update { it.copy(draftStatusLabel = "草稿已自动保存 $timeStr") }
            }
        }
    }

    private fun scheduleTemplateMeta(templateCall: ActiveTemplateCallContext?) {
        val tplName = templateCall?.templateName
        if (tplName.isNullOrBlank() || tplName in templateReportCache) {
            templateMetaJob?.cancel()
            return
        }
        templateMetaJob?.cancel()
        templateMetaJob = viewModelScope.launch {
            delay(280L)
            val fetched = try {
                gateway.fetchEditorTemplateAnalysis(tplName)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            if (fetched != null) {
                templateReportCache[tplName] = fetched
                val currentCall = _uiState.value.activeTemplateCall
                if (currentCall != null && currentCall.templateName == tplName) {
                    _uiState.update {
                        it.copy(
                            activeTemplateSummary = WikitextTemplateCallContextResolver.evaluateSemantics(
                                context = currentCall,
                                report = fetched,
                                isLoading = false
                            )
                        )
                    }
                }
            }
        }
    }

    private fun scheduleFormAssist(
        activeTab: EditorViewMode,
        loaded: Boolean,
        isComposingIme: Boolean,
        text: String,
        resolvedTitle: String,
        activeCall: ActiveTemplateCallContext?,
        cursorOffset: Int
    ) {
        formAssistJob?.cancel()
        if (activeTab != EditorViewMode.EDIT || !loaded || isComposingIme) {
            _uiState.update { it.copy(activeFormAssist = null) }
            return
        }
        formAssistJob = viewModelScope.launch {
            delay(180L)
            val assist = try {
                gateway.resolveActiveFormAssist(
                    wikitext = text,
                    pageTitle = resolvedTitle,
                    activeCall = activeCall,
                    cursorOffset = cursorOffset
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            _uiState.update { it.copy(activeFormAssist = assist) }
        }
    }

    private fun scheduleCompletions(
        ctx: WikitextCursorContext?,
        fullText: String,
        resolvedTitle: String
    ) {
        completionJob?.cancel()
        if (ctx == null) {
            lastCompletionBucketKey = null
            _uiState.update { it.copy(completionItems = emptyList(), isLoadingCompletions = false) }
            return
        }
        if ((ctx is WikitextCursorContext.WikiLink || ctx is WikitextCursorContext.FileLink) && ctx.query.isBlank()) {
            lastCompletionBucketKey = null
            _uiState.update { it.copy(completionItems = emptyList(), isLoadingCompletions = false) }
            return
        }
        val bucketKey = when (ctx) {
            is WikitextCursorContext.TemplateName -> "tpl"
            is WikitextCursorContext.ParserFunctionName -> "pfn"
            is WikitextCursorContext.TemplateParam -> "prm:${ctx.templateName}"
            is WikitextCursorContext.FileLink -> "file"
            is WikitextCursorContext.CategoryLink -> "cat"
            is WikitextCursorContext.WikiLink -> "link"
        }
        if (bucketKey != lastCompletionBucketKey) {
            lastCompletionBucketKey = bucketKey
            _uiState.update { it.copy(completionItems = emptyList()) }
        }
        val needsRemoteDebounce = !(ctx is WikitextCursorContext.TemplateName && ctx.query.isBlank()) &&
            ctx !is WikitextCursorContext.ParserFunctionName
        completionJob = viewModelScope.launch {
            if (needsRemoteDebounce) {
                _uiState.update { it.copy(isLoadingCompletions = true) }
                delay(260L)
            }
            val results = try {
                when (ctx) {
                    is WikitextCursorContext.ParserFunctionName -> {
                        val cachedEntries = gateway.parserFunctionDocRepository.searchCached(ctx.query, limit = 24)
                        if (cachedEntries.isNotEmpty()) {
                            cachedEntries.map { entry ->
                                EditorCompletionItem.ParserFunctionItem(
                                    name = entry.canonicalName,
                                    hasHashPrefix = entry.hasHashPrefix,
                                    summary = entry.summary,
                                    syntax = entry.syntax,
                                    docEntry = entry
                                )
                            }
                        } else {
                            val q = ctx.query.trim().lowercase()
                            val hooks = _uiState.value.siteInfo.functionHooks
                            val prefixMatches = hooks.filter { q.isEmpty() || it.lowercase().startsWith(q) }
                            val containsMatches = if (q.isEmpty()) emptyList() else {
                                hooks.filter { !it.lowercase().startsWith(q) && it.lowercase().contains(q) }
                            }
                            (prefixMatches + containsMatches)
                                .distinct()
                                .take(24)
                                .map { hook ->
                                    EditorCompletionItem.ParserFunctionItem(
                                        name = hook,
                                        hasHashPrefix = true
                                    )
                                }
                        }
                    }
                    is WikitextCursorContext.TemplateName -> {
                        gateway.searchTemplates(ctx.query)
                            .map { EditorCompletionItem.TemplateItem(it) }
                    }
                    is WikitextCursorContext.TemplateParam -> {
                        val formParams = gateway.suggestConditionalTemplateParams(
                            wikitext = fullText,
                            pageTitle = resolvedTitle,
                            templateName = ctx.templateName,
                            query = ctx.query,
                            existingParams = ctx.existingParams
                        )
                        val staticParams = gateway.suggestTemplateParams(
                            templateName = ctx.templateName,
                            query = ctx.query,
                            existingParams = ctx.existingParams
                        )
                        val merged = LinkedHashMap<String, TemplateParamInfo>()
                        formParams.forEach { merged.putIfAbsent(it.name, it) }
                        staticParams.forEach { merged.putIfAbsent(it.name, it) }
                        merged.values.map { EditorCompletionItem.TemplateParamItem(it) }
                    }
                    is WikitextCursorContext.FileLink -> {
                        gateway.searchWikiLinksAndFiles(ctx.query, filesOnly = true)
                            .map { EditorCompletionItem.LinkItem(it) }
                    }
                    is WikitextCursorContext.CategoryLink -> {
                        gateway.searchCategories(ctx.query)
                            .map { EditorCompletionItem.CategoryItem(it) }
                    }
                    is WikitextCursorContext.WikiLink -> {
                        gateway.searchWikiLinksAndFiles(ctx.query, filesOnly = false)
                            .map { EditorCompletionItem.LinkItem(it) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                emptyList()
            }
            _uiState.update { it.copy(completionItems = results, isLoadingCompletions = false) }
        }
    }

    private fun scheduleLinkDiagnostics(
        snapshot: String,
        loadedSource: LoadedEditableWikitext?,
        isLoadingSource: Boolean,
        siteInfo: WikitextSiteInfo,
        resolvedTitle: String
    ) {
        linkDiagJob?.cancel()
        if (loadedSource == null || isLoadingSource || snapshot.isBlank() || computeUtf8ByteLength(snapshot) > 150 * 1024) {
            _uiState.update { it.copy(linkDiagnostics = null) }
            return
        }
        linkDiagJob = viewModelScope.launch {
            delay(900L)
            val scanned = withContext(computeDispatcher) {
                WikitextLinkScanner.scan(
                    text = snapshot,
                    interwikiPrefixes = siteInfo.interwikiPrefixes,
                    pageTitle = resolvedTitle
                )
            }
            if (scanned.isEmpty()) {
                _uiState.update { it.copy(linkDiagnostics = null) }
                return@launch
            }
            val diagResult = gateway.checkLinksExistence(scanned.map { it.normalizedTitle })
            _uiState.update {
                it.copy(
                    linkDiagnostics = EditorLinkDiagnosticsState(
                        expectedText = snapshot,
                        scannedLinks = scanned,
                        missingTitles = diagResult.missingTitles
                    )
                )
            }
        }
    }

    private fun scheduleLocalLint(
        snapshot: String,
        loadedSource: LoadedEditableWikitext?,
        isLoadingSource: Boolean,
        siteInfo: WikitextSiteInfo,
        enableLocalLint: Boolean
    ) {
        localLintJob?.cancel()
        if (loadedSource == null || isLoadingSource || !enableLocalLint || snapshot.isBlank() || computeUtf8ByteLength(snapshot) > 150 * 1024) {
            _uiState.update { it.copy(localLintDiagnostics = null) }
            return
        }
        localLintJob = viewModelScope.launch {
            delay(280L)
            val state = _uiState.value
            if (state.documentMode == EditorDocumentMode.SCRIBUNTO_LUA) {
                val report = withContext(computeDispatcher) {
                    LuaModuleAnalyzer.analyze(state.resolvedTitle, snapshot)
                }
                val issues = report.diagnostics.map { d ->
                    WikitextLintIssue(
                        ruleId = d.ruleId,
                        severity = when (d.severity) {
                            LuaLintSeverity.ERROR -> WikitextLintSeverity.ERROR
                            LuaLintSeverity.WARNING -> WikitextLintSeverity.WARNING
                            LuaLintSeverity.INFO -> WikitextLintSeverity.INFO
                        },
                        startOffset = d.startOffset,
                        endOffset = d.endOffset,
                        briefMessage = d.message,
                        detailedMessage = d.detail.ifBlank { d.message }
                    )
                }
                _uiState.update {
                    it.copy(
                        luaAnalysisReport = report,
                        localLintDiagnostics = EditorLintDiagnosticsState(expectedText = snapshot, issues = issues)
                    )
                }
            } else if (state.documentMode == EditorDocumentMode.JSON) {
                val parsed = withContext(computeDispatcher) {
                    JsonDocumentEngine.parse(snapshot)
                }
                val issues = parsed.diagnostics.map { d ->
                    WikitextLintIssue(
                        ruleId = if (d.severity == JsonDiagnosticSeverity.ERROR) "json-syntax" else "json-duplicate-key",
                        severity = when (d.severity) {
                            JsonDiagnosticSeverity.ERROR -> WikitextLintSeverity.ERROR
                            JsonDiagnosticSeverity.WARNING -> WikitextLintSeverity.WARNING
                        },
                        startOffset = d.startOffset,
                        endOffset = d.endOffset,
                        briefMessage = d.message,
                        detailedMessage = "第 ${d.line} 行第 ${d.column} 列：${d.message}"
                    )
                }
                _uiState.update {
                    it.copy(localLintDiagnostics = EditorLintDiagnosticsState(expectedText = snapshot, issues = issues))
                }
            } else {
                val issues = withContext(computeDispatcher) {
                    WikitextLocalLinter.lintSyntax(snapshot, extensionTags = siteInfo.extensionTags)
                }
                _uiState.update {
                    it.copy(localLintDiagnostics = EditorLintDiagnosticsState(expectedText = snapshot, issues = issues))
                }
            }
        }
    }

    private fun scheduleTemplateDiagnostics(
        snapshot: String,
        loadedSource: LoadedEditableWikitext?,
        isLoadingSource: Boolean,
        enableLocalLint: Boolean
    ) {
        templateDiagJob?.cancel()
        if (loadedSource == null || isLoadingSource || !enableLocalLint || snapshot.isBlank() || computeUtf8ByteLength(snapshot) > 150 * 1024) {
            _uiState.update { it.copy(templateDiagnostics = null) }
            return
        }
        templateDiagJob = viewModelScope.launch {
            delay(620L)
            val distinctTemplates = withContext(computeDispatcher) {
                WikitextTemplateCallContextResolver.extractDistinctTemplateNames(snapshot, maxTemplates = 8)
            }
            if (distinctTemplates.isEmpty()) {
                _uiState.update { it.copy(templateDiagnostics = null) }
                return@launch
            }
            for (tplName in distinctTemplates) {
                if (tplName !in templateReportCache) {
                    val report = try {
                        gateway.fetchEditorTemplateAnalysis(tplName)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        null
                    }
                    if (report != null) {
                        templateReportCache[tplName] = report
                    }
                }
            }
            val reportsSnapshot = HashMap(templateReportCache)
            val issues = withContext(computeDispatcher) {
                WikitextLocalLinter.lintTemplates(snapshot, reportsSnapshot)
            }
            _uiState.update {
                it.copy(templateDiagnostics = EditorLintDiagnosticsState(expectedText = snapshot, issues = issues))
            }
        }
    }

    fun selectEditorMode(target: EditorViewMode, cursorOffset: Int) {
        val prev = _uiState.value.activeTab
        if (prev == target) return
        savedStateHandle[KEY_ACTIVE_TAB] = target.name
        _uiState.update { it.copy(activeTab = target) }
        val state = _uiState.value
        if (target == EditorViewMode.PREVIEW && state.loadedSource != null) {
            when (state.documentMode) {
                EditorDocumentMode.SCRIBUNTO_LUA -> {
                    // Refresh AST report immediately when switching to Lua Debug Console
                    viewModelScope.launch {
                        val report = withContext(computeDispatcher) {
                            LuaModuleAnalyzer.analyze(state.resolvedTitle, state.currentWikitext)
                        }
                        _uiState.update { it.copy(luaAnalysisReport = report) }
                    }
                }
                EditorDocumentMode.JSON -> {
                    // Visual JSON editor parses `currentWikitext` locally with zero network overhead
                }
                EditorDocumentMode.WIKITEXT -> {
                    _uiState.update { it.copy(previewScrollToken = it.previewScrollToken + 1) }
                    triggerPreview(cursorOffset = cursorOffset, force = false)
                }
            }
        } else if (target == EditorViewMode.DIFF && state.loadedSource != null) {
            recomputeLocalDiff()
            val src = state.loadedSource
            if (!src.isNewPage && src.revId > 0L) {
                viewModelScope.launch {
                    gateway.checkRemoteRevisionConflict(src.title, src.revId)?.let { res ->
                        _uiState.update { it.copy(conflictPrecheck = res) }
                    }
                }
            }
            if (state.diffMode == EditorDiffMode.SERVER_PST) {
                triggerServerCompare(force = false)
            }
            schedulePrewarmIfNeeded()
        }
    }

    fun triggerPreview(
        cursorOffset: Int,
        force: Boolean = false,
        overrideSingleSection: Boolean? = null
    ) {
        val state = _uiState.value
        if (state.isLoadingPreview && !force) return
        val targetTitle = state.resolvedTitle
        val useSingleSection = state.activeRequest.isFullPage &&
            (overrideSingleSection ?: state.singleSectionPreviewOnly)
        if (overrideSingleSection != null) {
            savedStateHandle[KEY_SINGLE_SECTION_PREVIEW] = overrideSingleSection
        }

        val (snapshot, cursorMatch, scopeLabel) = if (useSingleSection) {
            val slice = extractCursorSectionSlice(state.currentWikitext, cursorOffset)
            Triple(slice.wikitext, slice.match, slice.scopeLabel)
        } else {
            Triple(
                state.currentWikitext,
                resolveCursorSectionHeading(state.currentWikitext, cursorOffset),
                null
            )
        }

        _uiState.update {
            it.copy(
                singleSectionPreviewOnly = overrideSingleSection ?: it.singleSectionPreviewOnly,
                previewCursorMatch = cursorMatch,
                previewScopeLabel = scopeLabel
            )
        }

        if (!force) {
            gateway.getCachedPreview(
                title = targetTitle,
                section = state.activeRequest.section,
                wikitext = snapshot,
                singleSectionOnly = useSingleSection
            )?.let { cached ->
                _uiState.update {
                    it.copy(
                        previewResult = cached,
                        previewError = null,
                        isLoadingPreview = false
                    )
                }
                return
            }
        }

        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPreview = true, previewError = null) }
            runCatching {
                gateway.previewWikitext(
                    title = targetTitle,
                    wikitext = snapshot,
                    section = state.activeRequest.section,
                    singleSectionOnly = useSingleSection,
                    forceRefresh = force
                )
            }.onSuccess { parsed ->
                _uiState.update { it.copy(previewResult = parsed, isLoadingPreview = false) }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update {
                    it.copy(
                        previewError = NetworkErrorFormatter.format(err, "实时预览").toCompactMessage(),
                        isLoadingPreview = false
                    )
                }
            }
        }
    }

    fun selectDiffMode(nextMode: EditorDiffMode) {
        savedStateHandle[KEY_DIFF_MODE] = nextMode.name
        _uiState.update { it.copy(diffMode = nextMode) }
        if (nextMode == EditorDiffMode.SERVER_PST) {
            triggerServerCompare(force = false)
        }
    }

    fun triggerServerCompare(force: Boolean = false) {
        val state = _uiState.value
        val src = state.loadedSource ?: return
        if (state.isLoadingServerCompare && !force) return
        val signature = computePreviewContentHash("${src.title}|${src.revId}|${src.section}|${state.currentWikitext}")
        if (!force && signature == state.serverCompareSignature && state.serverCompareResult != null) return
        val snapshotText = state.currentWikitext
        val origText = state.originalWikitext
        serverCompareJob?.cancel()
        serverCompareJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingServerCompare = true, serverCompareError = null) }
            runCatching {
                gateway.compareWithServerPst(
                    title = src.title,
                    originalText = origText,
                    currentText = snapshotText,
                    fromRevId = src.revId,
                    section = src.section,
                    isNewPage = src.isNewPage
                )
            }.onSuccess { res ->
                _uiState.update {
                    it.copy(
                        serverCompareResult = res,
                        serverCompareSignature = signature,
                        isLoadingServerCompare = false
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update {
                    it.copy(
                        serverCompareError = NetworkErrorFormatter.format(err, "服务端 PST 差异对比").toCompactMessage(),
                        isLoadingServerCompare = false
                    )
                }
            }
        }
    }

    fun recomputeLocalDiff() {
        val state = _uiState.value
        localDiffJob?.cancel()
        if (state.originalWikitext == state.currentWikitext) {
            _uiState.update { it.copy(localDiffResult = WikitextDiffResult(emptyList(), 0, 0)) }
            return
        }
        val orig = state.originalWikitext
        val cur = state.currentWikitext
        localDiffJob = viewModelScope.launch {
            val computed = withContext(computeDispatcher) {
                WikitextLineDiff.compute(orig, cur, contextLines = 2)
            }
            _uiState.update { it.copy(localDiffResult = computed) }
        }
    }

    fun revertHunk(hunkIdx: Int) {
        val state = _uiState.value
        val reverted = revertDiffHunk(
            originalText = state.originalWikitext,
            currentText = state.currentWikitext,
            hunkIndex = hunkIdx,
            contextLines = 2
        )
        if (reverted != state.currentWikitext) {
            _uiState.update {
                it.copy(
                    currentWikitext = reverted,
                    serverCompareSignature = null
                )
            }
            _effects.trySend(ArticleEditorUiEffect.SyncEditorText(reverted, undoable = true))
            _effects.trySend(ArticleEditorUiEffect.ShowSnackbar("已撤销第 ${hunkIdx + 1} 处改动（可在编辑区撤销恢复）"))
            recomputeLocalDiff()
            scheduleAutoSaveDraft()
        }
    }

    fun schedulePrewarmIfNeeded(isSummaryDialogOpen: Boolean = false) {
        val state = _uiState.value
        val src = state.loadedSource ?: return
        if (state.activeTab != EditorViewMode.DIFF && !isSummaryDialogOpen) return
        if (state.currentWikitext == state.originalWikitext && !src.isNewPage) return
        stashPrewarmJob?.cancel()
        stashPrewarmJob = viewModelScope.launch {
            delay(700L)
            val latest = _uiState.value
            val latestSrc = latest.loadedSource ?: return@launch
            runCatching {
                gateway.prewarmStashEditSilent(
                    title = latestSrc.title,
                    text = latest.currentWikitext,
                    summary = latest.editSummary,
                    baseRevId = latestSrc.revId,
                    section = latestSrc.section
                )
            }
        }
    }

    // --- Drafts & Summary / Flags ---

    fun updateSummary(summary: String) {
        savedStateHandle[KEY_EDIT_SUMMARY] = summary
        _uiState.update { it.copy(editSummary = summary) }
        scheduleAutoSaveDraft()
    }

    fun toggleMinorEdit() {
        val next = !_uiState.value.isMinorEdit
        savedStateHandle[KEY_USER_TOUCHED_MINOR] = true
        savedStateHandle[KEY_IS_MINOR] = next
        _uiState.update { it.copy(userTouchedMinor = true, isMinorEdit = next) }
        scheduleAutoSaveDraft()
    }

    fun toggleWatchThisPage() {
        val next = !_uiState.value.watchThisPage
        savedStateHandle[KEY_USER_TOUCHED_WATCH] = true
        savedStateHandle[KEY_WATCH_THIS_PAGE] = next
        _uiState.update { it.copy(userTouchedWatch = true, watchThisPage = next) }
    }

    fun applySummaryOptions(cleanedSummary: String, draftMinor: Boolean, draftWatch: Boolean, publishNow: Boolean) {
        val prev = _uiState.value
        val touchedMinor = prev.userTouchedMinor || (draftMinor != prev.isMinorEdit)
        val touchedWatch = prev.userTouchedWatch || (draftWatch != prev.watchThisPage)
        savedStateHandle[KEY_EDIT_SUMMARY] = cleanedSummary
        savedStateHandle[KEY_IS_MINOR] = draftMinor
        savedStateHandle[KEY_USER_TOUCHED_MINOR] = touchedMinor
        savedStateHandle[KEY_WATCH_THIS_PAGE] = draftWatch
        savedStateHandle[KEY_USER_TOUCHED_WATCH] = touchedWatch
        _uiState.update {
            it.copy(
                editSummary = cleanedSummary,
                isMinorEdit = draftMinor,
                userTouchedMinor = touchedMinor,
                watchThisPage = draftWatch,
                userTouchedWatch = touchedWatch
            )
        }
        scheduleAutoSaveDraft()
        if (publishNow) {
            performSubmit(
                captchaAnswer = null,
                overrideSummary = cleanedSummary,
                overrideMinor = draftMinor,
                overrideWatch = draftWatch
            )
        }
    }

    fun restoreRecoverableDraft() {
        val draft = _uiState.value.recoverableDraft ?: return
        savedStateHandle[KEY_EDIT_SUMMARY] = draft.summary
        savedStateHandle[KEY_IS_MINOR] = draft.minor
        savedStateHandle[KEY_USER_TOUCHED_MINOR] = true
        _uiState.update {
            it.copy(
                currentWikitext = draft.wikitext,
                editSummary = draft.summary,
                userTouchedMinor = true,
                isMinorEdit = draft.minor,
                recoverableDraft = null,
                draftStatusLabel = "已恢复本地草稿"
            )
        }
        _effects.trySend(ArticleEditorUiEffect.SyncEditorText(draft.wikitext, undoable = false))
    }

    fun ignoreRecoverableDraft() {
        val draft = _uiState.value.recoverableDraft ?: return
        _uiState.update { it.copy(recoverableDraft = null) }
        viewModelScope.launch {
            runCatching { gateway.deleteDraft(draft.title, draft.section) }
        }
    }

    fun saveDraftManually(showFeedback: Boolean = true, onSaved: (() -> Unit)? = null) {
        val state = _uiState.value
        val src = state.loadedSource
        val titleToSave = src?.title ?: state.activeRequest.title
        val sectionToSave = src?.section ?: state.activeRequest.section
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            runCatching {
                gateway.saveDraft(
                    EditorDraftRecord(
                        title = titleToSave,
                        section = sectionToSave,
                        sectionTitle = state.activeRequest.sectionTitle,
                        wikitext = state.currentWikitext,
                        summary = state.editSummary,
                        minor = state.isMinorEdit,
                        baseTimestamp = src?.baseTimestamp,
                        savedAtMs = now
                    )
                )
            }.onSuccess {
                val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now))
                _uiState.update { it.copy(draftStatusLabel = "草稿已保存 $timeStr") }
                if (showFeedback) {
                    _effects.trySend(ArticleEditorUiEffect.ShowSnackbar("草稿已保存至本地"))
                }
                onSaved?.invoke()
            }
        }
    }

    fun discardAndExit() {
        val state = _uiState.value
        val src = state.loadedSource
        viewModelScope.launch {
            runCatching {
                gateway.deleteDraft(
                    src?.title ?: state.activeRequest.title,
                    src?.section ?: state.activeRequest.section
                )
            }
            _effects.trySend(ArticleEditorUiEffect.CloseEditor)
        }
    }

    fun requestExit(useEditWarning: Boolean) {
        val state = _uiState.value
        if (state.isSubmitting) return
        if (state.hasUnsavedChanges && useEditWarning) {
            _effects.trySend(ArticleEditorUiEffect.ShowDiscardDialog)
        } else {
            _effects.trySend(ArticleEditorUiEffect.CloseEditor)
        }
    }

    // --- Scope / Request Switching ---

    fun switchEditScope(sectionIndex: String?, sectionTitle: String?) {
        val state = _uiState.value
        if (state.hasUnsavedChanges) {
            saveDraftManually(showFeedback = false)
        }
        val nextReq = state.activeRequest.copy(section = sectionIndex, sectionTitle = sectionTitle)
        persistRequest(nextReq)
        _uiState.update { it.copy(activeRequest = nextReq) }
        loadSource()
    }

    fun launchCreateNewRequest(newReq: ArticleEditRequest) {
        val state = _uiState.value
        if (state.hasUnsavedChanges) {
            saveDraftManually(showFeedback = false)
        }
        val nextSummary = newReq.initialSummary.orEmpty()
        savedStateHandle[KEY_EDIT_SUMMARY] = nextSummary
        persistRequest(newReq)
        _uiState.update { it.copy(activeRequest = newReq, editSummary = nextSummary) }
        loadSource()
    }

    fun resolveConflictAndReloadLatest() {
        val state = _uiState.value
        val nextReq = if (state.activeRequest.isCreateNewPage) {
            state.activeRequest.copy(isCreateNewPage = false, initialTemplateContent = null).also(::persistRequest)
        } else {
            state.activeRequest
        }
        _uiState.update {
            it.copy(
                activeRequest = nextReq,
                activeSubmitNotice = null,
                conflictPrecheck = null
            )
        }
        loadSource()
        _effects.trySend(ArticleEditorUiEffect.ShowSnackbar("已复制原稿并重新载入最新服务端版本"))
    }

    // --- EditTools & Image Upload ---

    fun loadEditTools(forceRefresh: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingEditTools = true) }
            val snap = runCatching {
                gateway.fetchEditTools(forceRefresh = forceRefresh)
            }.getOrDefault(EditorWorkflowParsers.DEFAULT_EDIT_TOOLS_SNAPSHOT)
            _uiState.update { it.copy(editToolsSnapshot = snap, isRefreshingEditTools = false) }
        }
    }

    fun clearUploadOutcome() {
        _uiState.update { it.copy(uploadOutcome = null) }
    }

    fun uploadImage(
        filename: String,
        comment: String,
        descText: String,
        mimeType: String,
        bytes: ByteArray,
        ignoreWarnings: Boolean
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isUploadingImage = true, uploadOutcome = null) }
            val result = gateway.uploadImage(
                filename = filename,
                comment = comment,
                descriptionText = descText,
                mimeType = mimeType,
                fileBytes = bytes,
                ignoreWarnings = ignoreWarnings
            )
            when (result) {
                is EditorUploadOutcome.Success -> {
                    val wikilink = "[[文件:${result.canonicalFilename}|thumb]]"
                    _uiState.update { it.copy(isUploadingImage = false, uploadOutcome = null) }
                    _effects.trySend(ArticleEditorUiEffect.ImageUploadedInsert(wikilink))
                }
                else -> {
                    _uiState.update { it.copy(isUploadingImage = false, uploadOutcome = result) }
                }
            }
        }
    }

    // --- Publish & Submit State Machine ---

    fun dismissSubmitNotice() {
        _uiState.update { it.copy(activeSubmitNotice = null) }
    }

    fun dismissSubmitErrorBanner() {
        _uiState.update { it.copy(submitErrorBanner = null) }
    }

    fun updateCaptchaInput(input: String) {
        _uiState.update { it.copy(captchaInput = input) }
    }

    fun dismissPendingCaptcha() {
        _uiState.update { it.copy(pendingCaptcha = null) }
    }

    fun clearConflictPrecheck() {
        _uiState.update { it.copy(conflictPrecheck = null) }
    }

    fun requestPublish(forceEditSummary: Boolean) {
        val state = _uiState.value
        val src = state.loadedSource ?: return
        if (state.isSubmitting) return

        val currentUser = (gateway.authSessionState.value as? AuthSessionState.LoggedIn)?.user
        val decision = EditSubmissionPolicy.evaluate(
            title = state.resolvedTitle,
            user = currentUser,
            section = state.activeRequest.section
        )
        if (decision is EditSubmissionDecision.WebOnlyRestricted) {
            if (state.hasUnsavedChanges) {
                saveDraftManually(showFeedback = false)
            }
            _effects.trySend(ArticleEditorUiEffect.ShowWebEditGuideDialog)
            return
        }
        if (state.currentWikitext == state.originalWikitext && !src.isNewPage) {
            _effects.trySend(ArticleEditorUiEffect.ShowSnackbar("当前未检测到内容改动"))
            return
        }
        if (forceEditSummary && state.editSummary.isBlank()) {
            _effects.trySend(ArticleEditorUiEffect.ShowSummaryDialogForPublish)
            return
        }

        viewModelScope.launch {
            if (!src.isNewPage && src.revId > 0L) {
                val check = runCatching {
                    gateway.checkRemoteRevisionConflict(src.title, src.revId)
                }.getOrNull()
                if (check != null) {
                    _uiState.update { it.copy(conflictPrecheck = check) }
                    if (check.hasConflict) {
                        submitNoticeSeq += 1
                        val editorInfo = buildString {
                            append("远端词条已被其他编者更新至修订 #${check.latestRevId}")
                            if (check.latestEditor.isNotBlank()) append("（编者：${check.latestEditor}）")
                            if (check.latestComment.isNotBlank()) append("\n最新摘要：${check.latestComment}")
                            append("\n为避免覆盖他人修改，请先复制本地源码并重载最新版本。")
                        }
                        _uiState.update {
                            it.copy(
                                activeSubmitNotice = EditorSubmitNotice.EditConflict(
                                    id = "precheck_conflict_$submitNoticeSeq",
                                    message = editorInfo
                                )
                            )
                        }
                        saveDraftManually(showFeedback = false)
                        return@launch
                    }
                }
            }

            val riskCheck = runCatching {
                gateway.runPreSubmitRiskCheck(
                    title = src.title,
                    originalWikitext = state.originalWikitext,
                    currentWikitext = state.currentWikitext,
                    isNewPage = src.isNewPage
                )
            }.getOrNull()
            if (riskCheck != null && riskCheck.spamBlockedUrls.isNotEmpty()) {
                submitNoticeSeq += 1
                _uiState.update {
                    it.copy(
                        activeSubmitNotice = EditorSubmitNotice.SpamBlacklist(
                            id = "precheck_spam_$submitNoticeSeq",
                            outcome = EditSubmitOutcome.BlockedBySpamBlacklist(
                                matchedEntries = riskCheck.spamBlockedUrls,
                                message = "新增外部链接命中站点反垃圾黑名单：${riskCheck.spamBlockedUrls.joinToString("、")}\n请移除或替换上述链接后再发布。"
                            )
                        )
                    )
                }
                saveDraftManually(showFeedback = false)
                return@launch
            }
            if (riskCheck != null && !riskCheck.titleBlockedReason.isNullOrBlank()) {
                submitNoticeSeq += 1
                _uiState.update {
                    it.copy(
                        activeSubmitNotice = EditorSubmitNotice.TitleBlacklist(
                            id = "precheck_title_$submitNoticeSeq",
                            reason = riskCheck.titleBlockedReason,
                            matchedRule = riskCheck.titleBlockedRule
                        )
                    )
                }
                saveDraftManually(showFeedback = false)
                return@launch
            }

            performSubmit(captchaAnswer = null)
        }
    }

    fun performSubmit(
        captchaAnswer: EditorCaptchaAnswer? = null,
        overrideSummary: String? = null,
        overrideMinor: Boolean? = null,
        overrideWatch: Boolean? = null
    ) {
        val state = _uiState.value
        val src = state.loadedSource ?: return
        if (state.isSubmitting) return
        if (state.currentWikitext == state.originalWikitext && !src.isNewPage) {
            _effects.trySend(ArticleEditorUiEffect.ShowSnackbar("当前未检测到内容改动"))
            return
        }
        val isCreatingNew = src.isNewPage
        val effectiveSummaryInput = overrideSummary ?: state.editSummary
        val effectiveMinor = if (isCreatingNew) false else (overrideMinor ?: state.isMinorEdit)
        val effectiveWatch = overrideWatch ?: state.watchThisPage

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, submitErrorBanner = null) }
            val defaultSummary = effectiveSummaryInput.trim().ifBlank {
                when {
                    isCreatingNew -> state.activeRequest.initialSummary?.takeIf { it.isNotBlank() }
                        ?: CreatePagePolicy.DEFAULT_CREATE_SUMMARY
                    state.activeRequest.isFullPage -> "通过 THBWiki Android 客户端编辑"
                    else -> "/* ${state.activeRequest.sectionTitle.orEmpty()} */ 通过 THBWiki Android 客户端编辑"
                }
            }
            val outcome = gateway.submitEdit(
                title = src.title,
                text = state.currentWikitext,
                summary = defaultSummary,
                minor = effectiveMinor,
                watchlist = if (effectiveWatch) "watch" else "unwatch",
                section = if (isCreatingNew) null else src.section,
                baseTimestamp = if (isCreatingNew) null else src.baseTimestamp,
                startTimestamp = src.startTimestamp,
                captchaAnswer = captchaAnswer,
                createOnly = isCreatingNew
            )
            _uiState.update { it.copy(isSubmitting = false) }
            when (outcome) {
                is EditSubmitOutcome.Success -> {
                    gateway.recordLocalWatchState(outcome.title, effectiveWatch)
                    _uiState.update {
                        it.copy(
                            pendingCaptcha = null,
                            captchaInput = "",
                            activeSubmitNotice = null
                        )
                    }
                    val toastMsg = when {
                        outcome.noChange -> "内容无实质变动"
                        isCreatingNew -> "页面已创建并发布至 THBWiki"
                        else -> "已发布至 THBWiki"
                    }
                    _effects.trySend(ArticleEditorUiEffect.ShowToast(toastMsg))
                    _effects.trySend(ArticleEditorUiEffect.Published(outcome.title, outcome.noChange))
                }

                is EditSubmitOutcome.CaptchaRequired -> {
                    _uiState.update {
                        it.copy(captchaInput = "", pendingCaptcha = outcome.challenge)
                    }
                }

                is EditSubmitOutcome.EditConflict -> {
                    submitNoticeSeq += 1
                    _uiState.update {
                        it.copy(
                            activeSubmitNotice = EditorSubmitNotice.EditConflict(
                                id = "conflict_$submitNoticeSeq",
                                message = outcome.message
                            )
                        )
                    }
                    saveDraftManually(showFeedback = false)
                }

                is EditSubmitOutcome.ArticleAlreadyExists -> {
                    submitNoticeSeq += 1
                    _uiState.update {
                        it.copy(
                            activeSubmitNotice = EditorSubmitNotice.ArticleExists(
                                id = "exists_$submitNoticeSeq",
                                title = outcome.title.ifBlank { src.title },
                                message = outcome.message
                            )
                        )
                    }
                    saveDraftManually(showFeedback = false)
                }

                is EditSubmitOutcome.BlockedByAbuseFilter -> {
                    submitNoticeSeq += 1
                    _uiState.update {
                        it.copy(
                            activeSubmitNotice = EditorSubmitNotice.AbuseFilter(
                                id = "af_$submitNoticeSeq",
                                outcome = outcome
                            )
                        )
                    }
                    saveDraftManually(showFeedback = false)
                }

                is EditSubmitOutcome.BlockedBySpamBlacklist -> {
                    submitNoticeSeq += 1
                    _uiState.update {
                        it.copy(
                            activeSubmitNotice = EditorSubmitNotice.SpamBlacklist(
                                id = "spam_$submitNoticeSeq",
                                outcome = outcome
                            )
                        )
                    }
                    saveDraftManually(showFeedback = false)
                }

                is EditSubmitOutcome.SessionExpired -> {
                    _uiState.update { it.copy(submitErrorBanner = outcome.message) }
                    saveDraftManually(showFeedback = false)
                    _effects.trySend(ArticleEditorUiEffect.ShowReloginSheet)
                }

                is EditSubmitOutcome.RestrictedToWebEditor -> {
                    saveDraftManually(showFeedback = false)
                    _effects.trySend(ArticleEditorUiEffect.ShowWebEditGuideDialog)
                }

                is EditSubmitOutcome.Failure -> {
                    _uiState.update { it.copy(submitErrorBanner = outcome.message) }
                    saveDraftManually(showFeedback = false)
                }
            }
        }
    }

    private fun persistRequest(request: ArticleEditRequest) {
        val dto = SavedEditRequestDto(
            title = request.title,
            displayTitle = request.displayTitle,
            section = request.section,
            sectionTitle = request.sectionTitle,
            availableSections = request.availableSections.map { sec ->
                SavedEditorSectionDto(
                    index = sec.index,
                    level = sec.level,
                    title = sec.title,
                    number = sec.number,
                    anchor = sec.anchor,
                    htmlLevel = sec.htmlLevel
                )
            },
            isCreateNewPage = request.isCreateNewPage,
            initialSummary = request.initialSummary
        )
        savedStateHandle[KEY_DRAFT_KEY] = EditorDraftRecord.buildDraftKey(request.title, request.section)
        savedStateHandle[KEY_REQUEST_JSON] = json.encodeToString(dto)
    }

    // ── Scribunto Lua Debug Console & Unit Tests ──────────────────────────────

    fun runLuaConsole(question: String, autoRenderWiki: Boolean = false) {
        val repo = gateway.scribuntoConsoleRepository ?: return
        val state = _uiState.value
        val trimmed = question.trim()
        if (trimmed.isEmpty() || state.isRunningLuaConsole) return
        _uiState.update { it.copy(isRunningLuaConsole = true) }
        viewModelScope.launch {
            runCatching {
                repo.evaluate(
                    title = state.resolvedTitle,
                    content = state.currentWikitext,
                    question = trimmed
                )
            }.onSuccess { resp ->
                val entry = ScribuntoConsoleEntry(
                    id = System.nanoTime(),
                    question = trimmed,
                    response = resp
                )
                _uiState.update { cur ->
                    val nextEntries = (listOf(entry) + cur.luaConsoleEntries).take(40)
                    val keepIds = nextEntries.mapTo(HashSet()) { it.id }
                    cur.copy(
                        isRunningLuaConsole = false,
                        luaConsoleEntries = nextEntries,
                        luaConsoleWikiRenders = cur.luaConsoleWikiRenders.filterKeys { it in keepIds },
                        luaConsoleSessionSize = resp.sessionSize,
                        luaConsoleSessionMaxSize = resp.sessionMaxSize
                    )
                }
                if (autoRenderWiki && !resp.isError &&
                    (resp.returnValue.isNotBlank() || resp.printOutput.isNotBlank())
                ) {
                    renderLuaConsoleEntryAsWiki(entryId = entry.id, forceRefresh = false)
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                val friendly = NetworkErrorFormatter.format(err, "调试台")
                val entry = ScribuntoConsoleEntry(
                    id = System.nanoTime(),
                    question = trimmed,
                    response = cc.thbwiki.reader.data.lua.console.ScribuntoConsoleResponse(
                        isError = true,
                        errorMessage = "${friendly.title}：${friendly.reason}"
                    )
                )
                _uiState.update { cur ->
                    cur.copy(
                        isRunningLuaConsole = false,
                        luaConsoleEntries = (listOf(entry) + cur.luaConsoleEntries).take(40)
                    )
                }
            }
        }
    }

    fun renderLuaConsoleEntryAsWiki(entryId: Long, forceRefresh: Boolean = false) {
        val state = _uiState.value
        val entry = state.luaConsoleEntries.firstOrNull { it.id == entryId } ?: return
        val existing = state.luaConsoleWikiRenders[entryId]
        if (!forceRefresh && existing != null && existing.result != null) {
            _uiState.update { cur ->
                val current = cur.luaConsoleWikiRenders[entryId] ?: return@update cur
                cur.copy(
                    luaConsoleWikiRenders = cur.luaConsoleWikiRenders +
                        (entryId to current.copy(showRendered = !current.showRendered))
                )
            }
            return
        }
        val rawWikitext = entry.response.returnValue.ifBlank { entry.response.printOutput }
        if (rawWikitext.isBlank()) {
            _effects.trySend(ArticleEditorUiEffect.ShowSnackbar("无内容可渲染"))
            return
        }
        _uiState.update { cur ->
            cur.copy(
                luaConsoleWikiRenders = cur.luaConsoleWikiRenders + (
                    entryId to LuaConsoleWikiRenderState(
                        isLoading = true,
                        result = existing?.result,
                        errorMessage = null,
                        showRendered = true
                    )
                )
            )
        }
        viewModelScope.launch {
            runCatching {
                val parseContextTitle = if (state.documentMode == EditorDocumentMode.SCRIBUNTO_LUA) {
                    "沙盒"
                } else {
                    state.resolvedTitle.ifBlank { "沙盒" }
                }
                gateway.previewWikitext(
                    title = parseContextTitle,
                    wikitext = rawWikitext,
                    section = null,
                    singleSectionOnly = false,
                    forceRefresh = forceRefresh
                )
            }.onSuccess { parsed ->
                _uiState.update { cur ->
                    cur.copy(
                        luaConsoleWikiRenders = cur.luaConsoleWikiRenders + (
                            entryId to LuaConsoleWikiRenderState(
                                isLoading = false,
                                result = parsed,
                                errorMessage = null,
                                showRendered = true
                            )
                        )
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                val friendly = NetworkErrorFormatter.format(err, "Wiki 渲染")
                _uiState.update { cur ->
                    cur.copy(
                        luaConsoleWikiRenders = cur.luaConsoleWikiRenders + (
                            entryId to LuaConsoleWikiRenderState(
                                isLoading = false,
                                result = null,
                                errorMessage = "${friendly.title}：${friendly.reason}",
                                showRendered = true
                            )
                        )
                    )
                }
            }
        }
    }

    fun clearLuaConsoleSession() {
        val repo = gateway.scribuntoConsoleRepository ?: return
        val state = _uiState.value
        viewModelScope.launch {
            repo.clearSession(state.resolvedTitle, state.currentWikitext)
            _uiState.update {
                it.copy(
                    luaConsoleEntries = emptyList(),
                    luaConsoleWikiRenders = emptyMap(),
                    luaConsoleSessionSize = 0
                )
            }
        }
    }

    fun saveLuaUnitTest(testCase: LuaUnitTestCase) {
        val repo = gateway.scribuntoConsoleRepository
        val state = _uiState.value
        val updated = state.luaUnitTests.filterNot { it.id == testCase.id } + testCase
        _uiState.update { it.copy(luaUnitTests = updated) }
        if (repo != null) {
            viewModelScope.launch {
                repo.saveTestCases(state.resolvedTitle, updated)
            }
        }
    }

    fun deleteLuaUnitTest(testId: String) {
        val repo = gateway.scribuntoConsoleRepository
        val state = _uiState.value
        val updated = state.luaUnitTests.filterNot { it.id == testId }
        val updatedResults = state.luaUnitTestResults.filterNot { it.testId == testId }
        _uiState.update { it.copy(luaUnitTests = updated, luaUnitTestResults = updatedResults) }
        if (repo != null) {
            viewModelScope.launch {
                repo.saveTestCases(state.resolvedTitle, updated)
            }
        }
    }

    fun runAllLuaUnitTests() {
        val repo = gateway.scribuntoConsoleRepository ?: return
        val state = _uiState.value
        if (state.luaUnitTests.isEmpty() || state.isRunningLuaTests) return
        _uiState.update { it.copy(isRunningLuaTests = true) }
        viewModelScope.launch {
            runCatching {
                repo.runUnitTests(
                    title = state.resolvedTitle,
                    content = state.currentWikitext,
                    cases = state.luaUnitTests
                )
            }.onSuccess { results ->
                _uiState.update {
                    it.copy(
                        isRunningLuaTests = false,
                        luaUnitTestResults = results
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                val friendly = NetworkErrorFormatter.format(err, "单元测试")
                _uiState.update { it.copy(isRunningLuaTests = false) }
                _effects.trySend(ArticleEditorUiEffect.ShowSnackbar("${friendly.title}：${friendly.reason}"))
            }
        }
    }

    companion object {
        const val KEY_REQUEST_JSON = "editor_request_json"
        const val KEY_DRAFT_KEY = "editor_draft_key"
        const val KEY_CURSOR_OFFSET = "editor_cursor_offset"
        const val KEY_ACTIVE_TAB = "editor_active_tab"
        const val KEY_EDIT_SUMMARY = "editor_summary"
        const val KEY_IS_MINOR = "editor_is_minor"
        const val KEY_USER_TOUCHED_MINOR = "editor_touched_minor"
        const val KEY_WATCH_THIS_PAGE = "editor_watch_page"
        const val KEY_USER_TOUCHED_WATCH = "editor_touched_watch"
        const val KEY_DIFF_MODE = "editor_diff_mode"
        const val KEY_SINGLE_SECTION_PREVIEW = "editor_single_section_preview"

        fun computeUtf8ByteLength(text: CharSequence): Int {
            var bytes = 0
            var i = 0
            val len = text.length
            while (i < len) {
                val c = text[i]
                when {
                    c.code <= 0x7F -> bytes += 1
                    c.code <= 0x7FF -> bytes += 2
                    c.isHighSurrogate() && i + 1 < len && text[i + 1].isLowSurrogate() -> {
                        bytes += 4
                        i++
                    }
                    else -> bytes += 3
                }
                i++
            }
            return bytes
        }
    }
}
