package cc.thbwiki.reader.ui.components.article

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.editor.CategorySuggestion
import cc.thbwiki.reader.data.editor.EditSubmissionDecision
import cc.thbwiki.reader.data.editor.EditSubmitOutcome
import cc.thbwiki.reader.data.editor.EditorCaptchaAnswer
import cc.thbwiki.reader.data.editor.EditorCaptchaChallenge
import cc.thbwiki.reader.data.editor.HotCatCategoryCheckResult
import cc.thbwiki.reader.data.editor.HotCatEditableCategory
import cc.thbwiki.reader.data.editor.HotCatEngine
import cc.thbwiki.reader.data.editor.HotCatOperation
import cc.thbwiki.reader.data.editor.HotCatPageSession
import cc.thbwiki.reader.data.editor.HotCatRepository
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.ui.screens.EditorCaptchaDialog
import cc.thbwiki.reader.ui.screens.EditorWebEditGuideDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Native Material 3 Expressive HotCat category quick-edit sheet.
 *
 * Strictly distinguishes source-direct categories (editable/removable) from template-transcluded
 * categories (read-only), supports live category autocomplete + red-link/redirect prechecks,
 * batched edit queuing, and full submission routing through [HotCatRepository] + [EditSubmissionPolicy].
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HotCatCategorySheet(
    articleTitle: String,
    renderedVisibleCategories: List<String>,
    renderedHiddenCategories: List<String>,
    hotCatRepository: HotCatRepository,
    isLoggedIn: Boolean,
    onRequestLogin: () -> Unit,
    onEditPublished: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    var reloadSeq by remember(articleTitle) { mutableIntStateOf(0) }
    var isLoadingSession by remember(articleTitle) { mutableStateOf(true) }
    var loadError by remember(articleTitle) { mutableStateOf<String?>(null) }
    var session by remember(articleTitle) { mutableStateOf<HotCatPageSession?>(null) }

    val stagedOps = remember(articleTitle) { mutableStateListOf<HotCatOperation>() }
    var customSummary by remember(articleTitle) { mutableStateOf("") }
    var userEditedSummary by remember(articleTitle) { mutableStateOf(false) }
    var isMinorEdit by remember(articleTitle) { mutableStateOf(true) }

    // Add-category composer state
    var addQuery by remember(articleTitle) { mutableStateOf("") }
    var addSortKey by remember(articleTitle) { mutableStateOf("") }
    var showSortKeyField by remember(articleTitle) { mutableStateOf(false) }
    var addSuggestions by remember(articleTitle) { mutableStateOf<List<CategorySuggestion>>(emptyList()) }
    var isSearchingSuggestions by remember(articleTitle) { mutableStateOf(false) }
    var addCategoryCheck by remember(articleTitle) { mutableStateOf<HotCatCategoryCheckResult?>(null) }
    var isCheckingCategory by remember(articleTitle) { mutableStateOf(false) }
    var inlineNotice by remember(articleTitle) { mutableStateOf<String?>(null) }

    // Edit/Replace existing category dialog target
    var editingCategoryTarget by remember(articleTitle) { mutableStateOf<HotCatEditableCategory?>(null) }

    // Submission state
    var isSubmitting by remember(articleTitle) { mutableStateOf(false) }
    var submitErrorBanner by remember(articleTitle) { mutableStateOf<String?>(null) }
    var isConflictError by remember(articleTitle) { mutableStateOf(false) }
    var pendingCaptcha by remember(articleTitle) { mutableStateOf<EditorCaptchaChallenge?>(null) }
    var captchaInput by remember(articleTitle) { mutableStateOf("") }
    var webGuidePayload by remember(articleTitle) { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(articleTitle, reloadSeq) {
        isLoadingSession = true
        loadError = null
        submitErrorBanner = null
        isConflictError = false
        try {
            val loaded = hotCatRepository.loadPageCategoriesSession(
                title = articleTitle,
                renderedVisibleCategories = renderedVisibleCategories,
                renderedHiddenCategories = renderedHiddenCategories
            )
            session = loaded
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val friendly = NetworkErrorFormatter.format(e, "页面分类源码")
            loadError = friendly.toCompactMessage()
        } finally {
            isLoadingSession = false
        }
    }

    // Live autocomplete for "Add Category"
    LaunchedEffect(addQuery) {
        val clean = HotCatEngine.stripCategoryNamespacePrefix(addQuery)
        if (clean.isEmpty()) {
            addSuggestions = emptyList()
            isSearchingSuggestions = false
            return@LaunchedEffect
        }
        isSearchingSuggestions = true
        delay(220L)
        addSuggestions = try {
            hotCatRepository.searchCategories(clean, limit = 10)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
        isSearchingSuggestions = false
    }

    // Existence / redirect check for "Add Category"
    LaunchedEffect(addQuery) {
        val clean = HotCatEngine.stripCategoryNamespacePrefix(addQuery)
        if (clean.isEmpty()) {
            addCategoryCheck = null
            isCheckingCategory = false
            return@LaunchedEffect
        }
        isCheckingCategory = true
        delay(340L)
        addCategoryCheck = try {
            hotCatRepository.checkCategoryStatus(clean)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        isCheckingCategory = false
    }

    val activeSession = session
    val stagedApplyResult = remember(activeSession, stagedOps.toList()) {
        val s = activeSession ?: return@remember null
        val hiddenSet = buildSet {
            s.analysis.editableCategories.filter { it.isHidden }.forEach { add(it.name) }
            s.analysis.templateCategories.filter { it.isHidden }.forEach { add(it.name) }
        }
        HotCatEngine.applyCategoryOperations(
            wikitext = s.loadedSource.wikitext,
            operations = stagedOps.toList(),
            hiddenCategories = hiddenSet
        )
    }

    val autoSummary = stagedApplyResult?.editSummary.orEmpty()
    LaunchedEffect(autoSummary, userEditedSummary) {
        if (!userEditedSummary) {
            customSummary = autoSummary
        }
    }

    // Compute live category keys already present (after applying staged ops) to guard against duplicates
    val currentEffectiveKeys = remember(stagedApplyResult, activeSession) {
        val text = stagedApplyResult?.updatedWikitext ?: activeSession?.loadedSource?.wikitext.orEmpty()
        buildSet {
            HotCatEngine.findCategoryMatches(text).forEach { add(it.canonicalKey) }
            activeSession?.analysis?.templateCategories?.forEach { add(it.canonicalKey) }
        }
    }

    fun stageOperation(op: HotCatOperation) {
        inlineNotice = null
        submitErrorBanner = null
        when (op) {
            is HotCatOperation.Add -> {
                val clean = HotCatEngine.stripCategoryNamespacePrefix(op.categoryName)
                if (clean.isEmpty()) return
                val key = HotCatEngine.canonicalComparisonKey(clean)
                if (key in currentEffectiveKeys) {
                    inlineNotice = "分类「$clean」已存在于当前页面"
                    return
                }
                val normalizedOp = HotCatOperation.Add(
                    categoryName = clean,
                    sortKey = op.sortKey?.takeIf { it.isNotEmpty() }
                )
                stagedOps.add(normalizedOp)
                addQuery = ""
                addSortKey = ""
                addCategoryCheck = null
            }

            is HotCatOperation.Remove -> {
                val key = HotCatEngine.canonicalComparisonKey(op.categoryName)
                // If this was added in the current staging queue, simply cancel the Add
                val addedIdx = stagedOps.indexOfLast {
                    it is HotCatOperation.Add && HotCatEngine.canonicalComparisonKey(it.categoryName) == key
                }
                if (addedIdx >= 0) {
                    stagedOps.removeAt(addedIdx)
                } else {
                    stagedOps.removeAll {
                        (it is HotCatOperation.Replace && HotCatEngine.canonicalComparisonKey(it.oldCategoryName) == key) ||
                            (it is HotCatOperation.ChangeSortKey && HotCatEngine.canonicalComparisonKey(it.categoryName) == key) ||
                            (it is HotCatOperation.Remove && HotCatEngine.canonicalComparisonKey(it.categoryName) == key)
                    }
                    stagedOps.add(op)
                }
            }

            is HotCatOperation.Replace -> {
                val oldKey = HotCatEngine.canonicalComparisonKey(op.oldCategoryName)
                val newKey = HotCatEngine.canonicalComparisonKey(op.newCategoryName)
                if (newKey != oldKey && newKey in currentEffectiveKeys) {
                    inlineNotice = "目标分类「${op.newCategoryName}」已存在于当前页面"
                    return
                }
                stagedOps.removeAll {
                    (it is HotCatOperation.Replace && HotCatEngine.canonicalComparisonKey(it.oldCategoryName) == oldKey) ||
                        (it is HotCatOperation.ChangeSortKey && HotCatEngine.canonicalComparisonKey(it.categoryName) == oldKey) ||
                        (it is HotCatOperation.Remove && HotCatEngine.canonicalComparisonKey(it.categoryName) == oldKey)
                }
                stagedOps.add(op)
            }

            is HotCatOperation.ChangeSortKey -> {
                val key = HotCatEngine.canonicalComparisonKey(op.categoryName)
                stagedOps.removeAll {
                    (it is HotCatOperation.ChangeSortKey && HotCatEngine.canonicalComparisonKey(it.categoryName) == key) ||
                        (it is HotCatOperation.Remove && HotCatEngine.canonicalComparisonKey(it.categoryName) == key)
                }
                stagedOps.add(op)
            }
        }
    }

    fun performSubmit(captchaAnswer: EditorCaptchaAnswer? = null) {
        val currentSession = activeSession ?: return
        val result = stagedApplyResult ?: return
        if (isSubmitting || !result.hasChanges) return
        if (!isLoggedIn) {
            onRequestLogin()
            return
        }
        val effectiveDecision = hotCatRepository.evaluateSubmissionPolicy(currentSession.loadedSource.title)
        val effectiveSummary = customSummary.trim().ifBlank { result.editSummary }
        if (effectiveDecision is EditSubmissionDecision.WebOnlyRestricted) {
            webGuidePayload = result.updatedWikitext to effectiveDecision.webEditUrl
            return
        }

        scope.launch {
            isSubmitting = true
            submitErrorBanner = null
            isConflictError = false
            val submitResult = hotCatRepository.submitCategoryEdit(
                session = currentSession,
                operations = stagedOps.toList(),
                customSummary = effectiveSummary,
                minor = isMinorEdit,
                captchaAnswer = captchaAnswer
            )
            isSubmitting = false
            when (val outcome = submitResult.outcome) {
                is EditSubmitOutcome.Success -> {
                    pendingCaptcha = null
                    captchaInput = ""
                    Toast.makeText(
                        context,
                        if (outcome.noChange) "分类无实质变动" else "分类已更新并保存",
                        Toast.LENGTH_SHORT
                    ).show()
                    onEditPublished()
                    onDismiss()
                }

                is EditSubmitOutcome.CaptchaRequired -> {
                    captchaInput = ""
                    pendingCaptcha = outcome.challenge
                }

                is EditSubmitOutcome.RestrictedToWebEditor -> {
                    webGuidePayload = submitResult.updatedWikitext to outcome.webEditUrl
                }

                is EditSubmitOutcome.SessionExpired -> {
                    submitErrorBanner = outcome.message
                }

                is EditSubmitOutcome.EditConflict -> {
                    isConflictError = true
                    submitErrorBanner = outcome.message
                }

                is EditSubmitOutcome.BlockedByAbuseFilter -> {
                    submitErrorBanner = outcome.warningMessage
                }

                is EditSubmitOutcome.BlockedBySpamBlacklist -> {
                    submitErrorBanner = outcome.message
                }

                is EditSubmitOutcome.ArticleAlreadyExists -> {
                    submitErrorBanner = outcome.message
                }

                is EditSubmitOutcome.Failure -> {
                    submitErrorBanner = outcome.message
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Category,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "编辑分类",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = articleTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (stagedOps.isNotEmpty()) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = "待提交 ${stagedOps.size} 项",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                IconButton(
                    onClick = { if (!isSubmitting) onDismiss() },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            when {
                isLoadingSession -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.6.dp)
                            Text(
                                text = "加载分类中…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                loadError != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            text = loadError ?: "源码加载失败",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FilledTonalButton(onClick = { reloadSeq += 1 }) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("重新加载")
                        }
                    }
                }

                activeSession != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 540.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (!isLoggedIn) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "未登录，仅可预览改动",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = onRequestLogin,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text("登录")
                                    }
                                }
                            }
                        }

                        // 1. Editable source-direct categories + staged additions
                        val sourceCats = activeSession.analysis.editableCategories
                        val stagedAdds = stagedOps.filterIsInstance<HotCatOperation.Add>()

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "页面分类 (${sourceCats.size})",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )

                            if (sourceCats.isEmpty() && stagedAdds.isEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "暂无源码直写分类",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                            } else {
                                sourceCats.forEach { cat ->
                                    val removeOp = stagedOps.firstOrNull {
                                        it is HotCatOperation.Remove &&
                                            HotCatEngine.canonicalComparisonKey(it.categoryName) == cat.canonicalKey
                                    }
                                    val replaceOp = stagedOps.filterIsInstance<HotCatOperation.Replace>().firstOrNull {
                                        HotCatEngine.canonicalComparisonKey(it.oldCategoryName) == cat.canonicalKey
                                    }
                                    val sortOp = stagedOps.filterIsInstance<HotCatOperation.ChangeSortKey>().firstOrNull {
                                        HotCatEngine.canonicalComparisonKey(it.categoryName) == cat.canonicalKey
                                    }
                                    EditableCategoryRow(
                                        category = cat,
                                        pendingRemove = removeOp != null,
                                        pendingReplace = replaceOp,
                                        pendingSortKey = sortOp,
                                        enabled = !isSubmitting,
                                        onEdit = { editingCategoryTarget = cat },
                                        onRemove = { stageOperation(HotCatOperation.Remove(cat.name)) },
                                        onRevert = {
                                            stagedOps.removeAll { op ->
                                                (op is HotCatOperation.Remove && HotCatEngine.canonicalComparisonKey(op.categoryName) == cat.canonicalKey) ||
                                                    (op is HotCatOperation.Replace && HotCatEngine.canonicalComparisonKey(op.oldCategoryName) == cat.canonicalKey) ||
                                                    (op is HotCatOperation.ChangeSortKey && HotCatEngine.canonicalComparisonKey(op.categoryName) == cat.canonicalKey)
                                            }
                                        }
                                    )
                                }

                                stagedAdds.forEach { addOp ->
                                    StagedAddCategoryRow(
                                        addOp = addOp,
                                        enabled = !isSubmitting,
                                        onRevert = { stagedOps.remove(addOp) }
                                    )
                                }
                            }
                        }

                        // 2. Read-only template-transcluded categories
                        val tplCats = activeSession.analysis.templateCategories
                        if (tplCats.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "模板引入 · 只读 (${tplCats.size})",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    tplCats.forEach { tCat ->
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            border = BorderStroke(
                                                0.6.dp,
                                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                            )
                                        ) {
                                            Text(
                                                text = if (tCat.isHidden) "${tCat.name} (隐藏)" else tCat.name,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                        // 3. Add Category composer with autocomplete + existence/redirect precheck
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "添加分类",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { showSortKeyField = !showSortKeyField },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (showSortKeyField) "收起排序键" else "+ 可选排序键",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = addQuery,
                                    onValueChange = {
                                        addQuery = it
                                        inlineNotice = null
                                    },
                                    enabled = !isSubmitting,
                                    singleLine = true,
                                    label = { Text("分类名称") },
                                    placeholder = { Text("输入分类名，实时联想…") },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                    ),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            val clean = HotCatEngine.stripCategoryNamespacePrefix(addQuery)
                                            if (clean.isNotEmpty()) {
                                                val targetName = addCategoryCheck?.takeIf { it.isRedirect }?.resolvedName ?: clean
                                                stageOperation(
                                                    HotCatOperation.Add(
                                                        categoryName = targetName,
                                                        sortKey = addSortKey.takeIf { showSortKeyField && it.isNotEmpty() }
                                                    )
                                                )
                                            }
                                        }
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                FilledTonalButton(
                                    onClick = {
                                        val clean = HotCatEngine.stripCategoryNamespacePrefix(addQuery)
                                        if (clean.isNotEmpty()) {
                                            val targetName = addCategoryCheck?.takeIf { it.isRedirect }?.resolvedName ?: clean
                                            stageOperation(
                                                HotCatOperation.Add(
                                                    categoryName = targetName,
                                                    sortKey = addSortKey.takeIf { showSortKeyField && it.isNotEmpty() }
                                                )
                                            )
                                        }
                                    },
                                    enabled = !isSubmitting && HotCatEngine.stripCategoryNamespacePrefix(addQuery).isNotEmpty(),
                                    shape = CircleShape
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("添加")
                                }
                            }

                            AnimatedVisibility(visible = showSortKeyField) {
                                OutlinedTextField(
                                    value = addSortKey,
                                    onValueChange = { addSortKey = it },
                                    enabled = !isSubmitting,
                                    singleLine = true,
                                    label = { Text("排序键（可选，例如：* 或 博丽）") },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            // Existence / Redirect precheck banner
                            CategoryStatusBanner(
                                query = addQuery,
                                isChecking = isCheckingCategory,
                                checkResult = addCategoryCheck,
                                onUseResolvedRedirect = { resolved -> addQuery = resolved }
                            )

                            inlineNotice?.let { msg ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            // Autocomplete candidates
                            if (isSearchingSuggestions && addSuggestions.isEmpty()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 1.6.dp)
                                    Text(
                                        text = "检索分类建议…",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else if (addSuggestions.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    addSuggestions.forEach { suggestion ->
                                        val alreadyPresent = HotCatEngine.canonicalComparisonKey(suggestion.name) in currentEffectiveKeys
                                        Surface(
                                            onClick = {
                                                if (!alreadyPresent && !isSubmitting) {
                                                    addQuery = suggestion.name
                                                }
                                            },
                                            shape = CircleShape,
                                            color = if (alreadyPresent) {
                                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            },
                                            border = BorderStroke(
                                                0.6.dp,
                                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                            )
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(
                                                    text = suggestion.name,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (alreadyPresent) {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurface
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                suggestion.size?.let { count ->
                                                    Text(
                                                        text = "($count)",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 4. Staged Summary & Commit Area
                        if (stagedApplyResult != null && stagedApplyResult.hasChanges) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "编辑摘要",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                OutlinedTextField(
                                    value = customSummary,
                                    onValueChange = {
                                        if (it.length <= HotCatEngine.MAX_SUMMARY_LENGTH) {
                                            userEditedSummary = true
                                            customSummary = it
                                        }
                                    },
                                    enabled = !isSubmitting,
                                    singleLine = false,
                                    maxLines = 2,
                                    label = { Text("编辑摘要") },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = !isSubmitting) { isMinorEdit = !isMinorEdit }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Checkbox(
                                        checked = isMinorEdit,
                                        onCheckedChange = { if (!isSubmitting) isMinorEdit = it }
                                    )
                                    Text(
                                        text = "标记为小编辑",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(Modifier.weight(1f))
                                    if (activeSession.submissionDecision is EditSubmissionDecision.WebOnlyRestricted) {
                                        Text(
                                            text = "非沙盒页需网页提交",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        // Submission error banner
                        submitErrorBanner?.let { errText ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.8f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = errText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    if (isConflictError) {
                                        TextButton(
                                            onClick = { reloadSeq += 1 },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Text("重新拉取最新源码")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Bottom Action Bar
                    if (stagedApplyResult != null && stagedApplyResult.hasChanges) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = {
                                    stagedOps.clear()
                                    userEditedSummary = false
                                    submitErrorBanner = null
                                },
                                enabled = !isSubmitting
                            ) {
                                Text("清空暂存")
                            }
                            Spacer(Modifier.weight(1f))
                            Button(
                                onClick = { performSubmit(captchaAnswer = null) },
                                enabled = !isSubmitting,
                                shape = CircleShape
                            ) {
                                if (isSubmitting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("提交中…")
                                } else {
                                    Text("保存修改")
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.height(14.dp))
                    }
                }
            }
        }
    }

    // Sub-dialog: Replace / Change SortKey for an existing source-direct category
    editingCategoryTarget?.let { target ->
        HotCatEditCategoryDialog(
            category = target,
            hotCatRepository = hotCatRepository,
            onDismiss = { editingCategoryTarget = null },
            onConfirm = { newName, newSortKey ->
                editingCategoryTarget = null
                val cleanNew = HotCatEngine.stripCategoryNamespacePrefix(newName)
                if (cleanNew.isEmpty()) return@HotCatEditCategoryDialog
                val oldKey = target.canonicalKey
                val newKey = HotCatEngine.canonicalComparisonKey(cleanNew)
                val normalizedSort = newSortKey
                if (oldKey == newKey) {
                    stageOperation(
                        HotCatOperation.ChangeSortKey(
                            categoryName = target.name,
                            newSortKey = normalizedSort
                        )
                    )
                } else {
                    stageOperation(
                        HotCatOperation.Replace(
                            oldCategoryName = target.name,
                            newCategoryName = cleanNew,
                            newSortKey = normalizedSort,
                            preserveOriginalSortKey = normalizedSort == null
                        )
                    )
                }
            }
        )
    }

    // Captcha dialog on QuestyCaptcha / ConfirmEdit challenge
    pendingCaptcha?.let { captcha ->
        EditorCaptchaDialog(
            captcha = captcha,
            captchaInput = captchaInput,
            onCaptchaInputChange = { captchaInput = it },
            isSubmitting = isSubmitting,
            onDismiss = { pendingCaptcha = null },
            onSubmitAnswer = { answer -> performSubmit(captchaAnswer = answer) }
        )
    }

    // Web editor guidance dialog when EditSubmissionPolicy restricts regular user on non-sandbox page
    webGuidePayload?.let { (updatedWikitext, webEditUrl) ->
        EditorWebEditGuideDialog(
            context = context,
            hasUnsavedChanges = true,
            currentWikitext = updatedWikitext,
            webEditUrl = webEditUrl,
            onDismiss = { webGuidePayload = null }
        )
    }
}

@Composable
private fun EditableCategoryRow(
    category: HotCatEditableCategory,
    pendingRemove: Boolean,
    pendingReplace: HotCatOperation.Replace?,
    pendingSortKey: HotCatOperation.ChangeSortKey?,
    enabled: Boolean,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onRevert: () -> Unit
) {
    val isModified = pendingRemove || pendingReplace != null || pendingSortKey != null
    val containerColor = when {
        pendingRemove -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
        pendingReplace != null || pendingSortKey != null -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(
            0.6.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                when {
                    pendingRemove -> {
                        Text(
                            text = category.name,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                textDecoration = TextDecoration.LineThrough
                            ),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "待移除${if (category.occurrenceCount > 1) "（源码重复 ${category.occurrenceCount} 处将一并清理）" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }

                    pendingReplace != null -> {
                        Text(
                            text = "${category.name} → ${pendingReplace.newCategoryName}",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val skLabel = pendingReplace.newSortKey?.let { "|$it" }.orEmpty()
                        Text(
                            text = "待替换$skLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }

                    pendingSortKey != null -> {
                        Text(
                            text = category.name,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = pendingSortKey.newSortKey?.let { "排序键 → |$it" } ?: "移除排序键",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }

                    else -> {
                        Text(
                            text = category.name,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val metaParts = buildList {
                            category.sortKey?.let { add("排序键: |$it") }
                            if (category.isHidden) add("隐藏分类")
                            if (category.occurrenceCount > 1) add("重复 ${category.occurrenceCount} 处")
                        }
                        if (metaParts.isNotEmpty()) {
                            Text(
                                text = metaParts.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (isModified) {
                IconButton(
                    onClick = onRevert,
                    enabled = enabled,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = "撤销此项修改",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            } else {
                IconButton(
                    onClick = onEdit,
                    enabled = enabled,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "修改或调整排序键",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
                IconButton(
                    onClick = onRemove,
                    enabled = enabled,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "移除分类",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StagedAddCategoryRow(
    addOp: HotCatOperation.Add,
    enabled: Boolean,
    onRevert: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.58f),
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(17.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = addOp.categoryName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = addOp.sortKey?.let { "待添加 · 排序键: |$it" } ?: "待添加",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            IconButton(
                onClick = onRevert,
                enabled = enabled,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Undo,
                    contentDescription = "移除暂存项",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun CategoryStatusBanner(
    query: String,
    isChecking: Boolean,
    checkResult: HotCatCategoryCheckResult?,
    onUseResolvedRedirect: (String) -> Unit
) {
    val clean = HotCatEngine.stripCategoryNamespacePrefix(query)
    if (clean.isEmpty()) return

    if (isChecking && checkResult == null) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 1.6.dp)
            Text(
                text = "校验分类状态…",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val res = checkResult ?: return
    if (HotCatEngine.canonicalComparisonKey(res.requestedName) != HotCatEngine.canonicalComparisonKey(clean)) {
        return
    }

    when {
        res.isRedirect -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "将自动解析重定向 → 分类:${res.resolvedName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { onUseResolvedRedirect(res.resolvedName) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text("使用目标", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        !res.exists -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "分类不存在（红链）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        else -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                val infoText = buildString {
                    append("分类存在")
                    if (res.memberCount > 0) append(" · ${res.memberCount} 个页面")
                    if (res.isHidden) append(" · 隐藏分类")
                }
                Text(
                    text = infoText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun HotCatEditCategoryDialog(
    category: HotCatEditableCategory,
    hotCatRepository: HotCatRepository,
    onDismiss: () -> Unit,
    onConfirm: (newName: String, newSortKey: String?) -> Unit
) {
    var nameInput by remember(category) { mutableStateOf(category.name) }
    var sortKeyInput by remember(category) { mutableStateOf(category.sortKey.orEmpty()) }
    var clearSortKey by remember(category) { mutableStateOf(false) }
    var suggestions by remember(category) { mutableStateOf<List<CategorySuggestion>>(emptyList()) }
    var checkResult by remember(category) { mutableStateOf<HotCatCategoryCheckResult?>(null) }
    var isChecking by remember(category) { mutableStateOf(false) }

    LaunchedEffect(nameInput) {
        val clean = HotCatEngine.stripCategoryNamespacePrefix(nameInput)
        if (clean.isEmpty() ||
            HotCatEngine.canonicalComparisonKey(clean) == category.canonicalKey
        ) {
            suggestions = emptyList()
            checkResult = null
            isChecking = false
            return@LaunchedEffect
        }
        isChecking = true
        delay(240L)
        suggestions = runCatching { hotCatRepository.searchCategories(clean, limit = 6) }
            .getOrDefault(emptyList())
        checkResult = runCatching { hotCatRepository.checkCategoryStatus(clean) }.getOrNull()
        isChecking = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "修改分类",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    label = { Text("分类名称") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                CategoryStatusBanner(
                    query = nameInput,
                    isChecking = isChecking,
                    checkResult = checkResult,
                    onUseResolvedRedirect = { resolved -> nameInput = resolved }
                )
                if (suggestions.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 140.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(suggestions, key = { it.name }) { s ->
                            Surface(
                                onClick = { nameInput = s.name },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = s.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    s.size?.let { cnt ->
                                        Text(
                                            text = "$cnt",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = sortKeyInput,
                    onValueChange = {
                        sortKeyInput = it
                        clearSortKey = false
                    },
                    enabled = !clearSortKey,
                    singleLine = true,
                    label = { Text("排序键（留空则保留原排序键）") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (category.sortKey != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                clearSortKey = !clearSortKey
                                if (clearSortKey) sortKeyInput = ""
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = clearSortKey,
                            onCheckedChange = {
                                clearSortKey = it
                                if (it) sortKeyInput = ""
                            }
                        )
                        Text(
                            text = "移除已有排序键（|${category.sortKey}）",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = HotCatEngine.stripCategoryNamespacePrefix(nameInput)
                    val resolvedName = checkResult?.takeIf { it.isRedirect }?.resolvedName ?: clean
                    val effectiveSortKey: String? = when {
                        clearSortKey -> null
                        sortKeyInput.isNotEmpty() -> sortKeyInput
                        else -> category.sortKey
                    }
                    onConfirm(resolvedName, effectiveSortKey)
                },
                enabled = HotCatEngine.stripCategoryNamespacePrefix(nameInput).isNotEmpty(),
                shape = CircleShape
            ) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
