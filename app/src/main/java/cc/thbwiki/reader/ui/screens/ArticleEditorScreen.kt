package cc.thbwiki.reader.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Drafts
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Publish
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.editor.ArticleEditRequest
import cc.thbwiki.reader.data.editor.DiffLineType
import cc.thbwiki.reader.data.editor.EditSubmissionDecision
import cc.thbwiki.reader.data.editor.EditSubmissionPolicy
import cc.thbwiki.reader.data.editor.EditSubmitOutcome
import cc.thbwiki.reader.data.editor.EditorCaptchaAnswer
import cc.thbwiki.reader.data.editor.EditorCaptchaChallenge
import cc.thbwiki.reader.data.editor.EditorDraftRecord
import cc.thbwiki.reader.data.editor.EditorPreviewResult
import cc.thbwiki.reader.data.editor.LoadedEditableWikitext
import cc.thbwiki.reader.data.editor.WikitextDiffResult
import cc.thbwiki.reader.data.editor.WikitextLineDiff
import cc.thbwiki.reader.data.model.WikiFootnote
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.parser.WikiDslParsers
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.components.AuthLoginSheet
import cc.thbwiki.reader.ui.components.DialogueReaderContent
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.LyricsReaderContent
import cc.thbwiki.reader.ui.components.OmakeReaderContent
import cc.thbwiki.reader.ui.components.WikiBlockView
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.components.editor.EditorFloatingModeFabMenu
import cc.thbwiki.reader.ui.components.editor.EditorFloatingModeToolbar
import cc.thbwiki.reader.ui.components.editor.EditorSubmitNotice
import cc.thbwiki.reader.ui.components.editor.EditorSubmitNoticeCard
import cc.thbwiki.reader.ui.components.editor.EditorViewMode
import cc.thbwiki.reader.ui.components.editor.WikitextEditorController
import cc.thbwiki.reader.ui.components.editor.WikitextSoraEditorView
import cc.thbwiki.reader.ui.components.editor.rememberWikitextEditorController
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.components.wikiCollapseTransition
import cc.thbwiki.reader.ui.components.wikiDirectionalContentTransform
import cc.thbwiki.reader.ui.components.wikiExpandTransition
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class QuickWikitextSnippet(
    val label: String,
    val description: String,
    val prefix: String,
    val suffix: String = ""
)

private val QuickWikitextSnippets = listOf(
    QuickWikitextSnippet("[[ ]]", "插入内部链接", "[[", "]]"),
    QuickWikitextSnippet("{{ }}", "插入模板调用", "{{", "}}"),
    QuickWikitextSnippet("|", "插入参数分隔符", "|"),
    QuickWikitextSnippet("=", "插入等号", "="),
    QuickWikitextSnippet("'''", "粗体强调", "'''", "'''"),
    QuickWikitextSnippet("== ==", "二级章节标题", "== ", " =="),
    QuickWikitextSnippet("<ref>", "插入参考注释", "<ref>", "</ref>"),
    QuickWikitextSnippet("<!-- -->", "插入隐藏注释", "<!-- ", " -->"),
    QuickWikitextSnippet("''", "斜体", "''", "''")
)

private val QuickSummaryPresets = listOf(
    "修正错别字与标点",
    "补充参考来源",
    "完善内链与模板格式",
    "更新词条内容",
    "沙盒编辑测试"
)

/**
 * Pure-native Material 3 Expressive Wikitext Editor (Zero-WebView):
 * - Powered by Sora Editor + TextMate (`wikitext.tmLanguage.json`) with dynamic MD3E colors
 * - Supports both Full-Page (`section == null`) and Section-Scoped (`section == "0" | "1" | ...`) editing
 * - Standard MD3E `TopAppBar` (title + compact scope capsule + `SplitButtonLayout` publish control)
 * - Ultra-slim single-line status bar shown only in Edit mode
 * - Contextual MD3E floating mode switcher: `FloatingActionButtonMenu` docked above the symbol bar in Edit mode
 *   and centered `HorizontalFloatingToolbar` in Preview / Diff modes
 * - Keyboard-docked (`imePadding()`) auxiliary Wikitext symbol & undo/redo capsule bar
 * - Native `POST action=parse` preview rendered by existing `WikiHtmlParser` + `WikiBlockView`
 * - Pure Kotlin line-level Diff rendered with official `SegmentedListItem` hunks
 * - `LinearWavyProgressIndicator` + QuestyCaptcha/AbuseFilter/Conflict protection
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArticleEditorScreen(
    request: ArticleEditRequest,
    repository: WikiRepository,
    onClose: () -> Unit,
    onPublished: (canonicalTitle: String, noChange: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val reduceMotion = LocalThbReduceMotion.current
    val isDark = LocalThbDarkTheme.current
    val snackbarHostState = remember { SnackbarHostState() }
    val fontScale by repository.preferences.fontScale.collectAsState(initial = 1.0f)
    val editorDefaults by repository.userSettings.editorDefaults.collectAsState()
    val authState by repository.auth.sessionState.collectAsState()

    var activeRequest by remember(request.title, request.section) { mutableStateOf(request) }
    var activeTab by remember { mutableStateOf(EditorViewMode.EDIT) }
    var fabMenuExpanded by remember { mutableStateOf(false) }

    // Loaded server source state
    var loadedSource by remember { mutableStateOf<LoadedEditableWikitext?>(null) }
    var isLoadingSource by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var loadSeq by remember { mutableIntStateOf(0) }

    // Editable document state
    var originalWikitext by remember { mutableStateOf("") }
    var currentWikitext by remember { mutableStateOf("") }
    var editSummary by remember { mutableStateOf("") }
    var isMinorEdit by remember { mutableStateOf(editorDefaults.minorDefault) }
    var userTouchedMinor by remember { mutableStateOf(false) }
    val watchedStates by repository.watchlist.watchedStates.collectAsState()
    var watchThisPage by remember { mutableStateOf(editorDefaults.watchDefault) }
    var userTouchedWatch by remember { mutableStateOf(false) }

    LaunchedEffect(editorDefaults.minorDefault) {
        if (!userTouchedMinor) {
            isMinorEdit = editorDefaults.minorDefault
        }
    }

    LaunchedEffect(loadedSource?.title, loadedSource?.isNewPage, editorDefaults.watchDefault, editorDefaults.watchCreations) {
        val src = loadedSource ?: return@LaunchedEffect
        val key = cc.thbwiki.reader.data.watchlist.WatchlistRepository.normalizeTitleKey(src.title)
        val cachedWatched = watchedStates[key]
        val resolvedWatched = cachedWatched ?: if (!src.isNewPage) {
            runCatching { repository.watchlist.fetchWatchStatus(src.title) }.getOrDefault(false)
        } else {
            false
        }
        if (!userTouchedWatch) {
            watchThisPage = if (src.isNewPage) {
                editorDefaults.watchCreations
            } else {
                resolvedWatched || editorDefaults.watchDefault
            }
        }
    }

    // Draft recovery & auto-save status
    var recoverableDraft by remember { mutableStateOf<EditorDraftRecord?>(null) }
    var draftStatusLabel by remember { mutableStateOf<String?>(null) }

    // Native live preview state
    var previewResult by remember { mutableStateOf<EditorPreviewResult?>(null) }
    var lastPreviewedText by remember { mutableStateOf<String?>(null) }
    var isLoadingPreview by remember { mutableStateOf(false) }
    var previewError by remember { mutableStateOf<String?>(null) }
    var previewRevealedHeimuIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var activePreviewFootnote by remember { mutableStateOf<WikiFootnote?>(null) }

    // Publish & safety extension states
    var isSubmitting by remember { mutableStateOf(false) }
    var publishMenuExpanded by remember { mutableStateOf(false) }
    var showSummaryDialog by remember { mutableStateOf(false) }
    var pendingBlankSummaryPublish by remember { mutableStateOf(false) }
    var showScopeSwitcherSheet by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var pendingCaptcha by remember { mutableStateOf<EditorCaptchaChallenge?>(null) }
    var captchaInput by remember { mutableStateOf("") }
    var activeSubmitNotice by remember { mutableStateOf<EditorSubmitNotice?>(null) }
    var submitNoticeSeq by remember { mutableIntStateOf(0) }
    var submitErrorBanner by remember { mutableStateOf<String?>(null) }
    var showReloginSheet by remember { mutableStateOf(false) }
    var showWebEditGuideDialog by remember { mutableStateOf(false) }

    val resolvedTitle = loadedSource?.title?.ifBlank { activeRequest.title } ?: activeRequest.title
    val currentUser = (authState as? AuthSessionState.LoggedIn)?.user
    val submissionDecision = remember(resolvedTitle, currentUser, activeRequest.section) {
        EditSubmissionPolicy.evaluate(
            title = resolvedTitle,
            user = currentUser,
            section = activeRequest.section
        )
    }
    val isWebOnlyRestricted = submissionDecision is EditSubmissionDecision.WebOnlyRestricted
    val webEditUrl = remember(resolvedTitle, activeRequest.section) {
        EditSubmissionPolicy.buildWebEditUrl(
            title = resolvedTitle,
            section = activeRequest.section
        )
    }
    val hasUnsavedChanges = loadedSource != null && currentWikitext != originalWikitext
    val lineCount = remember(currentWikitext) {
        if (currentWikitext.isEmpty()) 0 else currentWikitext.count { it == '\n' } + 1
    }
    val charCount = currentWikitext.length
    val utf8Bytes = remember(currentWikitext) { currentWikitext.toByteArray(Charsets.UTF_8).size }

    val editorController = rememberWikitextEditorController(
        fontScale = fontScale,
        editFont = editorDefaults.editFont,
        onUserTextChanged = { updated ->
            currentWikitext = updated
            if (submitErrorBanner != null) submitErrorBanner = null
        }
    )

    LaunchedEffect(isLoadingSource, isSubmitting) {
        editorController.setEditable(!isLoadingSource && !isSubmitting)
    }

    // Load server Wikitext + inspect any saved local draft for (title, section)
    LaunchedEffect(activeRequest.title, activeRequest.section, loadSeq) {
        isLoadingSource = true
        loadError = null
        recoverableDraft = null
        submitErrorBanner = null
        activeSubmitNotice = null
        previewResult = null
        lastPreviewedText = null
        previewError = null
        runCatching {
            repository.editor.loadEditableWikitext(
                title = activeRequest.title,
                section = activeRequest.section,
                sectionTitle = activeRequest.sectionTitle
            )
        }.onSuccess { fetched ->
            loadedSource = fetched
            originalWikitext = fetched.wikitext
            currentWikitext = fetched.wikitext
            editorController.setTextProgrammatically(fetched.wikitext)
            isLoadingSource = false

            val savedDraft = runCatching {
                repository.editor.loadDraft(fetched.title, fetched.section)
                    ?: repository.editor.loadDraft(activeRequest.title, activeRequest.section)
            }.getOrNull()
            if (savedDraft != null && savedDraft.wikitext != fetched.wikitext) {
                recoverableDraft = savedDraft
            }
        }.onFailure { err ->
            val friendly = NetworkErrorFormatter.format(err, "词条源码")
            loadError = "${friendly.title}\n${friendly.reason}\n${friendly.hint}"
            isLoadingSource = false
        }
    }

    // Auto-debounced local draft persistence (800ms)
    LaunchedEffect(currentWikitext, editSummary, isMinorEdit, loadedSource) {
        val src = loadedSource ?: return@LaunchedEffect
        if (currentWikitext == originalWikitext) {
            if (recoverableDraft == null) {
                runCatching { repository.editor.deleteDraft(src.title, src.section) }
                draftStatusLabel = null
            }
            return@LaunchedEffect
        }
        delay(800L)
        val now = System.currentTimeMillis()
        runCatching {
            repository.editor.saveDraft(
                EditorDraftRecord(
                    title = src.title,
                    section = src.section,
                    sectionTitle = src.sectionTitle,
                    wikitext = currentWikitext,
                    summary = editSummary,
                    minor = isMinorEdit,
                    baseTimestamp = src.baseTimestamp,
                    savedAtMs = now
                )
            )
        }.onSuccess {
            val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now))
            draftStatusLabel = "草稿已自动保存 $timeStr"
        }
    }

    // Compute line-level diff off the main thread whenever viewing Diff tab or counts
    val diffResult by produceState(
        initialValue = WikitextDiffResult(emptyList(), 0, 0),
        key1 = originalWikitext,
        key2 = currentWikitext,
        key3 = activeTab
    ) {
        if (originalWikitext == currentWikitext) {
            value = WikitextDiffResult(emptyList(), 0, 0)
        } else if (activeTab == EditorViewMode.DIFF) {
            value = withContext(Dispatchers.Default) {
                WikitextLineDiff.compute(originalWikitext, currentWikitext, contextLines = 2)
            }
        }
    }

    fun selectEditorMode(target: EditorViewMode) {
        fabMenuExpanded = false
        if (activeTab != target) {
            if (activeTab == EditorViewMode.EDIT) {
                keyboardController?.hide()
            }
            activeTab = target
        }
    }

    fun triggerPreview(force: Boolean = false) {
        if (isLoadingPreview) return
        if (!force && lastPreviewedText == currentWikitext && previewResult != null) return
        val targetTitle = resolvedTitle
        val snapshot = currentWikitext
        scope.launch {
            isLoadingPreview = true
            previewError = null
            runCatching {
                repository.editor.previewWikitext(title = targetTitle, wikitext = snapshot)
            }.onSuccess { parsed ->
                previewResult = parsed
                lastPreviewedText = snapshot
                isLoadingPreview = false
            }.onFailure { err ->
                previewError = NetworkErrorFormatter.format(err, "实时预览").toCompactMessage()
                isLoadingPreview = false
            }
        }
    }

    LaunchedEffect(activeTab) {
        if (activeTab == EditorViewMode.PREVIEW && loadedSource != null) {
            triggerPreview(force = false)
        }
    }

    fun saveDraftManually(showFeedback: Boolean = true, onSaved: () -> Unit = {}) {
        val src = loadedSource
        val titleToSave = src?.title ?: activeRequest.title
        val sectionToSave = src?.section ?: activeRequest.section
        val now = System.currentTimeMillis()
        scope.launch {
            runCatching {
                repository.editor.saveDraft(
                    EditorDraftRecord(
                        title = titleToSave,
                        section = sectionToSave,
                        sectionTitle = activeRequest.sectionTitle,
                        wikitext = currentWikitext,
                        summary = editSummary,
                        minor = isMinorEdit,
                        baseTimestamp = src?.baseTimestamp,
                        savedAtMs = now
                    )
                )
            }.onSuccess {
                val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now))
                draftStatusLabel = "草稿已保存 $timeStr"
                if (showFeedback) {
                    snackbarHostState.showSnackbar("草稿已保存至本地")
                }
                onSaved()
            }
        }
    }

    fun performSubmit(
        captchaAnswer: EditorCaptchaAnswer? = null,
        overrideSummary: String? = null,
        overrideMinor: Boolean? = null,
        overrideWatch: Boolean? = null
    ) {
        val src = loadedSource ?: return
        if (isSubmitting) return
        if (currentWikitext == originalWikitext && !src.isNewPage) {
            scope.launch { snackbarHostState.showSnackbar("当前未检测到内容改动") }
            return
        }
        val effectiveSummaryInput = overrideSummary ?: editSummary
        val effectiveMinor = overrideMinor ?: isMinorEdit
        val effectiveWatch = overrideWatch ?: watchThisPage
        scope.launch {
            isSubmitting = true
            submitErrorBanner = null
            val defaultSummary = effectiveSummaryInput.trim().ifBlank {
                if (activeRequest.isFullPage) {
                    "通过 THBWiki Android 客户端编辑"
                } else {
                    "/* ${activeRequest.sectionTitle.orEmpty()} */ 通过 THBWiki Android 客户端编辑"
                }
            }
            val outcome = repository.editor.submitEdit(
                title = src.title,
                text = currentWikitext,
                summary = defaultSummary,
                minor = effectiveMinor,
                watchlist = if (effectiveWatch) "watch" else "unwatch",
                section = src.section,
                baseTimestamp = src.baseTimestamp,
                startTimestamp = src.startTimestamp,
                captchaAnswer = captchaAnswer
            )
            isSubmitting = false
            when (outcome) {
                is EditSubmitOutcome.Success -> {
                    repository.watchlist.recordLocalWatchState(outcome.title, effectiveWatch)
                    pendingCaptcha = null
                    captchaInput = ""
                    activeSubmitNotice = null
                    Toast.makeText(
                        context,
                        if (outcome.noChange) "内容无实质变动" else "已发布至 THBWiki",
                        Toast.LENGTH_SHORT
                    ).show()
                    onPublished(outcome.title, outcome.noChange)
                }

                is EditSubmitOutcome.CaptchaRequired -> {
                    captchaInput = ""
                    pendingCaptcha = outcome.challenge
                }

                is EditSubmitOutcome.EditConflict -> {
                    submitNoticeSeq += 1
                    activeSubmitNotice = EditorSubmitNotice.EditConflict(
                        id = "conflict_$submitNoticeSeq",
                        message = outcome.message
                    )
                    saveDraftManually(showFeedback = false)
                }

                is EditSubmitOutcome.BlockedByAbuseFilter -> {
                    submitNoticeSeq += 1
                    activeSubmitNotice = EditorSubmitNotice.AbuseFilter(
                        id = "af_$submitNoticeSeq",
                        outcome = outcome
                    )
                    saveDraftManually(showFeedback = false)
                }

                is EditSubmitOutcome.BlockedBySpamBlacklist -> {
                    submitNoticeSeq += 1
                    activeSubmitNotice = EditorSubmitNotice.SpamBlacklist(
                        id = "spam_$submitNoticeSeq",
                        outcome = outcome
                    )
                    saveDraftManually(showFeedback = false)
                }

                is EditSubmitOutcome.SessionExpired -> {
                    submitErrorBanner = outcome.message
                    saveDraftManually(showFeedback = false)
                    showReloginSheet = true
                }

                is EditSubmitOutcome.RestrictedToWebEditor -> {
                    saveDraftManually(showFeedback = false)
                    showWebEditGuideDialog = true
                }

                is EditSubmitOutcome.Failure -> {
                    submitErrorBanner = outcome.message
                    saveDraftManually(showFeedback = false)
                }
            }
        }
    }

    fun requestPublish() {
        val src = loadedSource ?: return
        if (isSubmitting) return
        if (isWebOnlyRestricted) {
            if (hasUnsavedChanges) {
                saveDraftManually(showFeedback = false)
            }
            showWebEditGuideDialog = true
            return
        }
        if (currentWikitext == originalWikitext && !src.isNewPage) {
            scope.launch { snackbarHostState.showSnackbar("当前未检测到内容改动") }
            return
        }
        if (editorDefaults.forceEditSummary && editSummary.isBlank()) {
            pendingBlankSummaryPublish = true
            showSummaryDialog = true
            return
        }
        performSubmit(captchaAnswer = null)
    }

    fun requestExit() {
        if (isSubmitting) return
        if (hasUnsavedChanges && editorDefaults.useEditWarning) {
            showDiscardDialog = true
        } else {
            onClose()
        }
    }

    BackHandler(enabled = true) {
        requestExit()
    }

    BackHandler(enabled = fabMenuExpanded) {
        fabMenuExpanded = false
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
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 1. Official MD3E TopAppBar (strict vertical centering across Back / Title+Scope / Publish SplitButton)
                    TopAppBar(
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

                                // Use non-clickable Surface + clip/clickable to avoid 48dp min-height layout inflation inside TopAppBar
                                Surface(
                                    shape = CircleShape,
                                    color = scopeBg,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .then(
                                            if (canSwitchScope) {
                                                Modifier.clickable(
                                                    role = Role.Button,
                                                    onClickLabel = "切换编辑范围"
                                                ) {
                                                    fabMenuExpanded = false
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
                                                MaterialTheme.motionScheme.fastEffectsSpec()
                                            },
                                            label = "editorSplitTrailingRotation"
                                        )
                                        SplitButtonDefaults.TrailingButton(
                                            checked = publishMenuExpanded,
                                            onCheckedChange = {
                                                if (it) fabMenuExpanded = false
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
                                        text = { Text("存为草稿") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(19.dp))
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            saveDraftManually(showFeedback = true)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("标记为小编辑") },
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
                                                onCheckedChange = null
                                            )
                                        },
                                        onClick = {
                                            userTouchedMinor = true
                                            isMinorEdit = !isMinorEdit
                                            publishMenuExpanded = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("监视此页面") },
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
                                            userTouchedWatch = true
                                            watchThisPage = !watchThisPage
                                            publishMenuExpanded = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text("填写编辑摘要")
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
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                    DropdownMenuItem(
                                        text = { Text("重新拉取服务端源码") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(19.dp))
                                        },
                                        onClick = {
                                            publishMenuExpanded = false
                                            loadSeq += 1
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

                    // 2. Ultra-slim single-line status bar (visible ONLY in EDIT mode; hidden in PREVIEW / DIFF)
                    AnimatedVisibility(
                        visible = activeTab == EditorViewMode.EDIT && loadedSource != null && !isLoadingSource,
                        enter = wikiExpandTransition(),
                        exit = wikiCollapseTransition()
                    ) {
                        EditorSlimStatusBar(
                            charCount = charCount,
                            lineCount = lineCount,
                            utf8Bytes = utf8Bytes,
                            cursorLine = editorController.cursorLine,
                            cursorColumn = editorController.cursorColumn,
                            editSummary = editSummary,
                            draftSaved = !draftStatusLabel.isNullOrBlank(),
                            enabled = !isSubmitting,
                            onClickSummary = {
                                pendingBlankSummaryPublish = false
                                showSummaryDialog = true
                            }
                        )
                    }

                    // 3. Official MD3E LinearWavyProgressIndicator when loading / previewing / submitting
                    AnimatedVisibility(
                        visible = isBusy,
                        enter = wikiExpandTransition(),
                        exit = wikiCollapseTransition()
                    ) {
                        LinearWavyProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            amplitude = if (reduceMotion) 0f else 1f,
                            wavelength = 24.dp
                        )
                    }

                    HorizontalDivider(
                        thickness = 0.6.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                    )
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
            // Recoverable Draft Banner
            AnimatedVisibility(
                visible = recoverableDraft != null && !isLoadingSource,
                enter = wikiExpandTransition(),
                exit = wikiCollapseTransition()
            ) {
                val draft = recoverableDraft ?: return@AnimatedVisibility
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
                            text = "发现本地草稿（$savedTime，${draft.wikitext.length} 字）",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                currentWikitext = draft.wikitext
                                editSummary = draft.summary
                                userTouchedMinor = true
                                isMinorEdit = draft.minor
                                editorController.setTextProgrammatically(draft.wikitext)
                                recoverableDraft = null
                                draftStatusLabel = "已恢复本地草稿"
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("恢复", fontWeight = FontWeight.Bold)
                        }
                        TextButton(
                            onClick = {
                                recoverableDraft = null
                                scope.launch {
                                    repository.editor.deleteDraft(draft.title, draft.section)
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("忽略")
                        }
                    }
                }
            }

            // Persistent Collapsible MD3E Guidance Card for AbuseFilter / SpamBlacklist / EditConflict
            // Pinned between top status bar and editor canvas so authors can edit while reading rules
            EditorSubmitNoticeCard(
                notice = activeSubmitNotice,
                isSubmitting = isSubmitting,
                onDismiss = { activeSubmitNotice = null },
                onConfirmAbuseFilterWarning = {
                    performSubmit(captchaAnswer = null)
                },
                onCopyCurrentWikitext = {
                    copyToClipboard(context, "编辑冲突备份源码", currentWikitext)
                    scope.launch { snackbarHostState.showSnackbar("已复制当前全部 Wikitext 至剪贴板") }
                },
                onCopyAndReloadLatest = {
                    copyToClipboard(context, "编辑冲突备份源码", currentWikitext)
                    activeSubmitNotice = null
                    loadSeq += 1
                    scope.launch { snackbarHostState.showSnackbar("已复制原稿并重新载入最新服务端版本") }
                }
            )

            // Inline Transient Error Banner (SessionExpired / Generic Failures)
            AnimatedVisibility(
                visible = !submitErrorBanner.isNullOrBlank(),
                enter = wikiExpandTransition(),
                exit = wikiCollapseTransition()
            ) {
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
                            onClick = { submitErrorBanner = null },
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
                            onRetry = { loadSeq += 1 },
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }

                    else -> {
                        val forwardTabTransform = wikiDirectionalContentTransform(
                            forward = true,
                            slideDistance = 20.dp
                        )
                        val backwardTabTransform = wikiDirectionalContentTransform(
                            forward = false,
                            slideDistance = 20.dp
                        )
                        AnimatedContent(
                            targetState = activeTab,
                            transitionSpec = {
                                if (targetState.index >= initialState.index) {
                                    forwardTabTransform
                                } else {
                                    backwardTabTransform
                                }
                            },
                            label = "articleEditorModeContent",
                            modifier = Modifier.fillMaxSize()
                        ) { mode ->
                            when (mode) {
                                EditorViewMode.EDIT -> {
                                    WikitextSoraEditorView(
                                        controller = editorController,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }

                                EditorViewMode.PREVIEW -> {
                                    EditorNativePreviewPane(
                                        title = resolvedTitle,
                                        wikitext = currentWikitext,
                                        previewResult = previewResult,
                                        isLoading = isLoadingPreview,
                                        errorMessage = previewError,
                                        fontScale = fontScale,
                                        revealedHeimuIds = previewRevealedHeimuIds,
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

                                EditorViewMode.DIFF -> {
                                    EditorDiffPane(
                                        diffResult = diffResult,
                                        isDark = isDark,
                                        onCopyLine = { lineText ->
                                            copyToClipboard(context, "改动行内容", lineText)
                                            scope.launch { snackbarHostState.showSnackbar("已复制该行内容") }
                                        }
                                    )
                                }
                            }
                        }

                        // Subtle dismiss scrim when FAB mode menu is expanded over Sora Editor
                        androidx.compose.animation.AnimatedVisibility(
                            visible = activeTab == EditorViewMode.EDIT && fabMenuExpanded,
                            enter = fadeIn(
                                animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec()
                            ),
                            exit = fadeOut(
                                animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec()
                            ),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.14f))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { fabMenuExpanded = false }
                                    )
                            )
                        }

                        // Edit mode: Official MD3E FloatingActionButtonMenu docked above Quick Symbol Bar
                        EditorFloatingModeFabMenu(
                            visible = showModeSwitcher && activeTab == EditorViewMode.EDIT,
                            activeMode = activeTab,
                            expanded = fabMenuExpanded,
                            hasUnsavedChanges = hasUnsavedChanges,
                            onExpandedChange = { fabMenuExpanded = it },
                            onSelectMode = ::selectEditorMode,
                            modifier = Modifier.align(Alignment.BottomEnd)
                        )

                        // Preview / Diff mode: Official MD3E HorizontalFloatingToolbar centered in bottom thumb zone
                        EditorFloatingModeToolbar(
                            visible = showModeSwitcher && activeTab != EditorViewMode.EDIT,
                            activeMode = activeTab,
                            hasUnsavedChanges = hasUnsavedChanges,
                            onSelectMode = ::selectEditorMode,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 14.dp)
                        )
                    }
                }
            }

            // Keyboard-Docked Horizontal Auxiliary Symbol Bar (imePadding already applied on parent Column)
            AnimatedVisibility(
                visible = activeTab == EditorViewMode.EDIT && loadedSource != null && !isLoadingSource,
                enter = wikiExpandTransition(),
                exit = wikiCollapseTransition()
            ) {
                EditorQuickSymbolBar(
                    controller = editorController,
                    enabled = !isSubmitting,
                    modifier = Modifier.navigationBarsPadding()
                )
            }
        }
    }

    // 1. Edit Summary Dialog (also serves as blank-summary confirmation when `forceeditsummary` is enabled)
    if (showSummaryDialog) {
        var draftSummary by remember(showSummaryDialog, editSummary) { mutableStateOf(editSummary) }
        var draftMinor by remember(showSummaryDialog, isMinorEdit) { mutableStateOf(isMinorEdit) }
        var draftWatch by remember(showSummaryDialog, watchThisPage) { mutableStateOf(watchThisPage) }
        val isBlankSummaryGuard = pendingBlankSummaryPublish
        AlertDialog(
            onDismissRequest = {
                showSummaryDialog = false
                pendingBlankSummaryPublish = false
            },
            icon = {
                Icon(
                    imageVector = if (isBlankSummaryGuard) Icons.Rounded.WarningAmber else Icons.Rounded.EditNote,
                    contentDescription = null,
                    tint = if (isBlankSummaryGuard) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    text = if (isBlankSummaryGuard) "尚未填写编辑摘要" else "编辑摘要与属性",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (isBlankSummaryGuard) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "当前已开启空白编辑摘要提醒，建议简述本次修改后再发布。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = draftSummary,
                        onValueChange = { if (it.length <= 200) draftSummary = it },
                        label = { Text("编辑摘要") },
                        placeholder = { Text("简述本次修改") },
                        singleLine = false,
                        maxLines = 3,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        QuickSummaryPresets.forEach { preset ->
                            FilterChip(
                                selected = draftSummary == preset,
                                onClick = { draftSummary = preset },
                                label = {
                                    Text(
                                        text = preset,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }
                    }
                    Surface(
                        onClick = { draftMinor = !draftMinor },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = draftMinor,
                                onCheckedChange = { draftMinor = it }
                            )
                            Text(
                                text = "标记为小编辑",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Surface(
                        onClick = { draftWatch = !draftWatch },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = draftWatch,
                                onCheckedChange = { draftWatch = it }
                            )
                            Text(
                                text = "监视此页面",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleanedSummary = draftSummary.trim()
                        editSummary = cleanedSummary
                        if (draftMinor != isMinorEdit) {
                            userTouchedMinor = true
                        }
                        isMinorEdit = draftMinor
                        if (draftWatch != watchThisPage) {
                            userTouchedWatch = true
                        }
                        watchThisPage = draftWatch
                        val publishNow = pendingBlankSummaryPublish
                        showSummaryDialog = false
                        pendingBlankSummaryPublish = false
                        if (publishNow) {
                            performSubmit(
                                captchaAnswer = null,
                                overrideSummary = cleanedSummary,
                                overrideMinor = draftMinor,
                                overrideWatch = draftWatch
                            )
                        }
                    },
                    shape = CircleShape
                ) {
                    Text(
                        when {
                            !isBlankSummaryGuard -> "确定"
                            draftSummary.isNotBlank() -> "填写并发布"
                            else -> "仍要发布"
                        }
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showSummaryDialog = false
                        pendingBlankSummaryPublish = false
                    }
                ) {
                    Text("取消")
                }
            }
        )
    }

    // 2. ConfirmEdit / QuestyCaptcha Native MD3E Dialog
    val captcha = pendingCaptcha
    if (captcha != null) {
        AlertDialog(
            onDismissRequest = { if (!isSubmitting) pendingCaptcha = null },
            icon = {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(MaterialShapes.SoftBurst.toShape())
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
            },
            title = {
                Text(
                    text = "THBWiki 安全验证",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = captcha.question,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 22.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!captcha.imageUrl.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            AsyncImage(
                                model = captcha.imageUrl,
                                contentDescription = "验证图片",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(72.dp)
                                    .padding(8.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = captchaInput,
                        onValueChange = { captchaInput = it },
                        enabled = !isSubmitting,
                        singleLine = true,
                        label = { Text("请输入验证答案") },
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (captchaInput.isNotBlank() && !isSubmitting) {
                                    performSubmit(EditorCaptchaAnswer(captcha.id, captchaInput))
                                }
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        performSubmit(EditorCaptchaAnswer(captcha.id, captchaInput))
                    },
                    enabled = captchaInput.isNotBlank() && !isSubmitting,
                    shape = CircleShape
                ) {
                    Text(if (isSubmitting) "验证中…" else "提交验证")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingCaptcha = null },
                    enabled = !isSubmitting
                ) {
                    Text("取消")
                }
            }
        )
    }

    // 3. Unsaved Changes Exit Guard Dialog (保存草稿 / 放弃改动 / 继续编辑)
    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Drafts,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    text = "离开编辑页面？",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Text(
                    text = "当前还有未发布的 Wikitext 修改。你可以保存为本地草稿以便下次继续编辑，或放弃本次改动。",
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardDialog = false
                        saveDraftManually(showFeedback = false) {
                            Toast.makeText(context, "草稿已保存", Toast.LENGTH_SHORT).show()
                            onClose()
                        }
                    },
                    shape = CircleShape
                ) {
                    Text("保存草稿")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            showDiscardDialog = false
                            val src = loadedSource
                            scope.launch {
                                runCatching {
                                    repository.editor.deleteDraft(
                                        src?.title ?: activeRequest.title,
                                        src?.section ?: activeRequest.section
                                    )
                                }
                                onClose()
                            }
                        },
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text("放弃改动")
                    }
                    TextButton(onClick = { showDiscardDialog = false }) {
                        Text("继续编辑")
                    }
                }
            }
        )
    }

    // 6. Scope Switcher Bottom Sheet (Full page vs Lead vs Sections)
    if (showScopeSwitcherSheet) {
        ModalBottomSheet(
            onDismissRequest = { showScopeSwitcherSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
            ) {
                Text(
                    text = "切换编辑范围",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 14.dp)
                )
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    val scopeOptions = buildList {
                        add(Triple<String?, String?, String>(null, null, "整页编辑"))
                        add(Triple<String?, String?, String>("0", "导语", "导语（第 0 节）"))
                        activeRequest.availableSections.forEach { sec ->
                            val secNum = sec.index.toIntOrNull()
                            if (secNum != null && secNum > 0) {
                                add(Triple<String?, String?, String>(sec.index, sec.title, "${sec.number.ifBlank { sec.index }} ${sec.title}"))
                            }
                        }
                    }
                    itemsIndexed(scopeOptions) { idx, (secIdx, secTitle, label) ->
                        val selected = activeRequest.section == secIdx
                        SegmentedListItem(
                            selected = selected,
                            onClick = {
                                showScopeSwitcherSheet = false
                                if (!selected) {
                                    if (hasUnsavedChanges) {
                                        saveDraftManually(showFeedback = false)
                                    }
                                    activeRequest = activeRequest.copy(
                                        section = secIdx,
                                        sectionTitle = secTitle
                                    )
                                }
                            },
                            shapes = ListItemDefaults.segmentedShapes(idx, scopeOptions.size),
                            leadingContent = {
                                Icon(
                                    imageVector = if (secIdx == null) Icons.Rounded.AutoAwesome else Icons.Rounded.EditNote,
                                    contentDescription = null,
                                    tint = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(19.dp)
                                )
                            },
                            trailingContent = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "当前选中",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else null,
                            content = {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    // 7. Footnote sheet inside Live Preview
    activePreviewFootnote?.let { fn ->
        ModalBottomSheet(onDismissRequest = { activePreviewFootnote = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "参考注释 [${fn.label.ifBlank { fn.id }}]",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                if (fn.spans.isNotEmpty()) {
                    WikiRichText(
                        spans = fn.spans,
                        style = MaterialTheme.typography.bodyMedium,
                        fontScale = fontScale,
                        revealedHeimuIds = previewRevealedHeimuIds,
                        onToggleHeimu = { id ->
                            previewRevealedHeimuIds = if (id in previewRevealedHeimuIds) {
                                previewRevealedHeimuIds - id
                            } else {
                                previewRevealedHeimuIds + id
                            }
                        },
                        onWikiLinkClick = { target ->
                            scope.launch { snackbarHostState.showSnackbar("预览链接：$target") }
                        },
                        onRedLinkClick = {},
                        onExternalLinkClick = { url ->
                            scope.launch { snackbarHostState.showSnackbar("外部链接：$url") }
                        },
                        onFootnoteClick = {}
                    )
                } else {
                    Text(
                        text = fn.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // 8. Inline re-login sheet if session expired during submit
    if (showReloginSheet) {
        AuthLoginSheet(
            authRepository = repository.auth,
            contextHint = "登录态已过期，重新登录后可直接继续发布当前草稿",
            onLoginSuccess = { user ->
                submitErrorBanner = null
                Toast.makeText(context, "已重新登录为 ${user.username}，可继续发布", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showReloginSheet = false }
        )
    }

    // 9. Poetic web-editor guidance dialog for non-sandbox pages (regular users)
    if (showWebEditGuideDialog) {
        AlertDialog(
            onDismissRequest = { showWebEditGuideDialog = false },
            icon = {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            },
            title = {
                Text(
                    text = "请移步网页端落笔提交",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "词条如卷轴，一字一句皆需细细斟酌。为守护 THBWiki 的编辑规范，也为了让每一次修订都能享有网页端更完备的模板校验与编辑设施，避免因移动端工具所限而留下未尽规范的提交，客户端暂仅开放「沙盒」页面的直接提交。",
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "你依然可以在这里自在阅读源码、推敲改动并实时预览呈现效果；待心意笃定时，不妨携着修改好的源码前往网页版正式落笔。",
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (hasUnsavedChanges) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "当前修改已安全留存于本地草稿，可直接复制源码后前往网页端粘贴。",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("THBWiki Wikitext", currentWikitext))
                                Toast.makeText(context, "已复制当前源码，可在网页端直接粘贴", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("复制源码", maxLines = 1, softWrap = false)
                        }
                        Button(
                            onClick = {
                                showWebEditGuideDialog = false
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(webEditUrl)))
                                }.onFailure {
                                    Toast.makeText(context, "未能打开系统浏览器，请手动访问网页版", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("前往网页版", maxLines = 1, softWrap = false)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showWebEditGuideDialog = false }) {
                    Text("继续预览")
                }
            }
        )
    }
}

@Composable
private fun EditorQuickSymbolBar(
    controller: WikitextEditorController,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(
                thickness = 0.6.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QuickActionIconPill(
                    icon = Icons.AutoMirrored.Rounded.Undo,
                    contentDescription = "撤销",
                    enabled = enabled && controller.canUndo,
                    onClick = { controller.undo() }
                )
                QuickActionIconPill(
                    icon = Icons.AutoMirrored.Rounded.Redo,
                    contentDescription = "重做",
                    enabled = enabled && controller.canRedo,
                    onClick = { controller.redo() }
                )
                VerticalDivider(
                    thickness = 0.8.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier
                        .height(22.dp)
                        .padding(horizontal = 2.dp)
                )
                QuickWikitextSnippets.forEach { snippet ->
                    val interactionSource = remember(snippet.label) { MutableInteractionSource() }
                    Surface(
                        onClick = { controller.insertOrWrap(snippet.prefix, snippet.suffix) },
                        enabled = enabled,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            0.6.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                        ),
                        interactionSource = interactionSource,
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .expressivePressMotion(interactionSource, pressedScale = 0.94f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = snippet.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionIconPill(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember(contentDescription) { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (enabled) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)
        },
        interactionSource = interactionSource,
        modifier = Modifier
            .size(34.dp)
            .expressivePressMotion(interactionSource, pressedScale = 0.92f)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                },
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun EditorNativePreviewPane(
    title: String,
    wikitext: String,
    previewResult: EditorPreviewResult?,
    isLoading: Boolean,
    errorMessage: String?,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onRefreshPreview: () -> Unit,
    onFootnoteClick: (String) -> Unit,
    onLinkNotice: (String) -> Unit
) {
    val dslDialogue = remember(wikitext) {
        if (WikiDslParsers.isDialogueDsl(wikitext)) WikiDslParsers.parseDialogue(title, wikitext) else null
    }
    val dslLyrics = remember(wikitext) {
        if (dslDialogue == null && WikiDslParsers.isLyricsDsl(wikitext)) WikiDslParsers.parseLyrics(title, wikitext) else null
    }
    val dslOmake = remember(wikitext) {
        if (dslDialogue == null && dslLyrics == null && WikiDslParsers.isOmakeDsl(wikitext)) {
            WikiDslParsers.parseOmake(title, wikitext)
        } else null
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "preview_toolbar") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Preview,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "实时预览",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    AssistChip(
                        onClick = onRefreshPreview,
                        enabled = !isLoading,
                        label = { Text("刷新") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            item(key = "preview_error") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "实时预览请求失败",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        FilledTonalButton(
                            onClick = onRefreshPreview,
                            shape = CircleShape
                        ) {
                            Text("重试预览")
                        }
                    }
                }
            }
        }

        when {
            dslDialogue != null -> {
                item(key = "preview_dsl_dialogue") {
                    DialogueReaderContent(doc = dslDialogue, fontScale = fontScale)
                }
            }

            dslLyrics != null -> {
                item(key = "preview_dsl_lyrics") {
                    LyricsReaderContent(doc = dslLyrics, fontScale = fontScale)
                }
            }

            dslOmake != null -> {
                item(key = "preview_dsl_omake") {
                    OmakeReaderContent(doc = dslOmake, fontScale = fontScale)
                }
            }

            previewResult != null && previewResult.blocks.isNotEmpty() -> {
                itemsIndexed(
                    items = previewResult.blocks,
                    key = { idx, _ -> "preview_blk_$idx" },
                    contentType = { _, blk -> blk::class }
                ) { _, block ->
                    WikiBlockView(
                        block = block,
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onLinkNotice,
                        onRedLinkClick = { target -> onLinkNotice("待创建词条：$target") },
                        onExternalLinkClick = onLinkNotice,
                        onFootnoteClick = onFootnoteClick,
                        onImageClick = { img -> onLinkNotice("图片预览：${img.caption.ifBlank { img.fullUrl }}") }
                    )
                }
            }

            !isLoading && errorMessage.isNullOrBlank() -> {
                item(key = "preview_empty") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (wikitext.isBlank()) "暂无内容" else "暂无可预览内容",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorDiffPane(
    diffResult: WikitextDiffResult,
    isDark: Boolean,
    onCopyLine: (String) -> Unit
) {
    if (!diffResult.hasChanges) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .padding(bottom = 84.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(MaterialShapes.Cookie9Sided.toShape())
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Text(
                    text = "暂无改动",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        return
    }

    val addedBg = if (isDark) {
        lerp(MaterialTheme.colorScheme.tertiaryContainer, Color(0xFF163826), 0.55f)
    } else {
        lerp(MaterialTheme.colorScheme.tertiaryContainer, Color(0xFFE3F6E8), 0.65f)
    }
    val addedText = if (isDark) Color(0xFFBFF5CF) else Color(0xFF0E4A24)
    val addedPrefixBg = if (isDark) Color(0xFF215A38) else Color(0xFFC2EACD)

    val removedBg = MaterialTheme.colorScheme.errorContainer.copy(alpha = if (isDark) 0.72f else 0.85f)
    val removedText = MaterialTheme.colorScheme.onErrorContainer
    val removedPrefixBg = MaterialTheme.colorScheme.error.copy(alpha = if (isDark) 0.34f else 0.18f)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Compact single-line diff stats header
        item(key = "diff_summary_card") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "${diffResult.hunks.size} 处改动",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            shape = CircleShape,
                            color = addedPrefixBg
                        ) {
                            Text(
                                text = "+${diffResult.addedCount}",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                ),
                                color = addedText,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = removedPrefixBg
                        ) {
                            Text(
                                text = "-${diffResult.removedCount}",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                ),
                                color = removedText,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }

        items(
            items = diffResult.hunks,
            key = { hunk -> "${hunk.oldStart}_${hunk.newStart}_${hunk.lines.size}" }
        ) { hunk ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
            ) {
                // Hunk range pill
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier.padding(bottom = 4.dp)
                ) {
                    Text(
                        text = hunk.headerLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }

                // Official MD3E SegmentedListItem group per diff hunk
                hunk.lines.forEachIndexed { idx, diffLine ->
                    val (rowBg, rowFg, sign, signBg) = when (diffLine.type) {
                        DiffLineType.ADDED -> Quad(addedBg, addedText, "+", addedPrefixBg)
                        DiffLineType.REMOVED -> Quad(removedBg, removedText, "-", removedPrefixBg)
                        DiffLineType.CONTEXT -> Quad(
                            MaterialTheme.colorScheme.surfaceContainerLow,
                            MaterialTheme.colorScheme.onSurfaceVariant,
                            " ",
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    }
                    val lineNumLabel = when (diffLine.type) {
                        DiffLineType.ADDED -> diffLine.newLineNumber?.toString().orEmpty()
                        DiffLineType.REMOVED -> diffLine.oldLineNumber?.toString().orEmpty()
                        DiffLineType.CONTEXT -> (diffLine.newLineNumber ?: diffLine.oldLineNumber)?.toString().orEmpty()
                    }

                    SegmentedListItem(
                        onClick = { onCopyLine(diffLine.text) },
                        shapes = ListItemDefaults.segmentedShapes(
                            index = idx,
                            count = hunk.lines.size
                        ),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = rowBg,
                            contentColor = rowFg
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                        leadingContent = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = lineNumLabel.padStart(3, ' '),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp
                                    ),
                                    color = rowFg.copy(alpha = 0.68f),
                                    modifier = Modifier.width(26.dp)
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = signBg
                                ) {
                                    Text(
                                        text = sign,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.ExtraBold
                                        ),
                                        color = rowFg,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        },
                        content = {
                            Text(
                                text = diffLine.text.ifEmpty { " " },
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 19.sp,
                                    fontWeight = if (diffLine.type == DiffLineType.CONTEXT) {
                                        FontWeight.Normal
                                    } else {
                                        FontWeight.Medium
                                    }
                                ),
                                color = rowFg
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorSlimStatusBar(
    charCount: Int,
    lineCount: Int,
    utf8Bytes: Int,
    cursorLine: Int,
    cursorColumn: Int,
    editSummary: String,
    draftSaved: Boolean,
    enabled: Boolean,
    onClickSummary: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.62f))
            .padding(horizontal = 16.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "${charCount}字 · ${lineCount}行 · ${formatByteSize(utf8Bytes)} · $cursorLine:$cursorColumn",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontFamily = FontFamily.Monospace
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        val summaryLabel = when {
            editSummary.isNotBlank() -> "摘要：$editSummary"
            draftSaved -> "已存 · 添加摘要…"
            else -> "添加摘要…"
        }
        Text(
            text = summaryLabel,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = if (editSummary.isNotBlank()) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = if (editSummary.isNotBlank() || draftSaved) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .widthIn(max = 152.dp)
                .clip(CircleShape)
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = "填写编辑摘要",
                    onClick = onClickSummary
                )
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

private fun compactScopeBadgeLabel(request: ArticleEditRequest): String = when {
    request.isFullPage -> "整页编辑"
    request.section == "0" -> "导语（第 0 节）"
    !request.sectionTitle.isNullOrBlank() -> "§${request.section} ${request.sectionTitle}"
    else -> "第 ${request.section} 节"
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun EditorLoadErrorView(
    errorText: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(MaterialShapes.SoftBurst.toShape())
                    .background(MaterialTheme.colorScheme.errorContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                color = MaterialTheme.colorScheme.onSurface
            )
            FilledTonalButton(
                onClick = onRetry,
                shape = CircleShape
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("重新加载源码")
            }
        }
    }
}

private fun formatByteSize(bytes: Int): String = when {
    bytes < 1024 -> "${bytes} B"
    bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
    else -> String.format(Locale.US, "%.2f MB", bytes / (1024f * 1024f))
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
