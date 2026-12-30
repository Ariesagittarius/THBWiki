package cc.thbwiki.reader.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Drafts
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Publish
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.editor.ArticleEditRequest
import cc.thbwiki.reader.data.editor.EditorDiffMode
import cc.thbwiki.reader.data.editor.EditorDocumentMode
import cc.thbwiki.reader.ui.components.editor.lua.LuaDebugConsolePane
import cc.thbwiki.reader.ui.components.editor.lua.LuaDockedAccessoryBar
import cc.thbwiki.reader.data.editor.EditorUploadOutcome
import cc.thbwiki.reader.data.editor.EditorWorkflowParsers
import cc.thbwiki.reader.data.editor.LocalEditorPreferences
import cc.thbwiki.reader.data.editor.WikitextCursorContext
import cc.thbwiki.reader.data.editor.WikitextJumpTarget
import cc.thbwiki.reader.data.editor.WikitextJumpTargetResolver
import cc.thbwiki.reader.data.model.WikiFootnote
import cc.thbwiki.reader.data.repository.ArticleEditorGateway
import cc.thbwiki.reader.data.repository.CreatePageGateway
import cc.thbwiki.reader.ui.components.AuthLoginSheet
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.editor.CreatePageSheet
import cc.thbwiki.reader.ui.components.editor.DiagnosticChannel
import cc.thbwiki.reader.ui.components.editor.EditorActiveFoldStrip
import cc.thbwiki.reader.ui.components.editor.EditorTemplateFormatSheet
import cc.thbwiki.reader.ui.components.editor.EditorDiagnosticsAndStatsSheet
import cc.thbwiki.reader.ui.components.editor.EditorEditHintDialog
import cc.thbwiki.reader.ui.components.editor.EditorEditToolsSheet
import cc.thbwiki.reader.ui.components.editor.EditorParserFunctionDocSheet
import cc.thbwiki.reader.ui.components.editor.EditorExpandTemplatesSheet
import cc.thbwiki.reader.ui.components.editor.EditorFloatingModeToolbar
import cc.thbwiki.reader.ui.components.editor.EditorHexColorPickerSheet
import cc.thbwiki.reader.ui.components.editor.EditorImageUploadDialog
import cc.thbwiki.reader.ui.components.editor.EditorLinkLongPressPill
import cc.thbwiki.reader.ui.components.editor.EditorOutlineAndFoldSheet
import cc.thbwiki.reader.ui.components.editor.EditorPageBoilerplateSheet
import cc.thbwiki.reader.ui.components.editor.EditorPermissionBanner
import cc.thbwiki.reader.ui.components.editor.EditorQuickViewSettingsSheet
import cc.thbwiki.reader.ui.components.editor.EditorSearchReplaceBar
import cc.thbwiki.reader.ui.components.editor.EditorSmwDebugSheet
import cc.thbwiki.reader.ui.components.editor.EditorStickyScopeBar
import cc.thbwiki.reader.ui.components.editor.EditorSubmitNoticeCard
import cc.thbwiki.reader.ui.components.editor.EditorTemplateSemanticSheet
import cc.thbwiki.reader.ui.components.editor.EditorTemplateToolEntry
import cc.thbwiki.reader.ui.components.editor.EditorViewMode
import cc.thbwiki.reader.ui.components.editor.InlineDiffPane
import cc.thbwiki.reader.ui.components.editor.PickedEditorImage
import cc.thbwiki.reader.ui.components.editor.WikitextColorUtils
import cc.thbwiki.reader.ui.components.editor.WikitextSoraEditorView
import cc.thbwiki.reader.ui.components.editor.json.JsonDockedAccessoryBar
import cc.thbwiki.reader.ui.components.editor.json.JsonVisualEditorPane
import cc.thbwiki.reader.ui.components.editor.readPickedImageFromUri
import cc.thbwiki.reader.ui.components.editor.rememberWikitextEditorController
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.viewmodel.ArticleEditorUiEffect
import cc.thbwiki.reader.ui.viewmodel.ArticleEditorViewModel
import cc.thbwiki.reader.ui.viewmodel.gatewayViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure-native Material 3 Expressive Wikitext Editor (Zero-WebView):
 * - Powered by Sora Editor + lightweight native [WikitextSimpleLanguage] with dynamic MD3E colors
 * - Real-time MediaWiki `siteinfo` syntax highlighting, red-link / missing-file / WikiLint diagnostics, and compact completion strip
 * - Supports Full-Page (`section == null`), Section-Scoped (`section == "0" | "1" | ...`), and Create New Page editing
 * - IME-aware Focus Editing Mode: compacts `TopAppBar`, auto-collapses the slim status bar and sticky-scroll overlay
 *   while the soft keyboard is visible so 70%+ of remaining height belongs to the code canvas
 * - Zero Layout Shift architecture: sticky-scroll and active-fold pills float as translucent `Box` overlays, and
 *   completions / template semantics / contextual jump / quick symbols share a single fixed-height docked accessory bar
 * - Non-obstructing mode switching: [EditorDockedModeSwitcher] pinned to the trailing slot of the bottom bar in Edit
 *   mode, and centered `HorizontalFloatingToolbar` in Preview / Diff modes
 * - Native `POST action=parse` preview rendered by existing `WikiHtmlParser` + `WikiBlockView`
 * - Pure Kotlin line-level Diff rendered with official `SegmentedListItem` hunks
 * - `LinearWavyProgressIndicator` + QuestyCaptcha/AbuseFilter/Conflict protection
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArticleEditorScreen(
    request: ArticleEditRequest,
    gateway: ArticleEditorGateway,
    createPageGateway: CreatePageGateway,
    onClose: () -> Unit,
    onPublished: (canonicalTitle: String, noChange: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    templateToolOverlay: @Composable (
        stack: SnapshotStateList<EditorTemplateToolEntry>,
        onInsertSnippetAndClose: (String) -> Unit
    ) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val reduceMotion = LocalThbReduceMotion.current
    val isDark = LocalThbDarkTheme.current
    val snackbarHostState = remember { SnackbarHostState() }

    val viewModel: ArticleEditorViewModel = gatewayViewModel(gateway) { g, handle ->
        ArticleEditorViewModel(g, handle)
    }
    LaunchedEffect(request.title, request.section, request.isCreateNewPage) {
        viewModel.bindRequest(request)
    }
    val fontScale by viewModel.fontScale.collectAsStateWithLifecycle()
    val localEditorPrefs by viewModel.localEditorPreferences.collectAsStateWithLifecycle()
    val editorDefaults by viewModel.editorDefaults.collectAsStateWithLifecycle()
    val authState by viewModel.authSessionState.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // Pure UI Element states (dialogs, sheets, overlays, Sora editor controller)
    var showCreatePageSheet by remember { mutableStateOf(false) }
    var showBoilerplateSheet by remember { mutableStateOf(false) }
    var boilerplateInitialTab by remember { mutableIntStateOf(0) }
    var showEditHintDialog by remember { mutableStateOf(false) }
    var showDiagnosticsStatsSheet by remember { mutableStateOf(false) }
    var userForcedSymbolsMode by remember { mutableStateOf(false) }
    var longPressedLinkTarget by remember { mutableStateOf<WikitextJumpTarget?>(null) }
    val isImeVisible = WindowInsets.isImeVisible

    var showEditToolsSheet by remember { mutableStateOf(false) }
    var showExpandTemplatesSheet by remember { mutableStateOf(false) }
    var expandTemplatesInitialText by remember { mutableStateOf("") }
    var showSmwDebugSheet by remember { mutableStateOf(false) }
    var showOutlineFoldSheet by remember { mutableStateOf(false) }
    var showColorPickerSheet by remember { mutableStateOf(false) }
    var colorPickerTarget by remember { mutableStateOf<Triple<Int, Int, String>?>(null) }
    var showQuickViewSettingsSheet by remember { mutableStateOf(false) }
    var showTemplateSemanticSheet by remember { mutableStateOf(false) }
    var showTemplateFormatSheet by remember { mutableStateOf(false) }
    var inspectedParserFunction by remember { mutableStateOf<Triple<String, Boolean, Int?>?>(null) }
    val parserFunctionDocStatus by viewModel.parserFunctionDocStatus.collectAsStateWithLifecycle()
    val templateToolStack = remember { mutableStateListOf<EditorTemplateToolEntry>() }
    var pendingUploadImage by remember { mutableStateOf<PickedEditorImage?>(null) }

    var previewRevealedHeimuIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var activePreviewFootnote by remember { mutableStateOf<WikiFootnote?>(null) }

    var publishMenuExpanded by remember { mutableStateOf(false) }
    var showSummaryDialog by remember { mutableStateOf(false) }
    var pendingBlankSummaryPublish by remember { mutableStateOf(false) }
    var showScopeSwitcherSheet by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var showReloginSheet by remember { mutableStateOf(false) }
    var showWebEditGuideDialog by remember { mutableStateOf(false) }

    val activeRequest = uiState.activeRequest
    val documentMode = uiState.documentMode
    val isLuaMode = documentMode == EditorDocumentMode.SCRIBUNTO_LUA
    val isJsonMode = documentMode == EditorDocumentMode.JSON
    val activeTab = uiState.activeTab
    val loadedSource = uiState.loadedSource
    val isLoadingSource = uiState.isLoadingSource
    val loadError = uiState.loadError
    val originalWikitext = uiState.originalWikitext
    val currentWikitext = uiState.currentWikitext
    val editSummary = uiState.editSummary
    val isMinorEdit = uiState.isMinorEdit
    val watchThisPage = uiState.watchThisPage
    val pagePermissionState = uiState.pagePermissionState
    val recentUserSummaries = uiState.recentUserSummaries
    val editToolsSnapshot = uiState.editToolsSnapshot
    val isRefreshingEditTools = uiState.isRefreshingEditTools
    val recoverableDraft = uiState.recoverableDraft
    val draftStatusLabel = uiState.draftStatusLabel
    val previewResult = uiState.previewResult
    val isLoadingPreview = uiState.isLoadingPreview
    val previewError = uiState.previewError
    val singleSectionPreviewOnly = uiState.singleSectionPreviewOnly
    val previewCursorMatch = uiState.previewCursorMatch
    val previewScopeLabel = uiState.previewScopeLabel
    val previewScrollToken = uiState.previewScrollToken
    val diffMode = uiState.diffMode
    val diffResult = uiState.localDiffResult
    val serverCompareResult = uiState.serverCompareResult
    val isLoadingServerCompare = uiState.isLoadingServerCompare
    val serverCompareError = uiState.serverCompareError
    val conflictPrecheck = uiState.conflictPrecheck
    val isSubmitting = uiState.isSubmitting
    val pendingCaptcha = uiState.pendingCaptcha
    val captchaInput = uiState.captchaInput
    val activeSubmitNotice = uiState.activeSubmitNotice
    val submitErrorBanner = uiState.submitErrorBanner
    val isUploadingImage = uiState.isUploadingImage
    val uploadOutcome = uiState.uploadOutcome
    val siteInfo = uiState.siteInfo
    val activeCursorContext = uiState.activeCursorContext
    val activeTemplateSummary = uiState.activeTemplateSummary
    val activeFormAssist = uiState.activeFormAssist
    val activeParserFunctionContext = uiState.activeParserFunctionContext
    val completionItems = uiState.completionItems
    val isLoadingCompletions = uiState.isLoadingCompletions

    val resolvedTitle = uiState.resolvedTitle
    val currentUser = (authState as? AuthSessionState.LoggedIn)?.user
    val submissionDecision = remember(resolvedTitle, currentUser, activeRequest.section) {
        cc.thbwiki.reader.data.editor.EditSubmissionPolicy.evaluate(
            title = resolvedTitle,
            user = currentUser,
            section = activeRequest.section
        )
    }
    val isWebOnlyRestricted = submissionDecision is cc.thbwiki.reader.data.editor.EditSubmissionDecision.WebOnlyRestricted
    val webEditUrl = remember(resolvedTitle, activeRequest.section) {
        cc.thbwiki.reader.data.editor.EditSubmissionPolicy.buildWebEditUrl(
            title = resolvedTitle,
            section = activeRequest.section
        )
    }
    val hasUnsavedChanges = uiState.hasUnsavedChanges
    val lineCount = remember(currentWikitext) {
        if (currentWikitext.isEmpty()) 0 else currentWikitext.count { it == '\n' } + 1
    }
    val charCount = currentWikitext.length
    val utf8Bytes = remember(currentWikitext) { ArticleEditorViewModel.computeUtf8ByteLength(currentWikitext) }

    LaunchedEffect(loadedSource?.title, loadedSource?.isNewPage, authState, editorDefaults) {
        viewModel.syncPermissionsAndDefaults(authState = authState, editorDefaults = editorDefaults)
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { pickedUri ->
        if (pickedUri == null) return@rememberLauncherForActivityResult
        scope.launch {
            readPickedImageFromUri(context, pickedUri)
                .onSuccess { picked ->
                    viewModel.clearUploadOutcome()
                    pendingUploadImage = picked
                }
                .onFailure { err ->
                    snackbarHostState.showSnackbar(err.message ?: "读取图片失败")
                }
        }
    }

    var latestJumpAction by remember { mutableStateOf<() -> Unit>({}) }
    var latestFindAction by remember { mutableStateOf<(Boolean) -> Unit>({}) }
    var latestLongPressOffsetAction by remember { mutableStateOf<(Int) -> Unit>({}) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var showReplaceRow by remember { mutableStateOf(false) }
    var searchMatchCase by remember { mutableStateOf(false) }
    var searchUseRegex by remember { mutableStateOf(false) }
    var searchWholeWord by remember { mutableStateOf(false) }
    var searchFocusTrigger by remember { mutableIntStateOf(0) }

    val editorController = rememberWikitextEditorController(
        fontScale = fontScale,
        editFont = editorDefaults.editFont,
        siteInfo = siteInfo,
        localPrefs = localEditorPrefs,
        onUserTextChanged = viewModel::onUserTextChanged,
        onJumpShortcutTriggered = { latestJumpAction() },
        onFindShortcutTriggered = { openReplace -> latestFindAction(openReplace) },
        onLongPressAtOffset = { offset -> latestLongPressOffsetAction(offset) }
    )

    val openSearchBar: (Boolean) -> Unit = { openReplace ->
        if (activeTab != EditorViewMode.EDIT) {
            viewModel.selectEditorMode(EditorViewMode.EDIT, cursorOffset = editorController.cursorSnapshot.cursorOffset)
        }
        val selected = editorController.getSelectedText()
        if (selected.isNotBlank() && !selected.contains('\n') && selected.length <= 120) {
            searchQuery = selected
        }
        if (openReplace) {
            showReplaceRow = true
        }
        showSearchBar = true
        searchFocusTrigger++
    }
    latestFindAction = openSearchBar

    LaunchedEffect(
        showSearchBar,
        searchQuery,
        searchMatchCase,
        searchUseRegex,
        searchWholeWord,
        activeTab
    ) {
        if (showSearchBar && activeTab == EditorViewMode.EDIT) {
            editorController.updateSearch(
                query = searchQuery,
                matchCase = searchMatchCase,
                useRegex = searchUseRegex,
                wholeWord = searchWholeWord
            )
        } else if (!showSearchBar) {
            editorController.stopSearch()
        }
    }

    LaunchedEffect(editorController, documentMode) {
        editorController.updateDocumentMode(documentMode)
    }

    // Restore edited text into newly recreated Sora CodeEditor after configuration changes
    LaunchedEffect(editorController, loadedSource) {
        if (loadedSource != null && !isLoadingSource && editorController.cursorSnapshot.text != currentWikitext) {
            editorController.setTextProgrammatically(currentWikitext)
        }
    }

    LaunchedEffect(viewModel, editorController) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is ArticleEditorUiEffect.SyncEditorText -> {
                    if (effect.undoable) {
                        editorController.applyUndoableFullTextChange(effect.text)
                    } else {
                        editorController.setTextProgrammatically(effect.text)
                    }
                }
                is ArticleEditorUiEffect.ShowSnackbar -> snackbarHostState.showSnackbar(effect.message)
                is ArticleEditorUiEffect.ShowToast -> Toast.makeText(context, effect.message, Toast.LENGTH_SHORT).show()
                is ArticleEditorUiEffect.Published -> onPublished(effect.canonicalTitle, effect.noChange)
                ArticleEditorUiEffect.CloseEditor -> onClose()
                ArticleEditorUiEffect.ShowDiscardDialog -> showDiscardDialog = true
                ArticleEditorUiEffect.ShowSummaryDialogForPublish -> {
                    pendingBlankSummaryPublish = true
                    showSummaryDialog = true
                }
                ArticleEditorUiEffect.ShowReloginSheet -> showReloginSheet = true
                ArticleEditorUiEffect.ShowWebEditGuideDialog -> showWebEditGuideDialog = true
                is ArticleEditorUiEffect.ImageUploadedInsert -> {
                    editorController.insertOrWrap(effect.wikilink, "")
                    pendingUploadImage = null
                    snackbarHostState.showSnackbar("已上传并插入 ${effect.wikilink}")
                }
            }
        }
    }

    val cursorSnap = editorController.cursorSnapshot
    LaunchedEffect(
        cursorSnap,
        activeTab,
        isLoadingSource,
        loadedSource,
        localEditorPrefs.enableLocalLint
    ) {
        viewModel.onCursorOrDocumentChanged(
            text = cursorSnap.text,
            cursorOffset = cursorSnap.cursorOffset,
            selectionEnd = cursorSnap.selectionEnd,
            isSelected = cursorSnap.isSelected,
            isComposingIme = cursorSnap.isComposingIme,
            enableLocalLint = localEditorPrefs.enableLocalLint
        )
    }

    // Forward ViewModel diagnostic payloads to Sora Editor controller
    LaunchedEffect(uiState.linkDiagnostics, editorController) {
        val diag = uiState.linkDiagnostics
        if (diag == null) {
            editorController.clearDiagnosticChannel(DiagnosticChannel.LINKS)
        } else {
            editorController.applyLinkDiagnostics(diag.expectedText, diag.scannedLinks, diag.missingTitles)
        }
    }
    LaunchedEffect(uiState.localLintDiagnostics, editorController) {
        val diag = uiState.localLintDiagnostics
        if (diag == null) {
            editorController.clearDiagnosticChannel(DiagnosticChannel.LOCAL_LINT)
        } else {
            editorController.applyLocalLintDiagnostics(diag.expectedText, diag.issues)
        }
    }
    LaunchedEffect(uiState.templateDiagnostics, editorController) {
        val diag = uiState.templateDiagnostics
        if (diag == null) {
            editorController.clearDiagnosticChannel(DiagnosticChannel.TEMPLATE_ANALYSIS)
        } else {
            editorController.applyTemplateDiagnostics(diag.expectedText, diag.issues)
        }
    }

    // Contextual jump target (`openLinks`) with MediaWiki relative subpage resolution (Wikitext only)
    val activeJumpTarget = remember(cursorSnap, activeTab, isLoadingSource, loadedSource, siteInfo, resolvedTitle, isLuaMode, isJsonMode) {
        if (isLuaMode || isJsonMode || activeTab != EditorViewMode.EDIT || isLoadingSource || loadedSource == null || cursorSnap.isComposingIme) {
            null
        } else {
            WikitextJumpTargetResolver.resolve(
                text = cursorSnap.text,
                selectionStart = cursorSnap.cursorOffset,
                selectionEnd = cursorSnap.selectionEnd,
                interwikiPrefixes = siteInfo.interwikiPrefixes,
                pageTitle = resolvedTitle
            )
        }
    }

    val selectedWikiLinkTarget = remember(cursorSnap, activeTab, isLoadingSource, loadedSource, siteInfo, resolvedTitle, isLuaMode, isJsonMode) {
        if (isLuaMode || isJsonMode || activeTab != EditorViewMode.EDIT || isLoadingSource || loadedSource == null || !cursorSnap.isSelected) {
            null
        } else {
            WikitextJumpTargetResolver.resolveWikiLinkAtOffset(
                text = cursorSnap.text,
                offset = cursorSnap.cursorOffset,
                interwikiPrefixes = siteInfo.interwikiPrefixes,
                pageTitle = resolvedTitle
            )
        }
    }

    latestLongPressOffsetAction = { offset ->
        if (!isLuaMode && !isJsonMode && activeTab == EditorViewMode.EDIT && loadedSource != null && !isLoadingSource) {
            val resolved = WikitextJumpTargetResolver.resolveWikiLinkAtOffset(
                text = editorController.cursorSnapshot.text,
                offset = offset,
                interwikiPrefixes = siteInfo.interwikiPrefixes,
                pageTitle = resolvedTitle
            )
            longPressedLinkTarget = resolved
        } else {
            longPressedLinkTarget = null
        }
    }

    LaunchedEffect(cursorSnap.cursorOffset, cursorSnap.isSelected, activeTab) {
        val current = longPressedLinkTarget ?: return@LaunchedEffect
        val inSpan = cursorSnap.cursorOffset in (current.sourceStart - 2)..(current.sourceEnd + 2)
        if (activeTab != EditorViewMode.EDIT || (!cursorSnap.isSelected && !inSpan)) {
            longPressedLinkTarget = null
        }
    }
    val floatingLinkJumpTarget = longPressedLinkTarget ?: selectedWikiLinkTarget

    val hexColorAtCursor = remember(cursorSnap, activeTab, isLoadingSource, loadedSource, localEditorPrefs.enableColorPreview) {
        if (activeTab != EditorViewMode.EDIT || isLoadingSource || loadedSource == null ||
            cursorSnap.isComposingIme || !localEditorPrefs.enableColorPreview
        ) {
            null
        } else {
            WikitextColorUtils.findHexColorAtOffset(cursorSnap.text, cursorSnap.cursorOffset)
        }
    }

    LaunchedEffect(isLoadingSource, isSubmitting) {
        editorController.setEditable(!isLoadingSource && !isSubmitting)
    }

    LaunchedEffect(isImeVisible) {
        editorController.setCompactFocusMode(isImeVisible)
    }

    val accessoryContextKey = remember(
        activeCursorContext,
        activeTemplateSummary?.context?.templateName,
        activeTemplateSummary?.context?.activeParam?.rawKey,
        activeTemplateSummary?.context?.cursorInValue
    ) {
        when (val ctx = activeCursorContext) {
            is WikitextCursorContext.TemplateName -> "tpl"
            is WikitextCursorContext.ParserFunctionName -> "pfn"
            is WikitextCursorContext.TemplateParam -> "prm:${ctx.templateName}"
            is WikitextCursorContext.FileLink -> "file"
            is WikitextCursorContext.CategoryLink -> "cat"
            is WikitextCursorContext.WikiLink -> "link"
            null -> {
                val sum = activeTemplateSummary
                if (sum != null && sum.context.cursorInValue && !sum.activeParamMeta?.enumValues.isNullOrEmpty()) {
                    "enum:${sum.context.templateName}:${sum.context.activeParam?.rawKey}"
                } else {
                    "none"
                }
            }
        }
    }
    LaunchedEffect(accessoryContextKey) {
        userForcedSymbolsMode = false
    }

    LaunchedEffect(showSummaryDialog) {
        if (showSummaryDialog) {
            viewModel.schedulePrewarmIfNeeded(isSummaryDialogOpen = true)
        }
    }

    fun flushLiveTextToViewModel(): String {
        val canonical = editorController.getCanonicalText()
        if (canonical != currentWikitext) {
            viewModel.onUserTextChanged(canonical)
        }
        return canonical
    }

    fun selectEditorMode(target: EditorViewMode) {
        if (activeTab != target && activeTab == EditorViewMode.EDIT) {
            flushLiveTextToViewModel()
            keyboardController?.hide()
        }
        viewModel.selectEditorMode(target, cursorOffset = editorController.cursorSnapshot.cursorOffset)
    }

    fun triggerPreview(force: Boolean = false, overrideSingleSection: Boolean? = null) {
        flushLiveTextToViewModel()
        viewModel.triggerPreview(
            cursorOffset = editorController.cursorSnapshot.cursorOffset,
            force = force,
            overrideSingleSection = overrideSingleSection
        )
    }

    fun jumpToResolvedTarget(target: WikitextJumpTarget) {
        flushLiveTextToViewModel()
        if (hasUnsavedChanges) {
            viewModel.saveDraftManually(showFeedback = false)
        }
        keyboardController?.hide()
        templateToolStack.add(EditorTemplateToolEntry.Article(target.routeTarget))
    }

    fun openTemplateInspectorOverlay(templateName: String, liveWikitextOverride: String? = null) {
        flushLiveTextToViewModel()
        if (hasUnsavedChanges) {
            viewModel.saveDraftManually(showFeedback = false)
        }
        keyboardController?.hide()
        templateToolStack.add(EditorTemplateToolEntry.Inspector(templateName, liveWikitextOverride))
    }

    latestJumpAction = {
        val target = activeJumpTarget
        if (target != null) {
            jumpToResolvedTarget(target)
        } else {
            scope.launch { snackbarHostState.showSnackbar("光标处未识别到可跳转的词条、模板或模块") }
        }
    }

    fun requestPublish() {
        flushLiveTextToViewModel()
        viewModel.requestPublish(forceEditSummary = editorDefaults.forceEditSummary)
    }

    fun requestExit() {
        flushLiveTextToViewModel()
        viewModel.requestExit(useEditWarning = editorDefaults.useEditWarning)
    }

    BackHandler(enabled = true) {
        if (showSearchBar && activeTab == EditorViewMode.EDIT) {
            showSearchBar = false
            editorController.stopSearch()
        } else {
            requestExit()
        }
    }

    val isBusy = isLoadingSource || isSubmitting || (activeTab == EditorViewMode.PREVIEW && isLoadingPreview)
    val canPublish = !isLoadingSource && !isSubmitting && loadedSource != null &&
        (isWebOnlyRestricted || currentWikitext != originalWikitext || loadedSource?.isNewPage == true)
    val showModeSwitcher = loadedSource != null && !isLoadingSource && loadError == null

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = if (activeTab == EditorViewMode.EDIT) {
                    Modifier
                        .imePadding()
                        .navigationBarsPadding()
                        .padding(bottom = 52.dp)
                } else {
                    Modifier
                        .navigationBarsPadding()
                        .padding(bottom = 76.dp)
                }
            )
        },
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // 1. Crisp compact code-editor TopAppBar (52dp in IME focus mode, 58dp otherwise)
                        TopAppBar(
                            expandedHeight = if (isImeVisible && activeTab == EditorViewMode.EDIT) {
                                52.dp
                            } else {
                                58.dp
                            },
                            title = {
                            Text(
                                text = activeRequest.displayTitle.ifBlank { resolvedTitle },
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    lineHeight = 20.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        subtitle = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(top = 2.dp)
                            ) {
                                val canSwitchScope = activeRequest.availableSections.isNotEmpty() && !isSubmitting
                                val scopeBg = if (activeRequest.isFullPage) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                }
                                val scopeFg = if (activeRequest.isFullPage) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                }

                                // Compact technical scope tag (non-inflating Surface)
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = scopeBg,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .then(
                                            if (canSwitchScope) {
                                                Modifier.clickable(
                                                    role = Role.Button,
                                                    onClickLabel = "切换编辑范围"
                                                ) {
                                                    showScopeSwitcherSheet = true
                                                }
                                            } else {
                                                Modifier
                                            }
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = compactScopeBadgeLabel(activeRequest),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                lineHeight = 14.sp
                                            ),
                                            color = scopeFg,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 132.dp)
                                        )
                                        if (activeRequest.availableSections.isNotEmpty()) {
                                            Icon(
                                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                                contentDescription = "切换编辑范围",
                                                tint = scopeFg,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }

                                if (isWebOnlyRestricted) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable(
                                                role = Role.Button,
                                                onClickLabel = "了解网页版提交说明"
                                            ) {
                                                showWebEditGuideDialog = true
                                            }
                                    ) {
                                        Text(
                                            text = "网页提交",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp,
                                                lineHeight = 14.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                if (isMinorEdit) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            text = "小",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp,
                                                lineHeight = 14.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                pagePermissionState?.badgeLabel?.let { protLabel ->
                                    val restricted = pagePermissionState?.canCurrentUserEdit == false
                                    Surface(
                                        shape = CircleShape,
                                        color = if (restricted) {
                                            MaterialTheme.colorScheme.errorContainer
                                        } else {
                                            MaterialTheme.colorScheme.tertiaryContainer
                                        }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Lock,
                                                contentDescription = null,
                                                tint = if (restricted) {
                                                    MaterialTheme.colorScheme.onErrorContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onTertiaryContainer
                                                },
                                                modifier = Modifier.size(11.dp)
                                            )
                                            Text(
                                                text = protLabel,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 10.sp,
                                                    lineHeight = 14.sp
                                                ),
                                                color = if (restricted) {
                                                    MaterialTheme.colorScheme.onErrorContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onTertiaryContainer
                                                },
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }

                                // Quiet diagnostic dot badge in IME focus mode (when slim status bar collapses)
                                if (isImeVisible &&
                                    activeTab == EditorViewMode.EDIT &&
                                    loadedSource != null &&
                                    !isLoadingSource &&
                                    editorController.totalDiagnosticCount > 0
                                ) {
                                    val hasErrors = editorController.errorDiagnosticCount > 0
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable(
                                                role = Role.Button,
                                                onClickLabel = "查看文档统计与诊断"
                                            ) {
                                                keyboardController?.hide()
                                                showDiagnosticsStatsSheet = true
                                            }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(5.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (hasErrors) MaterialTheme.colorScheme.error
                                                        else MaterialTheme.colorScheme.tertiary
                                                    )
                                            )
                                            Text(
                                                text = if (hasErrors) {
                                                    "${editorController.errorDiagnosticCount}"
                                                } else {
                                                    "${editorController.totalDiagnosticCount}"
                                                },
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 10.sp,
                                                    lineHeight = 14.sp
                                                ),
                                                color = if (hasErrors) {
                                                    MaterialTheme.colorScheme.error
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = ::requestExit,
                                enabled = !isSubmitting
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "返回词条"
                                )
                            }
                        },
                        actions = {
                            // Official Material 3 Expressive SplitButtonLayout
                            Box(modifier = Modifier.padding(end = 8.dp)) {
                                SplitButtonLayout(
                                    leadingButton = {
                                        SplitButtonDefaults.LeadingButton(
                                            onClick = { requestPublish() },
                                            enabled = canPublish
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Publish,
                                                contentDescription = null,
                                                modifier = Modifier.size(SplitButtonDefaults.LeadingIconSize)
                                            )
                                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                            Text(
                                                text = if (isSubmitting) "发布中" else "发布",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    },
                                    trailingButton = {
                                        val chevronRot by animateFloatAsState(
                                            targetValue = if (publishMenuExpanded) 180f else 0f,
                                            animationSpec = if (reduceMotion) {
                                                snap()
                                            } else {
                                                tween(durationMillis = 120)
                                            },
                                            label = "editorSplitTrailingRotation"
                                        )
                                        SplitButtonDefaults.TrailingButton(
                                            checked = publishMenuExpanded,
                                            onCheckedChange = {
                                                publishMenuExpanded = it
                                            },
                                            enabled = !isLoadingSource && !isSubmitting
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                                contentDescription = "发布与草稿选项",
                                                modifier = Modifier
                                                    .size(SplitButtonDefaults.TrailingIconSize)
                                                    .graphicsLayer { rotationZ = chevronRot }
                                            )
                                        }
                                    }
                                )

                                DropdownMenu(
                                    expanded = publishMenuExpanded,
                                    onDismissRequest = { publishMenuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("查找与替换") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(19.dp))
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            openSearchBar(false)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text("统计与诊断")
                                                val diagLabel = if (editorController.totalDiagnosticCount > 0) {
                                                    " · ${editorController.totalDiagnosticCount}提示"
                                                } else {
                                                    ""
                                                }
                                                Text(
                                                    text = "${charCount}字 · ${lineCount}行 · ${formatEditorByteSize(utf8Bytes)}$diagLabel",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(19.dp))
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            keyboardController?.hide()
                                            showDiagnosticsStatsSheet = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text("编辑摘要")
                                                if (editSummary.isNotBlank()) {
                                                    Text(
                                                        text = editSummary,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Drafts, contentDescription = null, modifier = Modifier.size(19.dp))
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            pendingBlankSummaryPublish = false
                                            showSummaryDialog = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("保存草稿") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(19.dp))
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            flushLiveTextToViewModel()
                                            viewModel.saveDraftManually(showFeedback = true)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("小编辑") },
                                        enabled = loadedSource?.isNewPage != true,
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (isMinorEdit) Icons.Rounded.Check else Icons.Rounded.EditNote,
                                                contentDescription = null,
                                                tint = if (isMinorEdit) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.size(19.dp)
                                            )
                                        },
                                        trailingIcon = {
                                            Checkbox(
                                                checked = isMinorEdit,
                                                enabled = loadedSource?.isNewPage != true,
                                                onCheckedChange = null
                                            )
                                        },
                                        onClick = {
                                            viewModel.toggleMinorEdit()
                                            publishMenuExpanded = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("监视页面") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (watchThisPage) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                                contentDescription = null,
                                                tint = if (watchThisPage) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.size(19.dp)
                                            )
                                        },
                                        trailingIcon = {
                                            Checkbox(
                                                checked = watchThisPage,
                                                onCheckedChange = null
                                            )
                                        },
                                        onClick = {
                                            viewModel.toggleWatchThisPage()
                                            publishMenuExpanded = false
                                        }
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                    DropdownMenuItem(
                                        text = { Text("新建页面") },
                                        leadingIcon = {
                                            Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(19.dp))
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            keyboardController?.hide()
                                            showCreatePageSheet = true
                                        }
                                    )
                                    if (isJsonMode) {
                                        DropdownMenuItem(
                                            text = { Text("格式化 JSON") },
                                            leadingIcon = {
                                                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(19.dp))
                                            },
                                            onClick = {
                                                publishMenuExpanded = false
                                                flushLiveTextToViewModel()
                                                viewModel.formatJsonDocument(minify = false, sortKeys = false)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("压缩 JSON") },
                                            leadingIcon = {
                                                Icon(Icons.Rounded.DataObject, contentDescription = null, modifier = Modifier.size(19.dp))
                                            },
                                            onClick = {
                                                publishMenuExpanded = false
                                                flushLiveTextToViewModel()
                                                viewModel.formatJsonDocument(minify = true, sortKeys = false)
                                            }
                                        )
                                    } else {
                                    DropdownMenuItem(
                                        text = { Text("模板与片段") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(19.dp))
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            keyboardController?.hide()
                                            boilerplateInitialTab = 0
                                            showBoilerplateSheet = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("上传图片") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(19.dp))
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            if (currentUser == null) {
                                                showReloginSheet = true
                                            } else {
                                                imagePickerLauncher.launch("image/*")
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("模板浏览器") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(19.dp))
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            keyboardController?.hide()
                                            templateToolStack.add(EditorTemplateToolEntry.Browser)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("作为模板分析") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.DataObject, contentDescription = null, modifier = Modifier.size(19.dp))
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            val liveText = flushLiveTextToViewModel()
                                            val target = cc.thbwiki.reader.data.template.WikitextTemplateAnalyzer
                                                .encodeRawPageAsTemplateTarget(resolvedTitle)
                                            openTemplateInspectorOverlay(
                                                templateName = target,
                                                liveWikitextOverride = liveText
                                            )
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("格式化模板") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(19.dp))
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            flushLiveTextToViewModel()
                                            keyboardController?.hide()
                                            showTemplateFormatSheet = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("展开模板") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(19.dp))
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            val sel = editorController.getSelectedText().trim()
                                            expandTemplatesInitialText = sel.ifBlank {
                                                EditorWorkflowParsers.extractTemplateCallAtCursor(
                                                    currentWikitext,
                                                    editorController.cursorSnapshot.cursorOffset
                                                )
                                            }
                                            showExpandTemplatesSheet = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("SMW 调试") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.DataObject, contentDescription = null, modifier = Modifier.size(19.dp))
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            showSmwDebugSheet = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("大纲与折叠") },
                                        leadingIcon = {
                                            Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = null, modifier = Modifier.size(19.dp))
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            keyboardController?.hide()
                                            showOutlineFoldSheet = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (editorController.activeFoldCount > 0) {
                                                    "展开全部 (${editorController.activeFoldCount})"
                                                } else {
                                                    "折叠 <ref>"
                                                }
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (editorController.activeFoldCount > 0) Icons.Rounded.UnfoldMore else Icons.Rounded.UnfoldLess,
                                                contentDescription = null,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            if (editorController.activeFoldCount > 0) {
                                                editorController.unfoldAll()
                                            } else {
                                                val folded = editorController.foldAllRefs()
                                                scope.launch {
                                                    snackbarHostState.showSnackbar(
                                                        if (folded > 0) "已折叠 $folded 处 <ref> 注释" else "未检测到可折叠的 <ref> 注释"
                                                    )
                                                }
                                            }
                                        }
                                    )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("编辑器设置") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(19.dp))
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            keyboardController?.hide()
                                            showQuickViewSettingsSheet = true
                                        }
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                    DropdownMenuItem(
                                        text = { Text("重载源码") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(19.dp))
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            viewModel.loadSource()
                                        }
                                    )
                                }
                            }
                        },
                        windowInsets = TopAppBarDefaults.windowInsets,
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface,
                            subtitleContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            actionIconContentColor = MaterialTheme.colorScheme.onSurface
                        )
                    )

                    // 2. Quiet IDE-style single-line status strip (hidden during IME focus mode, zero animated bounce)
                    if (activeTab == EditorViewMode.EDIT &&
                        loadedSource != null &&
                        !isLoadingSource &&
                        !isImeVisible
                    ) {
                        EditorSlimStatusBar(
                            charCount = charCount,
                            lineCount = lineCount,
                            utf8Bytes = utf8Bytes,
                            cursorLine = editorController.cursorLine,
                            cursorColumn = editorController.cursorColumn,
                            diagnosticCount = editorController.totalDiagnosticCount,
                            errorDiagnosticCount = editorController.errorDiagnosticCount,
                            editSummary = editSummary,
                            draftSaved = !draftStatusLabel.isNullOrBlank(),
                            searchActive = showSearchBar,
                            enabled = !isSubmitting,
                            onClickStatsAndDiagnostics = {
                                keyboardController?.hide()
                                showDiagnosticsStatsSheet = true
                            },
                            onClickSearch = {
                                if (showSearchBar) {
                                    showSearchBar = false
                                    editorController.stopSearch()
                                } else {
                                    openSearchBar(false)
                                }
                            },
                            onClickSummary = {
                                pendingBlankSummaryPublish = false
                                showSummaryDialog = true
                            }
                        )
                    }

                    HorizontalDivider(
                        thickness = 0.6.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                    )
                }

                    // 3. Slim zero-layout-shift hairline progress bar overlaid at top-bar bottom edge
                    if (isBusy) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(2.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
        ) {
            // Page protection / account permission banner (hide non-blocking info strip during IME focus typing)
            if (!isImeVisible || pagePermissionState?.canCurrentUserEdit == false) {
                EditorPermissionBanner(permission = pagePermissionState)
            }

            // Recoverable Draft Banner (crisp conditional without bouncy expand animation)
            val draft = recoverableDraft
            if (draft != null && !isLoadingSource) {
                val savedTime = remember(draft.savedAtMs) {
                    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(draft.savedAtMs))
                }
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Restore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "本地草稿 · $savedTime · ${draft.wikitext.length}字",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { viewModel.restoreRecoverableDraft() },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("恢复", fontWeight = FontWeight.Bold)
                        }
                        TextButton(
                            onClick = { viewModel.ignoreRecoverableDraft() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("忽略")
                        }
                    }
                }
            }

            // Persistent Collapsible MD3E Guidance Card for AbuseFilter / SpamBlacklist / EditConflict / ArticleExists
            EditorSubmitNoticeCard(
                notice = activeSubmitNotice,
                isSubmitting = isSubmitting,
                onDismiss = { viewModel.dismissSubmitNotice() },
                onConfirmAbuseFilterWarning = {
                    viewModel.performSubmit(captchaAnswer = null)
                },
                onCopyCurrentWikitext = {
                    copyEditorTextToClipboard(context, "编辑冲突备份源码", currentWikitext)
                    scope.launch { snackbarHostState.showSnackbar("已复制当前全部 Wikitext 至剪贴板") }
                },
                onCopyAndReloadLatest = {
                    copyEditorTextToClipboard(context, "编辑冲突备份源码", currentWikitext)
                    viewModel.resolveConflictAndReloadLatest()
                },
                onOpenExistingPage = { existingTitle ->
                    viewModel.saveDraftManually(showFeedback = false)
                    keyboardController?.hide()
                    templateToolStack.add(EditorTemplateToolEntry.Article(existingTitle))
                }
            )

            // Inline Transient Error Banner (SessionExpired / Generic Failures)
            if (!submitErrorBanner.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = "错误",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = submitErrorBanner.orEmpty(),
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { viewModel.dismissSubmitErrorBanner() },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "关闭提示",
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Main Content Area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    isLoadingSource -> {
                        ExpressiveLoadingView(
                            message = "正在加载源码…",
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }

                    loadError != null -> {
                        EditorLoadErrorView(
                            errorText = loadError.orEmpty(),
                            onRetry = { viewModel.loadSource() },
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }

                    else -> {
                        val tabFadeIn = if (reduceMotion) snap<Float>() else tween<Float>(durationMillis = 95)
                        val tabFadeOut = if (reduceMotion) snap<Float>() else tween<Float>(durationMillis = 75)
                        AnimatedContent(
                            targetState = activeTab,
                            transitionSpec = {
                                fadeIn(animationSpec = tabFadeIn) togetherWith fadeOut(animationSpec = tabFadeOut)
                            },
                            label = "articleEditorModeContent",
                            modifier = Modifier.fillMaxSize()
                        ) { mode ->
                            when (mode) {
                                EditorViewMode.EDIT -> {
                                    // Zero-Layout-Shift Editor Canvas: Sticky Scroll, Active Fold, and Long-Press
                                    // WikiLink Jump Pill float as lightweight overlays without pushing SoraEditor.
                                    val overlayFadeSpec = if (reduceMotion) {
                                        snap<Float>()
                                    } else {
                                        tween<Float>(durationMillis = 90)
                                    }
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        AnimatedVisibility(
                                            visible = showSearchBar,
                                            enter = fadeIn(animationSpec = overlayFadeSpec),
                                            exit = fadeOut(animationSpec = overlayFadeSpec)
                                        ) {
                                            EditorSearchReplaceBar(
                                                query = searchQuery,
                                                onQueryChange = { searchQuery = it },
                                                replacement = replaceQuery,
                                                onReplacementChange = { replaceQuery = it },
                                                showReplace = showReplaceRow,
                                                onToggleShowReplace = { showReplaceRow = !showReplaceRow },
                                                matchCase = searchMatchCase,
                                                onToggleMatchCase = { searchMatchCase = !searchMatchCase },
                                                useRegex = searchUseRegex,
                                                onToggleUseRegex = { searchUseRegex = !searchUseRegex },
                                                wholeWord = searchWholeWord,
                                                onToggleWholeWord = { searchWholeWord = !searchWholeWord },
                                                matchCount = editorController.searchMatchCount,
                                                currentMatchIndex = editorController.searchCurrentIndex,
                                                regexError = editorController.searchRegexError,
                                                canEdit = !isSubmitting,
                                                focusTrigger = searchFocusTrigger,
                                                onPrevious = { editorController.gotoPreviousSearchMatch() },
                                                onNext = { editorController.gotoNextSearchMatch() },
                                                onReplaceCurrent = { editorController.replaceCurrentSearchMatch(replaceQuery) },
                                                onReplaceAll = { editorController.replaceAllSearchMatches(replaceQuery) },
                                                onClose = {
                                                    showSearchBar = false
                                                    editorController.stopSearch()
                                                    editorController.editor.requestFocus()
                                                }
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth()
                                        ) {
                                            WikitextSoraEditorView(
                                                controller = editorController,
                                                modifier = Modifier.fillMaxSize()
                                            )

                                        Column(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(top = 6.dp, end = 8.dp),
                                            horizontalAlignment = Alignment.End,
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            AnimatedVisibility(
                                                visible = !isImeVisible &&
                                                    localEditorPrefs.stickyScroll &&
                                                    localEditorPrefs.wordWrap &&
                                                    editorController.activeStickyScopes.isNotEmpty(),
                                                enter = fadeIn(animationSpec = overlayFadeSpec),
                                                exit = fadeOut(animationSpec = overlayFadeSpec)
                                            ) {
                                                EditorStickyScopeBar(
                                                    scopes = editorController.activeStickyScopes,
                                                    onJumpToLine = { targetLine ->
                                                        editorController.jumpToLine(targetLine)
                                                    }
                                                )
                                            }
                                            AnimatedVisibility(
                                                visible = editorController.activeFoldCount > 0,
                                                enter = fadeIn(animationSpec = overlayFadeSpec),
                                                exit = fadeOut(animationSpec = overlayFadeSpec)
                                            ) {
                                                val foldAtCursor = remember(cursorSnap, editorController.activeFoldCount) {
                                                    editorController.findFoldAtCursor()
                                                }
                                                EditorActiveFoldStrip(
                                                    activeFoldCount = editorController.activeFoldCount,
                                                    foldAtCursor = foldAtCursor,
                                                    onUnfoldSingle = { id -> editorController.unfoldById(id) },
                                                    onUnfoldAll = { editorController.unfoldAll() }
                                                )
                                            }
                                        }

                                        // Floating WikiLink jump action triggered strictly on long-press/selection of `[[...]]`
                                        val linkJump = floatingLinkJumpTarget
                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = linkJump != null,
                                            enter = fadeIn(animationSpec = overlayFadeSpec),
                                            exit = fadeOut(animationSpec = overlayFadeSpec),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(end = 10.dp, bottom = 8.dp)
                                        ) {
                                            if (linkJump != null) {
                                                EditorLinkLongPressPill(
                                                    jumpTarget = linkJump,
                                                    enabled = !isSubmitting,
                                                    onJump = {
                                                        longPressedLinkTarget = null
                                                        jumpToResolvedTarget(linkJump)
                                                    },
                                                    onDismiss = { longPressedLinkTarget = null }
                                                )
                                            }
                                        }
                                        }
                                    }
                                }

                                EditorViewMode.PREVIEW -> {
                                    when {
                                        isLuaMode -> {
                                            LuaDebugConsolePane(
                                                moduleTitle = resolvedTitle,
                                                astReport = uiState.luaAnalysisReport,
                                                consoleEntries = uiState.luaConsoleEntries,
                                                wikiRenders = uiState.luaConsoleWikiRenders,
                                                isRunningConsole = uiState.isRunningLuaConsole,
                                                sessionSize = uiState.luaConsoleSessionSize,
                                                sessionMaxSize = uiState.luaConsoleSessionMaxSize,
                                                unitTests = uiState.luaUnitTests,
                                                unitTestResults = uiState.luaUnitTestResults,
                                                isRunningUnitTests = uiState.isRunningLuaTests,
                                                fontScale = fontScale,
                                                revealedHeimuIds = previewRevealedHeimuIds,
                                                onRunConsole = viewModel::runLuaConsole,
                                                onRenderEntryAsWiki = viewModel::renderLuaConsoleEntryAsWiki,
                                                onToggleHeimu = { id ->
                                                    previewRevealedHeimuIds = if (id in previewRevealedHeimuIds) {
                                                        previewRevealedHeimuIds - id
                                                    } else {
                                                        previewRevealedHeimuIds + id
                                                    }
                                                },
                                                onFootnoteClick = { fnId ->
                                                    val found = uiState.luaConsoleWikiRenders.values
                                                        .firstNotNullOfOrNull { state ->
                                                            val fns = state.result?.footnotes ?: return@firstNotNullOfOrNull null
                                                            fns[fnId] ?: fns.entries.firstOrNull {
                                                                it.key.equals(fnId, ignoreCase = true) || it.key.endsWith("_$fnId")
                                                            }?.value
                                                        }
                                                    if (found != null) {
                                                        activePreviewFootnote = found
                                                    } else {
                                                        scope.launch { snackbarHostState.showSnackbar("未找到参考注释") }
                                                    }
                                                },
                                                onLinkNotice = { target ->
                                                    scope.launch { snackbarHostState.showSnackbar("预览链接：$target") }
                                                },
                                                onClearSession = viewModel::clearLuaConsoleSession,
                                                onSaveUnitTest = viewModel::saveLuaUnitTest,
                                                onDeleteUnitTest = viewModel::deleteLuaUnitTest,
                                                onRunAllUnitTests = viewModel::runAllLuaUnitTests,
                                                onJumpToLine = { line ->
                                                    selectEditorMode(EditorViewMode.EDIT)
                                                    editorController.jumpToLine((line - 1).coerceAtLeast(0))
                                                },
                                                onOpenDependencyModule = { targetMod ->
                                                    val normalized = targetMod.trim()
                                                    val pageTitle = if (normalized.startsWith("Module:", ignoreCase = true) ||
                                                        normalized.startsWith("模块:")
                                                    ) {
                                                        normalized
                                                    } else {
                                                        "模块:$normalized"
                                                    }
                                                    templateToolStack.add(EditorTemplateToolEntry.Inspector(pageTitle))
                                                }
                                            )
                                        }
                                        isJsonMode -> {
                                            JsonVisualEditorPane(
                                                rawJson = currentWikitext,
                                                enabled = !isSubmitting,
                                                canUndo = editorController.canUndo,
                                                canRedo = editorController.canRedo,
                                                onUndo = { editorController.undo() },
                                                onRedo = { editorController.redo() },
                                                onCommitJson = viewModel::applyVisualJsonText,
                                                onFormatJson = { minify, sortKeys ->
                                                    viewModel.formatJsonDocument(minify = minify, sortKeys = sortKeys)
                                                },
                                                onJumpToSourceLine = { line ->
                                                    selectEditorMode(EditorViewMode.EDIT)
                                                    editorController.jumpToLine((line - 1).coerceAtLeast(0))
                                                }
                                            )
                                        }
                                        else -> {
                                            EditorNativePreviewPane(
                                            title = resolvedTitle,
                                            wikitext = currentWikitext,
                                            previewResult = previewResult,
                                            isLoading = isLoadingPreview,
                                            errorMessage = previewError,
                                            fontScale = fontScale,
                                            revealedHeimuIds = previewRevealedHeimuIds,
                                            isFullPageEditing = activeRequest.isFullPage,
                                            singleSectionPreviewOnly = singleSectionPreviewOnly,
                                            singleSectionScopeLabel = previewScopeLabel,
                                            cursorSectionMatch = previewCursorMatch,
                                            previewScrollToken = previewScrollToken,
                                            onToggleSingleSectionPreview = { enabled ->
                                                triggerPreview(force = false, overrideSingleSection = enabled)
                                            },
                                            onToggleHeimu = { id ->
                                                previewRevealedHeimuIds = if (id in previewRevealedHeimuIds) {
                                                    previewRevealedHeimuIds - id
                                                } else {
                                                    previewRevealedHeimuIds + id
                                                }
                                            },
                                            onRefreshPreview = { triggerPreview(force = true) },
                                            onFootnoteClick = { fnId ->
                                                val found = previewResult?.footnotes?.get(fnId)
                                                    ?: previewResult?.footnotes?.entries?.firstOrNull {
                                                        it.key.equals(fnId, ignoreCase = true) || it.key.endsWith("_$fnId")
                                                    }?.value
                                                if (found != null) {
                                                    activePreviewFootnote = found
                                                } else {
                                                    scope.launch { snackbarHostState.showSnackbar("未找到对应参考注释") }
                                                }
                                            },
                                            onLinkNotice = { target ->
                                                scope.launch { snackbarHostState.showSnackbar("预览链接：$target") }
                                            }
                                        )
                                        }
                                    }
                                }

                                EditorViewMode.DIFF -> {
                                    InlineDiffPane(
                                        diffMode = diffMode,
                                        onDiffModeChange = viewModel::selectDiffMode,
                                        localDiff = diffResult,
                                        serverDiff = serverCompareResult,
                                        isLoadingServerDiff = isLoadingServerCompare,
                                        serverDiffError = serverCompareError,
                                        onRetryServerDiff = { viewModel.triggerServerCompare(force = true) },
                                        conflictPrecheck = conflictPrecheck,
                                        onCopyAndReloadConflict = {
                                            copyEditorTextToClipboard(context, "编辑冲突备份源码", currentWikitext)
                                            viewModel.resolveConflictAndReloadLatest()
                                        },
                                        isDark = isDark,
                                        canRevertHunk = !isSubmitting,
                                        onRevertHunk = viewModel::revertHunk,
                                        onCopyLine = { lineText ->
                                            copyEditorTextToClipboard(context, "改动行内容", lineText)
                                            scope.launch { snackbarHostState.showSnackbar("已复制该行") }
                                        },
                                        documentMode = documentMode
                                    )
                                }
                            }
                        }

                        // Preview / Diff mode: Official MD3E HorizontalFloatingToolbar centered in bottom thumb zone
                        EditorFloatingModeToolbar(
                            visible = showModeSwitcher && activeTab != EditorViewMode.EDIT,
                            activeMode = activeTab,
                            hasUnsavedChanges = hasUnsavedChanges,
                            documentMode = documentMode,
                            onSelectMode = ::selectEditorMode,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 14.dp)
                        )
                    }
                }
            }

            // Single Fixed-Height Docked Accessory Bar (Zero Layout Shift across symbols / completions / template semantics / mode switch)
            if (activeTab == EditorViewMode.EDIT && loadedSource != null && !isLoadingSource) {
                when {
                    isLuaMode -> {
                        LuaDockedAccessoryBar(
                            controller = editorController,
                            astReport = uiState.luaAnalysisReport,
                            enabled = !isSubmitting,
                            hasUnsavedChanges = hasUnsavedChanges,
                            onSelectMode = ::selectEditorMode
                        )
                    }
                    isJsonMode -> {
                        JsonDockedAccessoryBar(
                            controller = editorController,
                            enabled = !isSubmitting,
                            hasUnsavedChanges = hasUnsavedChanges,
                            onFormatJson = {
                                flushLiveTextToViewModel()
                                viewModel.formatJsonDocument(minify = false, sortKeys = false)
                            },
                            onSelectMode = ::selectEditorMode
                        )
                    }
                    else -> {
                        EditorDockedAccessoryBar(
                    controller = editorController,
                    enabled = !isSubmitting,
                    hasUnsavedChanges = hasUnsavedChanges,
                    activeFoldCount = editorController.activeFoldCount,
                    isTextSelected = cursorSnap.isSelected,
                    isComposingIme = cursorSnap.isComposingIme,
                    activeCursorContext = activeCursorContext,
                    completionItems = completionItems,
                    isLoadingCompletions = isLoadingCompletions,
                    activeTemplateSummary = activeTemplateSummary,
                    activeFormAssist = activeFormAssist,
                    activeParserFunctionContext = activeParserFunctionContext,
                    parserFunctionDocStatus = parserFunctionDocStatus,
                    hexColorAtCursor = hexColorAtCursor,
                    userForcedSymbols = userForcedSymbolsMode,
                    onToggleForceSymbols = { forced -> userForcedSymbolsMode = forced },
                    onSelectCompletion = { ctx, item ->
                        if (!isSubmitting && activeCursorContext != null && !cursorSnap.isComposingIme) {
                            editorController.applyCompletion(ctx, item)
                        }
                    },
                    onLongClickTemplateCompletion = { candidate ->
                        keyboardController?.hide()
                        templateToolStack.add(EditorTemplateToolEntry.Inspector(candidate.name))
                    },
                    onLongClickLinkCompletion = { suggestion ->
                        if (hasUnsavedChanges) {
                            viewModel.saveDraftManually(showFeedback = false)
                        }
                        keyboardController?.hide()
                        templateToolStack.add(EditorTemplateToolEntry.Article(suggestion.title))
                    },
                    onLongClickCategoryCompletion = { cat ->
                        if (hasUnsavedChanges) {
                            viewModel.saveDraftManually(showFeedback = false)
                        }
                        keyboardController?.hide()
                        templateToolStack.add(EditorTemplateToolEntry.Article("分类:${cat.name}"))
                    },
                    onLongClickParserFunctionCompletion = { item ->
                        keyboardController?.hide()
                        inspectedParserFunction = Triple(item.name, item.hasHashPrefix, null)
                    },
                    onInsertEnumValue = { enumVal ->
                        val activeParam = activeTemplateSummary?.context?.activeParam
                        val liveText = editorController.cursorSnapshot.text
                        if (activeParam != null &&
                            isSafeSameLineReplaceRange(liveText, activeParam.valueStart, activeParam.valueEnd)
                        ) {
                            editorController.applyCompletionReplacement(
                                replaceStart = activeParam.valueStart,
                                replaceEnd = activeParam.valueEnd,
                                insertion = enumVal,
                                cursorOffsetInInsertion = enumVal.length
                            )
                        } else {
                            editorController.insertOrWrap(enumVal, "")
                        }
                    },
                    onSelectFormSuggestion = { suggestion ->
                        val liveSnap = editorController.cursorSnapshot
                        val liveText = liveSnap.text
                        val rStart = suggestion.replaceStart
                        val rEnd = suggestion.replaceEnd
                        when {
                            rStart < 0 -> {
                                editorController.insertOrWrap(suggestion.insertText, "")
                            }
                            isSafeSameLineReplaceRange(liveText, rStart, rEnd) &&
                                liveSnap.cursorOffset in 0..rEnd &&
                                isSafeSameLineReplaceRange(
                                    liveText,
                                    minOf(liveSnap.cursorOffset, rStart),
                                    rEnd
                                ) -> {
                                editorController.applyCompletionReplacement(
                                    replaceStart = rStart,
                                    replaceEnd = rEnd,
                                    insertion = suggestion.insertText,
                                    cursorOffsetInInsertion = suggestion.insertText.length
                                )
                            }
                            else -> {
                                // Stale async offset after user continued typing/editing; ignore stale range safely
                            }
                        }
                    },
                    onOpenEditHintDialog = {
                        if (activeFormAssist?.hasHint == true) {
                            keyboardController?.hide()
                            showEditHintDialog = true
                        }
                    },
                    onOpenBoilerplateSheet = {
                        keyboardController?.hide()
                        boilerplateInitialTab = if (currentWikitext.isBlank()) 0 else 1
                        showBoilerplateSheet = true
                    },
                    onOpenTemplateSemanticSheet = {
                        if (activeTemplateSummary?.report != null) {
                            keyboardController?.hide()
                            showTemplateSemanticSheet = true
                        }
                    },
                    onOpenParserFunctionDocSheet = {
                        val ctx = activeParserFunctionContext
                        if (ctx != null) {
                            keyboardController?.hide()
                            inspectedParserFunction = Triple(
                                ctx.normalizedName,
                                ctx.hasHashPrefix,
                                ctx.activeArgIndex
                            )
                        }
                    },
                    onSelectMode = ::selectEditorMode,
                    onFoldAllRefs = {
                        val folded = editorController.foldAllRefs()
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                if (folded > 0) "已折叠 $folded 处 <ref> 注释" else "未检测到可折叠的 <ref> 注释"
                            )
                        }
                    },
                    onUnfoldAll = {
                        editorController.unfoldAll()
                    },
                    onOpenOutlineAndFold = {
                        keyboardController?.hide()
                        showOutlineFoldSheet = true
                    },
                    onOpenColorPicker = { hit ->
                        colorPickerTarget = hit
                        keyboardController?.hide()
                        showColorPickerSheet = true
                    },
                    onOpenEditTools = {
                        showEditToolsSheet = true
                        viewModel.loadEditTools(forceRefresh = false)
                    },
                    onOpenExpandTemplates = {
                        val sel = editorController.getSelectedText().trim()
                        expandTemplatesInitialText = sel.ifBlank {
                            EditorWorkflowParsers.extractTemplateCallAtCursor(
                                currentWikitext,
                                editorController.cursorSnapshot.cursorOffset
                            )
                        }
                        showExpandTemplatesSheet = true
                    },
                    onOpenSmwDebug = { showSmwDebugSheet = true },
                    onLaunchImageUpload = {
                        if (currentUser == null) {
                            showReloginSheet = true
                        } else {
                            imagePickerLauncher.launch("image/*")
                        }
                    }
                )
                    }
                }
            }
        }
    }

    // 1. Edit Summary Dialog
    if (showSummaryDialog) {
        EditorSummaryDialog(
            initialSummary = editSummary,
            initialMinor = isMinorEdit,
            initialWatch = watchThisPage,
            isBlankSummaryGuard = pendingBlankSummaryPublish,
            recentUserSummaries = recentUserSummaries,
            onDismiss = {
                showSummaryDialog = false
                pendingBlankSummaryPublish = false
            },
            onConfirm = { cleanedSummary, draftMinor, draftWatch ->
                val publishNow = pendingBlankSummaryPublish
                showSummaryDialog = false
                pendingBlankSummaryPublish = false
                viewModel.applySummaryOptions(
                    cleanedSummary = cleanedSummary,
                    draftMinor = draftMinor,
                    draftWatch = draftWatch,
                    publishNow = publishNow
                )
            }
        )
    }

    // 2. ConfirmEdit / QuestyCaptcha Native MD3E Dialog
    pendingCaptcha?.let { captcha ->
        EditorCaptchaDialog(
            captcha = captcha,
            captchaInput = captchaInput,
            onCaptchaInputChange = viewModel::updateCaptchaInput,
            isSubmitting = isSubmitting,
            onDismiss = viewModel::dismissPendingCaptcha,
            onSubmitAnswer = { answer -> viewModel.performSubmit(captchaAnswer = answer) }
        )
    }

    // 3. Unsaved Changes Exit Guard Dialog
    if (showDiscardDialog) {
        EditorDiscardChangesDialog(
            onSaveDraftAndExit = {
                showDiscardDialog = false
                viewModel.saveDraftManually(showFeedback = false) {
                    Toast.makeText(context, "草稿已保存", Toast.LENGTH_SHORT).show()
                    onClose()
                }
            },
            onDiscardAndExit = {
                showDiscardDialog = false
                viewModel.discardAndExit()
            },
            onContinueEditing = { showDiscardDialog = false }
        )
    }

    // 4. Scope Switcher Bottom Sheet (Full page vs Lead vs Sections)
    if (showScopeSwitcherSheet) {
        EditorScopeSwitcherSheet(
            activeRequest = activeRequest,
            onDismiss = { showScopeSwitcherSheet = false },
            onSelectScope = { secIdx, secTitle ->
                viewModel.switchEditScope(secIdx, secTitle)
            }
        )
    }

    // 5. Footnote sheet inside Live Preview
    activePreviewFootnote?.let { fn ->
        EditorPreviewFootnoteSheet(
            footnote = fn,
            fontScale = fontScale,
            revealedHeimuIds = previewRevealedHeimuIds,
            onToggleHeimu = { id ->
                previewRevealedHeimuIds = if (id in previewRevealedHeimuIds) {
                    previewRevealedHeimuIds - id
                } else {
                    previewRevealedHeimuIds + id
                }
            },
            onShowNotice = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
            onDismiss = { activePreviewFootnote = null }
        )
    }

    // 6. Inline re-login sheet if session expired during submit
    if (showReloginSheet) {
        AuthLoginSheet(
            authRepository = viewModel.authRepository,
            contextHint = "登录态已过期，重新登录后可直接继续发布当前草稿",
            onLoginSuccess = { user ->
                viewModel.dismissSubmitErrorBanner()
                Toast.makeText(context, "已重新登录为 ${user.username}，可继续发布", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showReloginSheet = false }
        )
    }

    // 7. Poetic web-editor guidance dialog for non-sandbox pages (regular users)
    if (showWebEditGuideDialog) {
        EditorWebEditGuideDialog(
            context = context,
            hasUnsavedChanges = hasUnsavedChanges,
            currentWikitext = currentWikitext,
            webEditUrl = webEditUrl,
            onDismiss = { showWebEditGuideDialog = false }
        )
    }

    // 7b. Parser function documentation sheet (on-demand local cache)
    inspectedParserFunction?.let { (fnName, hasHash, activeParamIdx) ->
        val resolvedEntry = viewModel.parserFunctionDocRepository.lookup(fnName)
        EditorParserFunctionDocSheet(
            functionName = fnName,
            hasHashPrefix = hasHash,
            activeParamIndex = activeParamIdx,
            docEntry = resolvedEntry,
            docStatus = parserFunctionDocStatus,
            onDismiss = { inspectedParserFunction = null },
            onDownloadOrUpdate = { viewModel.downloadParserFunctionDocs() },
            onInsertExample = { code ->
                editorController.insertOrWrap(code, "")
            },
            onOpenHelpPage = { helpTarget ->
                if (hasUnsavedChanges) {
                    viewModel.saveDraftManually(showFeedback = false)
                }
                templateToolStack.add(EditorTemplateToolEntry.Article(helpTarget))
            },
            onCopiedNotice = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            }
        )
    }

    // 8. Wave 3: MediaWiki:Edittools Symbol Palette Sheet
    if (showEditToolsSheet) {
        EditorEditToolsSheet(
            snapshot = editToolsSnapshot,
            isRefreshing = isRefreshingEditTools,
            onRefresh = { viewModel.loadEditTools(forceRefresh = true) },
            onInsertToken = { token ->
                editorController.insertOrWrap(token.prefix, token.suffix)
            },
            onDismiss = { showEditToolsSheet = false }
        )
    }

    // 9. Wave 3: Expand Templates Debug Sheet
    if (showExpandTemplatesSheet) {
        EditorExpandTemplatesSheet(
            title = resolvedTitle,
            initialWikitext = expandTemplatesInitialText,
            workflowRepository = viewModel.editorWorkflowRepository,
            onCopyExpanded = { text ->
                copyEditorTextToClipboard(context, "模板展开结果", text)
                scope.launch { snackbarHostState.showSnackbar("已复制模板展开结果") }
            },
            onInsertExpanded = { text ->
                editorController.insertOrWrap(text, "")
            },
            onDismiss = { showExpandTemplatesSheet = false }
        )
    }

    // 10. Wave 3: SMW Semantic Debug Sheet
    if (showSmwDebugSheet) {
        EditorSmwDebugSheet(
            pageTitle = resolvedTitle,
            workflowRepository = viewModel.editorWorkflowRepository,
            onInsertSnippet = { snippet ->
                editorController.insertOrWrap(snippet, "")
            },
            onCopySnippet = { text ->
                copyEditorTextToClipboard(context, "SMW 属性", text)
                scope.launch { snackbarHostState.showSnackbar("已复制 SMW 属性") }
            },
            onDismiss = { showSmwDebugSheet = false }
        )
    }

    // 10b. Semantics-preserving Wikitext Template Formatter Sheet
    if (showTemplateFormatSheet) {
        val liveSourceForFormat = remember(showTemplateFormatSheet, currentWikitext) {
            editorController.getCanonicalText().ifEmpty { currentWikitext }
        }
        EditorTemplateFormatSheet(
            sourceWikitext = liveSourceForFormat,
            onApplyFormatted = { formattedText, feedbackMessage ->
                editorController.applyUndoableFullTextChange(formattedText)
                viewModel.onUserTextChanged(formattedText)
                scope.launch { snackbarHostState.showSnackbar(feedbackMessage) }
            },
            onDismiss = { showTemplateFormatSheet = false }
        )
    }

    // 11. Wave 3: In-place Image Upload Dialog (`POST action=upload`)
    pendingUploadImage?.let { picked ->
        EditorImageUploadDialog(
            imageUri = picked.uri,
            suggestedFilename = picked.suggestedFilename,
            fileSizeBytes = picked.bytes.size.toLong(),
            isUploading = isUploadingImage,
            outcome = uploadOutcome,
            onDismiss = {
                pendingUploadImage = null
                viewModel.clearUploadOutcome()
            },
            onUpload = { targetFilename, comment, descText, ignoreWarnings ->
                viewModel.uploadImage(
                    filename = targetFilename,
                    comment = comment,
                    descText = descText,
                    mimeType = picked.mimeType,
                    bytes = picked.bytes,
                    ignoreWarnings = ignoreWarnings
                )
            }
        )
    }

    // 12. Outline & Code Folding Sheet
    if (showOutlineFoldSheet) {
        EditorOutlineAndFoldSheet(
            blocks = editorController.scannedBlocks,
            activeFolds = editorController.foldManager.activeFolds(),
            onJumpToLine = { lineIdx -> editorController.jumpToLine(lineIdx) },
            onFoldBlock = { block -> editorController.foldBlock(block) },
            onFoldAllRefs = {
                val folded = editorController.foldAllRefs()
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (folded > 0) "已折叠 $folded 处 <ref> 注释" else "未检测到可折叠的 <ref> 注释"
                    )
                }
            },
            onUnfoldSingle = { id -> editorController.unfoldById(id) },
            onUnfoldAll = { editorController.unfoldAll() },
            onDismiss = { showOutlineFoldSheet = false }
        )
    }

    // 13. Native MD3E `#RRGGBB` Color Picker Sheet
    if (showColorPickerSheet) {
        val target = colorPickerTarget
        EditorHexColorPickerSheet(
            initialHex = target?.third,
            isReplacingSelection = target != null,
            onConfirmHex = { hex ->
                if (target != null) {
                    editorController.applyCompletionReplacement(
                        replaceStart = target.first,
                        replaceEnd = target.second,
                        insertion = hex,
                        cursorOffsetInInsertion = hex.length
                    )
                } else {
                    editorController.insertOrWrap(hex, "")
                }
            },
            onDismiss = {
                showColorPickerSheet = false
                colorPickerTarget = null
            }
        )
    }

    // 14. Quick Local Editor View Settings Sheet
    if (showQuickViewSettingsSheet) {
        EditorQuickViewSettingsSheet(
            prefs = localEditorPrefs,
            onUpdatePrefs = viewModel::updateLocalEditorPreferences,
            onDismiss = { showQuickViewSettingsSheet = false }
        )
    }

    // 14.25 On-demand Template Semantic Sheet
    if (showTemplateSemanticSheet) {
        val summary = activeTemplateSummary
        if (summary != null) {
            EditorTemplateSemanticSheet(
                summary = summary,
                enabled = !isSubmitting && !cursorSnap.isComposingIme,
                onInsertMissingParam = { param ->
                    val call = summary.context
                    val insertPos = call.insertNewParamOffset.coerceIn(0, cursorSnap.text.length)
                    val snippet = if (param.isPositional) {
                        "|"
                    } else if (call.isMultiline) {
                        val prefix = if (insertPos > 0 && cursorSnap.text[insertPos - 1] == '\n') "" else "\n"
                        "$prefix| ${param.name} = \n"
                    } else {
                        "|${param.name}="
                    }
                    val cursorRel = if (call.isMultiline && !param.isPositional) snippet.length - 1 else snippet.length
                    editorController.applyCompletionReplacement(
                        replaceStart = insertPos,
                        replaceEnd = insertPos,
                        insertion = snippet,
                        cursorOffsetInInsertion = cursorRel
                    )
                },
                onInsertEnumValue = { enumVal ->
                    val activeParam = summary.context.activeParam
                    val liveText = editorController.cursorSnapshot.text
                    if (activeParam != null &&
                        isSafeSameLineReplaceRange(liveText, activeParam.valueStart, activeParam.valueEnd)
                    ) {
                        editorController.applyCompletionReplacement(
                            replaceStart = activeParam.valueStart,
                            replaceEnd = activeParam.valueEnd,
                            insertion = enumVal,
                            cursorOffsetInInsertion = enumVal.length
                        )
                    } else {
                        editorController.insertOrWrap(enumVal, "")
                    }
                },
                onOpenTemplateInspector = { tplName ->
                    showTemplateSemanticSheet = false
                    openTemplateInspectorOverlay(tplName)
                },
                onOpenTemplatePage = { tplPage ->
                    showTemplateSemanticSheet = false
                    if (hasUnsavedChanges) viewModel.saveDraftManually(showFeedback = false)
                    templateToolStack.add(EditorTemplateToolEntry.Article(tplPage))
                },
                onDismiss = { showTemplateSemanticSheet = false }
            )
        } else {
            showTemplateSemanticSheet = false
        }
    }

    // 14.5 Proactive Create Page Sheet (save current draft before switching to a new target)
    if (showCreatePageSheet) {
        CreatePageSheet(
            gateway = createPageGateway,
            onDismiss = { showCreatePageSheet = false },
            onLaunchCreateEditor = { newReq ->
                showCreatePageSheet = false
                viewModel.launchCreateNewRequest(newReq)
            },
            onOpenExistingArticle = { existingTitle ->
                if (hasUnsavedChanges) {
                    viewModel.saveDraftManually(showFeedback = false)
                }
                showCreatePageSheet = false
                templateToolStack.add(EditorTemplateToolEntry.Article(existingTitle))
            }
        )
    }

    // 14.55 Official THBWiki Page Boilerplate & Form Snippet Sheet
    if (showBoilerplateSheet) {
        EditorPageBoilerplateSheet(
            formEditRepository = viewModel.formEditRepository,
            currentWikitext = currentWikitext,
            pageTitle = resolvedTitle,
            hasExistingContent = currentWikitext.isNotBlank(),
            initialTab = boilerplateInitialTab,
            onReplaceFullText = { code, fullTitle ->
                editorController.applyUndoableFullTextChange(code)
                if (editSummary.isBlank() && activeRequest.isCreateNewPage) {
                    viewModel.updateSummary("使用「$fullTitle」创建页面")
                }
                scope.launch {
                    snackbarHostState.showSnackbar("已加载「$fullTitle」（可随时撤销）")
                }
            },
            onInsertAtCursor = { code, label ->
                editorController.insertOrWrap(code, "")
                scope.launch {
                    snackbarHostState.showSnackbar("已插入「$label」")
                }
            },
            onDismiss = { showBoilerplateSheet = false }
        )
    }

    // 14.56 Official THBWiki Form Edit Extension 0.7.2 Parameter Hint Dialog
    val currentHintAssist = activeFormAssist
    if (showEditHintDialog && currentHintAssist != null && currentHintAssist.hasHint) {
        EditorEditHintDialog(
            assist = currentHintAssist,
            onOpenBoilerplateSheet = {
                boilerplateInitialTab = 1
                showBoilerplateSheet = true
            },
            onDismiss = { showEditHintDialog = false }
        )
    }

    // 14.6 Document Telemetry & Multi-Channel Diagnostics Sheet (Red Links / Missing Files / WikiLint / Template)
    if (showDiagnosticsStatsSheet) {
        EditorDiagnosticsAndStatsSheet(
            documentText = cursorSnap.text,
            charCount = charCount,
            lineCount = lineCount,
            byteSizeLabel = formatEditorByteSize(utf8Bytes),
            cursorLine = editorController.cursorLine,
            cursorColumn = editorController.cursorColumn,
            draftStatusLabel = draftStatusLabel,
            editSummary = editSummary,
            diagnostics = editorController.mergedDiagnostics,
            onJumpToOffset = { offset -> editorController.jumpToOffset(offset) },
            onApplyQuickfix = { diag -> editorController.applyQuickfix(diag) },
            onOpenSummary = {
                pendingBlankSummaryPublish = false
                showSummaryDialog = true
            },
            onDismiss = { showDiagnosticsStatsSheet = false }
        )
    }

    // 15. Non-destructive Template Browser / Inspector / Article overlay (preserves Sora editor state & undo stack)
    templateToolOverlay(
        templateToolStack
    ) { snippet ->
        editorController.insertOrWrap(snippet, "")
        templateToolStack.clear()
        scope.launch { snackbarHostState.showSnackbar("已插入模板片段") }
    }
}

private fun isSafeSameLineReplaceRange(
    text: CharSequence,
    start: Int,
    end: Int
): Boolean {
    if (start < 0 || end < start || end > text.length) return false
    for (i in start until end) {
        val c = text[i]
        if (c == '\n' || c == '\r') return false
    }
    return true
}
