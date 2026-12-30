package cc.thbwiki.reader.ui.screens.special

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.UserProfileFormatters
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.DiffRelativeMode
import cc.thbwiki.reader.data.special.DiffSideMetadata
import cc.thbwiki.reader.data.special.SpecialDiffRequest
import cc.thbwiki.reader.data.special.SpecialDiffResult
import cc.thbwiki.reader.ui.components.DiffMetaPill
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.NamespacePill
import cc.thbwiki.reader.ui.components.UnifiedDiffHunkCard
import cc.thbwiki.reader.ui.components.WikiConnectedModeGroup
import cc.thbwiki.reader.ui.navigation.ExternalBrowserLauncher
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

private sealed interface SpecialDiffUiState {
    data object Form : SpecialDiffUiState
    data object Loading : SpecialDiffUiState
    data class Loaded(val result: SpecialDiffResult) : SpecialDiffUiState
    data class Error(val message: String) : SpecialDiffUiState
}

/**
 * Pure-native MD3E screen for `特殊:差异` (`Special:Diff`).
 *
 * - With revision arguments: immediately fetches `action=compare` and renders dual-side revision
 *   metadata cards + shared inline-highlighted [UnifiedDiffHunkCard] diff view, with one-tap
 *   jumps to old snapshot, new snapshot, live article, and either editor's profile.
 * - Without arguments (or when editing parameters): presents a clean revision comparison form
 *   supporting explicit `fromRev`/`toRev` as well as relative `prev` / `next` / `cur` modes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpecialDiffScreen(
    repository: WikiRepository,
    initialFromRevId: Long? = null,
    initialToRevId: Long? = null,
    initialRelative: DiffRelativeMode? = null,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onPreviewRevision: (ArticleRevisionSnapshot) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = LocalThbDarkTheme.current
    val reduceMotion = LocalThbReduceMotion.current

    var activeRequest by remember(initialFromRevId, initialToRevId, initialRelative) {
        val req = SpecialDiffRequest(
            fromRevId = initialFromRevId?.takeIf { it > 0L },
            toRevId = initialToRevId?.takeIf { it > 0L },
            relative = initialRelative
        )
        mutableStateOf(if (req.hasQueryableRevision) req else null)
    }
    var showFormOverlay by rememberSaveable { mutableStateOf(activeRequest == null) }
    var fromInput by rememberSaveable { mutableStateOf(initialFromRevId?.takeIf { it > 0L }?.toString().orEmpty()) }
    var toInput by rememberSaveable { mutableStateOf(initialToRevId?.takeIf { it > 0L }?.toString().orEmpty()) }
    // 0 = prev, 1 = next, 2 = cur, 3 = custom toRevId
    var modeIndex by rememberSaveable {
        mutableIntStateOf(
            when {
                initialToRevId != null && initialToRevId > 0L -> 3
                initialRelative == DiffRelativeMode.NEXT -> 1
                initialRelative == DiffRelativeMode.CUR -> 2
                else -> 0
            }
        )
    }
    var formError by remember { mutableStateOf<String?>(null) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var uiState by remember {
        mutableStateOf<SpecialDiffUiState>(
            if (activeRequest != null) SpecialDiffUiState.Loading else SpecialDiffUiState.Form
        )
    }

    LaunchedEffect(activeRequest, refreshNonce) {
        val req = activeRequest
        if (req == null) {
            uiState = SpecialDiffUiState.Form
            return@LaunchedEffect
        }
        uiState = SpecialDiffUiState.Loading
        runCatching {
            repository.specialRevisions.resolveDiff(req)
        }.onSuccess { result ->
            uiState = SpecialDiffUiState.Loaded(result)
        }.onFailure { err ->
            uiState = SpecialDiffUiState.Error(
                NetworkErrorFormatter.format(err, "修订版本差异").toCompactMessage()
            )
        }
    }

    val loadedResult = (uiState as? SpecialDiffUiState.Loaded)?.result
    val subtitleText = when {
        showFormOverlay || activeRequest == null -> "输入修订版本号对比两版源码变化"
        loadedResult != null -> {
            val fromPart = loadedResult.fromSide?.revId?.let { "#$it → " }.orEmpty()
            "${loadedResult.toSide.title.ifBlank { "修订差异" }} · $fromPart#${loadedResult.toSide.revId}"
        }
        uiState is SpecialDiffUiState.Loading -> "正在获取修订差异…"
        else -> "修订差异对比"
    }

    fun submitForm() {
        val fromNum = fromInput.trim().toLongOrNull()?.takeIf { it > 0L }
        if (fromNum == null) {
            formError = "请输入有效的正整数基准修订号"
            return
        }
        if (modeIndex == 3) {
            val toNum = toInput.trim().toLongOrNull()?.takeIf { it > 0L }
            if (toNum == null) {
                formError = "指定对比模式需要输入有效的目标修订号"
                return
            }
            formError = null
            showFormOverlay = false
            activeRequest = SpecialDiffRequest(fromRevId = fromNum, toRevId = toNum)
        } else {
            val rel = when (modeIndex) {
                1 -> DiffRelativeMode.NEXT
                2 -> DiffRelativeMode.CUR
                else -> DiffRelativeMode.PREV
            }
            formError = null
            showFormOverlay = false
            activeRequest = SpecialDiffRequest(fromRevId = fromNum, relative = rel)
        }
    }

    SpecialPageScaffold(
        title = "修订差异",
        subtitle = subtitleText,
        onBack = onBack,
        modifier = modifier,
        actions = {
            if (activeRequest != null) {
                IconButton(onClick = { showFormOverlay = !showFormOverlay }) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "调整对比版本"
                    )
                }
                IconButton(
                    onClick = { refreshNonce++ },
                    enabled = uiState !is SpecialDiffUiState.Loading
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "刷新差异"
                    )
                }
            }
            if (loadedResult != null) {
                IconButton(
                    onClick = {
                        ExternalBrowserLauncher.openInExternalBrowser(
                            context,
                            loadedResult.diff.browserDiffUrl
                        )
                    }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "在浏览器查看差异"
                    )
                }
            }
        }
    ) { _, adaptive ->
        val hPad = adaptive.browseHorizontalPadding
        val showingForm = showFormOverlay || activeRequest == null

        AnimatedContent(
            targetState = if (showingForm) "form" else uiState::class.simpleName.orEmpty(),
            transitionSpec = {
                if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                else fadeIn() togetherWith fadeOut()
            },
            label = "specialDiffPhase",
            modifier = Modifier.fillMaxSize()
        ) { _ ->
            if (showingForm) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = hPad,
                        end = hPad,
                        top = 10.dp,
                        bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item(key = "diff_query_card") {
                        DiffQueryFormCard(
                            fromInput = fromInput,
                            onFromChange = {
                                fromInput = it.filter { ch -> ch.isDigit() }
                                formError = null
                            },
                            toInput = toInput,
                            onToChange = {
                                toInput = it.filter { ch -> ch.isDigit() }
                                formError = null
                            },
                            modeIndex = modeIndex,
                            onModeSelect = {
                                modeIndex = it
                                formError = null
                            },
                            errorText = formError,
                            canCancel = activeRequest != null,
                            onCancel = { showFormOverlay = false },
                            onSubmit = ::submitForm
                        )
                    }
                }
            } else {
                when (val s = uiState) {
                    SpecialDiffUiState.Form -> Unit

                    SpecialDiffUiState.Loading -> {
                        ExpressiveLoadingView(
                            message = "正在拉取 MediaWiki 修订对比…",
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    is SpecialDiffUiState.Error -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = hPad, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item(key = "diff_error") {
                                SpecialErrorStateCard(
                                    message = s.message,
                                    onRetry = { refreshNonce++ }
                                )
                            }
                            item(key = "diff_error_edit_btn") {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    OutlinedButton(
                                        onClick = { showFormOverlay = true },
                                        shape = CircleShape
                                    ) {
                                        Text("重新输入修订号")
                                    }
                                }
                            }
                        }
                    }

                    is SpecialDiffUiState.Loaded -> {
                        val res = s.result
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding(),
                            contentPadding = PaddingValues(
                                start = hPad,
                                end = hPad,
                                top = 8.dp,
                                bottom = 32.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item(key = "diff_header") {
                                DiffComparisonHeaderCard(
                                    result = res,
                                    isWide = adaptive.isMediumOrWider,
                                    isDark = isDark,
                                    onOpenArticle = onOpenArticle,
                                    onPreviewRevision = onPreviewRevision,
                                    onOpenUserProfile = onOpenUserProfile,
                                    onStepRelative = { baseRev, rel ->
                                        fromInput = baseRev.toString()
                                        modeIndex = when (rel) {
                                            DiffRelativeMode.PREV -> 0
                                            DiffRelativeMode.NEXT -> 1
                                            DiffRelativeMode.CUR -> 2
                                        }
                                        activeRequest = SpecialDiffRequest(
                                            fromRevId = baseRev,
                                            relative = rel
                                        )
                                    }
                                )
                            }

                            if (res.diff.isEmptyDiff || res.diff.hunks.isEmpty()) {
                                item(key = "diff_empty") {
                                    SpecialEmptyStateCard(
                                        icon = Icons.Rounded.Code,
                                        title = if (res.diff.isNewPage) "新建空白页面" else "两版本之间无可见源码差异",
                                        description = if (res.diff.isNewPage) {
                                            "此修订为页面首次创建且正文为空。"
                                        } else {
                                            "两个修订版本的 Wikitext 内容完全一致，或仅发生页面移动与元信息更新。"
                                        }
                                    )
                                }
                            } else {
                                itemsIndexed(
                                    items = res.diff.hunks,
                                    key = { idx, hunk -> "sdiff_${res.toSide.revId}_${idx}_${hunk.header}" }
                                ) { _, hunk ->
                                    UnifiedDiffHunkCard(
                                        hunk = hunk,
                                        isDark = isDark
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiffQueryFormCard(
    fromInput: String,
    onFromChange: (String) -> Unit,
    toInput: String,
    onToChange: (String) -> Unit,
    modeIndex: Int,
    onModeSelect: (Int) -> Unit,
    errorText: String?,
    canCancel: Boolean,
    onCancel: () -> Unit,
    onSubmit: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialShapes.Cookie6Sided.toShape(),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "查询任意修订差异",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "支持特殊:差异/<revid>、<from>/<to> 或 prev / next / cur",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = fromInput,
                onValueChange = onFromChange,
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                label = { Text(if (modeIndex == 3) "旧修订号 (fromrev)" else "基准修订号 (revid)") },
                placeholder = { Text("例如 985968") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "对比目标",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                WikiConnectedModeGroup(
                    options = listOf("上一版", "下一版", "最新版", "指定号"),
                    selectedIndex = modeIndex,
                    onSelect = onModeSelect,
                    fillWidth = true
                )
            }

            if (modeIndex == 3) {
                OutlinedTextField(
                    value = toInput,
                    onValueChange = onToChange,
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    label = { Text("新修订号 (torev)") },
                    placeholder = { Text("例如 985968") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (!errorText.isNullOrBlank()) {
                Text(
                    text = errorText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (canCancel) {
                    OutlinedButton(
                        onClick = onCancel,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp)
                    ) {
                        Text("取消")
                    }
                }
                Button(
                    onClick = onSubmit,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1.4f)
                        .heightIn(min = 46.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("开始对比", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiffComparisonHeaderCard(
    result: SpecialDiffResult,
    isWide: Boolean,
    isDark: Boolean,
    onOpenArticle: (String) -> Unit,
    onPreviewRevision: (ArticleRevisionSnapshot) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onStepRelative: (Long, DiffRelativeMode) -> Unit
) {
    val diff = result.diff
    val sizeDiff = diff.sizeDiff
    val (diffBg, diffFg) = when {
        sizeDiff == null || sizeDiff == 0 ->
            MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
        sizeDiff > 0 ->
            if (isDark) Color(0xFF163D2B) to Color(0xFF90E6B6)
            else Color(0xFFDDF6E8) to Color(0xFF0C5633)
        else ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Article title + delta summary
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = if (diff.isNewPage) MaterialShapes.SoftBurst.toShape()
                    else MaterialShapes.Cookie6Sided.toShape(),
                    color = if (diff.isNewPage) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (diff.isNewPage) Icons.Rounded.AutoAwesome
                            else Icons.AutoMirrored.Rounded.CompareArrows,
                            contentDescription = null,
                            tint = if (diff.isNewPage) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = result.toSide.title.ifBlank { "未命名词条" },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clickable(enabled = result.toSide.title.isNotBlank()) {
                                    onOpenArticle(result.toSide.title)
                                }
                        )
                        if (result.toSide.namespace != 0) {
                            NamespacePill(result.toSide.namespace)
                        }
                    }
                    if (result.isCrossPage && result.fromSide != null) {
                        Text(
                            text = "跨页对比：自「${result.fromSide.title}」",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            }

            // Metrics strip
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DiffMetaPill(
                    text = "${UserProfileFormatters.formatSizeDiff(sizeDiff)} 字节",
                    container = diffBg,
                    content = diffFg,
                    monospace = true
                )
                if (diff.addedLineCount > 0 || diff.deletedLineCount > 0) {
                    val lineLabel = buildList {
                        if (diff.addedLineCount > 0) add("+${diff.addedLineCount}")
                        if (diff.deletedLineCount > 0) add("−${diff.deletedLineCount}")
                    }.joinToString(" / ") + " 行"
                    DiffMetaPill(
                        text = lineLabel,
                        container = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.78f),
                        content = MaterialTheme.colorScheme.onTertiaryContainer,
                        monospace = true
                    )
                }
                if (diff.isNewPage) {
                    DiffMetaPill(
                        text = "新建页面首版",
                        container = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            // Old vs New revision side metadata cards
            if (isWide && result.fromSide != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DiffSideMiniCard(
                        badgeLabel = "旧版本",
                        side = result.fromSide,
                        isNewSide = false,
                        onOpenUserProfile = onOpenUserProfile,
                        onOpenSnapshot = {
                            onPreviewRevision(result.fromSide.toRevisionSnapshot())
                        },
                        modifier = Modifier.weight(1f)
                    )
                    DiffSideMiniCard(
                        badgeLabel = "新版本",
                        side = result.toSide,
                        isNewSide = true,
                        onOpenUserProfile = onOpenUserProfile,
                        onOpenSnapshot = {
                            onPreviewRevision(
                                result.toSide.toRevisionSnapshot(
                                    sizeDiff = diff.sizeDiff,
                                    parentId = result.fromSide.revId
                                )
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    result.fromSide?.let { oldSide ->
                        DiffSideMiniCard(
                            badgeLabel = "旧版本",
                            side = oldSide,
                            isNewSide = false,
                            onOpenUserProfile = onOpenUserProfile,
                            onOpenSnapshot = { onPreviewRevision(oldSide.toRevisionSnapshot()) }
                        )
                    }
                    DiffSideMiniCard(
                        badgeLabel = if (result.fromSide == null) "初始版本" else "新版本",
                        side = result.toSide,
                        isNewSide = true,
                        onOpenUserProfile = onOpenUserProfile,
                        onOpenSnapshot = {
                            onPreviewRevision(
                                result.toSide.toRevisionSnapshot(
                                    sizeDiff = diff.sizeDiff,
                                    parentId = result.fromSide?.revId ?: 0L
                                )
                            )
                        }
                    )
                }
            }

            // Quick navigation & relative diff stepping
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (result.toSide.title.isNotBlank()) {
                    FilledTonalButton(
                        onClick = { onOpenArticle(result.toSide.title) },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("当前词条", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                    }
                }
                result.fromSide?.let { oldSide ->
                    OutlinedButton(
                        onClick = { onStepRelative(oldSide.revId, DiffRelativeMode.PREV) },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 38.dp)
                    ) {
                        Text("← 更早一版", style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (result.toSide.revId > 0L) {
                    OutlinedButton(
                        onClick = { onStepRelative(result.toSide.revId, DiffRelativeMode.NEXT) },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 38.dp)
                    ) {
                        Text("更新一版 →", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = { onStepRelative(result.toSide.revId, DiffRelativeMode.CUR) },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 38.dp)
                    ) {
                        Text("对比最新版", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun DiffSideMiniCard(
    badgeLabel: String,
    side: DiffSideMetadata,
    isNewSide: Boolean,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onOpenSnapshot: () -> Unit,
    modifier: Modifier = Modifier
) {
    val formattedTime = remember(side.timestampIso) {
        WikiRevisionFormatters.formatCstFullDateTime(side.timestampIso)
    }
    val (sectionTag, body) = remember(side.comment) {
        UserProfileFormatters.parseEditComment(side.comment)
    }
    val summaryText = remember(sectionTag, body) {
        buildString {
            if (!sectionTag.isNullOrBlank()) append("「$sectionTag」")
            if (body.isNotBlank()) {
                if (isNotEmpty()) append(" ")
                append(body)
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            width = 0.75.dp,
            color = if (isNewSide) MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SpecialTonalBadge(
                    text = badgeLabel,
                    containerColor = if (isNewSide) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (isNewSide) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "#${side.revId}",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = ThbCodeFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (side.sizeBytes != null) {
                    Text(
                        text = formatByteSize(side.sizeBytes.toLong()),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.weight(1f))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onOpenSnapshot)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "快照",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (side.user.isNotBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                onOpenUserProfile(side.user, side.userId)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = side.user,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (formattedTime.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = formattedTime,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (summaryText.isNotBlank()) {
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
