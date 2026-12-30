package cc.thbwiki.reader.ui.components.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.editor.ArticleEditRequest
import cc.thbwiki.reader.data.editor.CreatePageEligibilityStatus
import cc.thbwiki.reader.data.editor.CreatePagePolicy
import cc.thbwiki.reader.data.editor.CreatePagePreflightResult
import cc.thbwiki.reader.data.editor.CreatePageSkeleton
import cc.thbwiki.reader.data.editor.ThbPageBoilerplateEntry
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.CreatePageGateway
import cc.thbwiki.reader.ui.components.AuthLoginSheet
import cc.thbwiki.reader.ui.components.wikiCollapseTransition
import cc.thbwiki.reader.ui.components.wikiExpandTransition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Restrained Material 3 Expressive action card shown directly on missing-page screens
 * (when clicking a red link or opening any non-existent THBWiki page).
 *
 * Displays target title, namespace, live preflight permission/protection status, and
 * namespace-matched starter skeletons. Never silently fails or blindly launches the editor
 * when the user lacks rights, is logged out, or hits creation protection.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MissingPageActionCard(
    targetTitle: String,
    namespaceId: Int,
    namespaceLabel: String,
    preflight: CreatePagePreflightResult?,
    isLoadingPreflight: Boolean,
    preflightError: String?,
    canOpenEditor: Boolean,
    onCreateWithSkeleton: (CreatePageSkeleton) -> Unit,
    onRequestLogin: () -> Unit,
    onRefreshPage: () -> Unit,
    onRetryPreflight: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val effectiveTitle = preflight?.canonicalTitle?.ifBlank { targetTitle } ?: targetTitle
    val effectiveNsId = preflight?.namespaceId ?: namespaceId
    val effectiveNsLabel = preflight?.namespaceLabel?.ifBlank { namespaceLabel } ?: namespaceLabel

    val skeletons = remember(effectiveNsId, effectiveTitle) {
        CreatePagePolicy.skeletonsFor(effectiveNsId, effectiveTitle)
    }
    var selectedSkeletonId by remember(effectiveNsId, effectiveTitle) {
        mutableStateOf(skeletons.firstOrNull()?.id ?: "blank")
    }
    val selectedSkeleton = remember(skeletons, selectedSkeletonId) {
        skeletons.firstOrNull { it.id == selectedSkeletonId } ?: skeletons.first()
    }

    val headerVisuals = if (canOpenEditor) {
        resolveMissingHeaderVisuals(
            preflight = preflight,
            isLoading = isLoadingPreflight,
            hasError = !preflightError.isNullOrBlank()
        )
    } else {
        MissingHeaderVisuals(
            icon = Icons.Rounded.WarningAmber,
            bg = MaterialTheme.colorScheme.secondaryContainer,
            fg = MaterialTheme.colorScheme.onSecondaryContainer,
            statusLabel = "尚未创建"
        )
    }
    val accentIcon = headerVisuals.icon
    val iconBg = headerVisuals.bg
    val iconFg = headerVisuals.fg
    val statusBadgeLabel = headerVisuals.statusLabel

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header row: expressive soft-burst badge + title + namespace/status capsules
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(MaterialShapes.SoftBurst.toShape())
                        .background(iconBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = accentIcon,
                        contentDescription = null,
                        tint = iconFg,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = effectiveTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CreatePagePillBadge(
                            text = effectiveNsLabel,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        CreatePagePillBadge(
                            text = statusBadgeLabel,
                            containerColor = iconBg,
                            contentColor = iconFg
                        )
                        if (canOpenEditor && preflight?.createProtectionLevel != null) {
                            CreatePagePillBadge(
                                text = "create=${preflight.createProtectionLevel}",
                                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            if (!canOpenEditor) {
                Text(
                    text = "该词条尚未创建。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(onClick = onRefreshPage) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("刷新")
                    }
                    OutlinedButton(
                        onClick = onBack,
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("返回")
                    }
                }
                return@Column
            }

            // Preflight status explanation block
            PreflightStatusDetailCard(
                preflight = preflight,
                isLoading = isLoadingPreflight,
                errorMessage = preflightError,
                onRetry = onRetryPreflight
            )

            // Starter skeleton selector (shown ONLY when server preflight confirms creation is allowed)
            AnimatedVisibility(
                visible = !isLoadingPreflight && preflight?.canLaunchEditor == true && canOpenEditor,
                enter = wikiExpandTransition(),
                exit = wikiCollapseTransition()
            ) {
                CreatePageSkeletonPicker(
                    skeletons = skeletons,
                    selectedSkeleton = selectedSkeleton,
                    onSelectSkeleton = { selectedSkeletonId = it.id }
                )
            }

            // Primary & secondary actions strictly gated by preflight status
            when {
                isLoadingPreflight -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        OutlinedButton(
                            onClick = onBack,
                            shape = CircleShape
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("返回")
                        }
                    }
                }

                !preflightError.isNullOrBlank() -> {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onBack,
                            shape = CircleShape
                        ) {
                            Text("返回")
                        }
                        FilledTonalButton(
                            onClick = onRetryPreflight,
                            shape = CircleShape
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("重试")
                        }
                    }
                }

                preflight?.status == CreatePageEligibilityStatus.CAN_CREATE && canOpenEditor -> {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onBack,
                            shape = CircleShape
                        ) {
                            Text("返回")
                        }
                        Button(
                            onClick = { onCreateWithSkeleton(selectedSkeleton) },
                            shape = CircleShape
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.NoteAdd,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("创建页面", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                preflight?.status == CreatePageEligibilityStatus.NOT_LOGGED_IN -> {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onBack,
                            shape = CircleShape
                        ) {
                            Text("返回")
                        }
                        Button(
                            onClick = onRequestLogin,
                            shape = CircleShape
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Login,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("登录", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                preflight?.status == CreatePageEligibilityStatus.ALREADY_EXISTS -> {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onBack,
                            shape = CircleShape
                        ) {
                            Text("返回")
                        }
                        Button(
                            onClick = onRefreshPage,
                            shape = CircleShape
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("刷新页面", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                else -> {
                    // Blocked, missing rights, create-protected, blacklisted, or invalid title:
                    // never blindly open editor; provide calm refresh + back controls.
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(onClick = onRetryPreflight) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("重新检查")
                        }
                        OutlinedButton(
                            onClick = onBack,
                            shape = CircleShape
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("返回")
                        }
                    }
                }
            }
        }
    }
}

/**
 * Proactive Material 3 Expressive bottom sheet for creating a new THBWiki page from Search,
 * Editor menu, Special Pages Hub, or Settings Site Tools.
 *
 * Includes namespace selector chips, real-time MediaWiki title validation, debounced live
 * existence/permission/protection preflight, and namespace-matched starter skeletons.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreatePageSheet(
    gateway: CreatePageGateway,
    onDismiss: () -> Unit,
    onLaunchCreateEditor: (ArticleEditRequest) -> Unit,
    onOpenExistingArticle: (String) -> Unit,
    initialTitle: String = "",
    initialNamespaceId: Int = 0
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val authState by gateway.authSessionState.collectAsStateWithLifecycle()
    val loggedInUser = (authState as? AuthSessionState.LoggedIn)?.user

    val initialValidation = remember(initialTitle, initialNamespaceId) {
        if (initialTitle.isNotBlank()) {
            CreatePagePolicy.validateAndNormalizeTitle(initialTitle, preferredNamespaceId = initialNamespaceId)
        } else {
            null
        }
    }

    var selectedNamespaceId by remember(initialTitle, initialNamespaceId) {
        mutableIntStateOf(
            if (initialValidation?.isValid == true) initialValidation.namespaceId else initialNamespaceId
        )
    }
    var rawTitleInput by remember(initialTitle) {
        mutableStateOf(
            if (initialValidation?.isValid == true) {
                initialValidation.pageNameWithoutNamespace
            } else {
                initialTitle.trim()
            }
        )
    }
    var showLoginSheet by remember { mutableStateOf(false) }
    var preflightNonce by remember { mutableIntStateOf(0) }

    val validation = remember(rawTitleInput, selectedNamespaceId) {
        CreatePagePolicy.validateAndNormalizeTitle(
            rawInput = rawTitleInput,
            preferredNamespaceId = selectedNamespaceId
        )
    }

    // Sync selected namespace chip if user typed an explicit namespace prefix like `模板:测试`
    LaunchedEffect(validation.isValid, validation.namespaceId) {
        if (validation.isValid && rawTitleInput.contains(':') && validation.namespaceId != selectedNamespaceId) {
            if (CreatePagePolicy.NAMESPACE_OPTIONS.any { it.id == validation.namespaceId }) {
                selectedNamespaceId = validation.namespaceId
            }
        }
    }

    var preflight by remember { mutableStateOf<CreatePagePreflightResult?>(null) }
    var isCheckingPreflight by remember { mutableStateOf(false) }
    var preflightError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(validation.isValid, validation.canonicalTitle, authState, preflightNonce) {
        if (!validation.isValid) {
            preflight = null
            preflightError = null
            isCheckingPreflight = false
            return@LaunchedEffect
        }
        val target = validation.canonicalTitle
        isCheckingPreflight = true
        preflightError = null
        delay(380L)
        try {
            preflight = gateway.checkCreatePagePreflight(target)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            preflight = null
            preflightError = NetworkErrorFormatter.format(e, "页面预检").toCompactMessage()
        } finally {
            isCheckingPreflight = false
        }
    }

    val effectiveNsId = preflight?.namespaceId ?: if (validation.isValid) validation.namespaceId else selectedNamespaceId
    val effectiveCanonicalTitle = preflight?.canonicalTitle?.ifBlank { validation.canonicalTitle } ?: validation.canonicalTitle
    val skeletons = remember(effectiveNsId, effectiveCanonicalTitle) {
        CreatePagePolicy.skeletonsFor(effectiveNsId, effectiveCanonicalTitle)
    }
    var selectedSkeletonId by remember(effectiveNsId, effectiveCanonicalTitle) {
        mutableStateOf(skeletons.firstOrNull()?.id ?: "blank")
    }
    val selectedSkeleton = remember(skeletons, selectedSkeletonId) {
        skeletons.firstOrNull { it.id == selectedSkeletonId } ?: skeletons.first()
    }

    // Official THBWiki page framework boilerplates (`模板:页面模板/*`)
    var officialBoilerplates by remember { mutableStateOf<List<ThbPageBoilerplateEntry>>(emptyList()) }
    var selectedOfficialBoilerplate by remember { mutableStateOf<ThbPageBoilerplateEntry?>(null) }
    var officialBoilerplateContent by remember { mutableStateOf<String?>(null) }
    var isLoadingOfficialBoilerplate by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        officialBoilerplates = gateway.fetchBoilerplateCatalog().entries
    }
    LaunchedEffect(selectedOfficialBoilerplate?.fullTitle) {
        val bp = selectedOfficialBoilerplate
        if (bp == null) {
            officialBoilerplateContent = null
            isLoadingOfficialBoilerplate = false
            return@LaunchedEffect
        }
        isLoadingOfficialBoilerplate = true
        officialBoilerplateContent = gateway.fetchBoilerplateContent(bp.fullTitle)
        isLoadingOfficialBoilerplate = false
    }

    val effectiveInitialContent = remember(selectedOfficialBoilerplate, officialBoilerplateContent, selectedSkeleton) {
        val bpContent = officialBoilerplateContent
        if (selectedOfficialBoilerplate != null && !bpContent.isNullOrBlank()) {
            bpContent
        } else {
            selectedSkeleton.wikitext
        }
    }
    val effectiveInitialSummary = remember(selectedOfficialBoilerplate, officialBoilerplateContent, selectedSkeleton) {
        val bp = selectedOfficialBoilerplate
        if (bp != null && !officialBoilerplateContent.isNullOrBlank()) {
            "使用「${bp.fullTitle}」创建页面"
        } else {
            selectedSkeleton.defaultSummary
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Sheet title bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.NoteAdd,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = "新建页面",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭"
                    )
                }
            }

            // Namespace selector row
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "命名空间",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (loggedInUser != null) {
                        Surface(
                            onClick = {
                                selectedNamespaceId = 2
                                rawTitleInput = "${loggedInUser.username}/沙盒"
                            },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.78f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Science,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "我的沙盒",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }
                }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(CreatePagePolicy.NAMESPACE_OPTIONS, key = { it.id }) { opt ->
                        val selected = selectedNamespaceId == opt.id
                        FilterChip(
                            selected = selected,
                            onClick = { selectedNamespaceId = opt.id },
                            shape = CircleShape,
                            label = { Text(opt.label) }
                        )
                    }
                }
            }

            // Title input field with live validation
            val activePrefix = remember(selectedNamespaceId) {
                CreatePagePolicy.canonicalPrefixForId(selectedNamespaceId)
            }
            OutlinedTextField(
                value = rawTitleInput,
                onValueChange = { rawTitleInput = it },
                label = { Text("页面名称") },
                placeholder = {
                    Text(
                        if (activePrefix.isEmpty()) "例如：某角色或同人专辑名"
                        else "输入标题，将归入「$activePrefix:」"
                    )
                },
                prefix = if (activePrefix.isNotEmpty() && !rawTitleInput.contains(':')) {
                    {
                        Text(
                            text = "$activePrefix:",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = ThbCodeFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                } else null,
                singleLine = true,
                isError = rawTitleInput.isNotEmpty() && !validation.isValid,
                supportingText = {
                    when {
                        rawTitleInput.isEmpty() -> {
                            Text("支持命名空间前缀，如 模板:名称")
                        }
                        !validation.isValid -> {
                            Text(
                                text = validation.errorMessage ?: "页面标题格式不合法",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        else -> {
                            Text(
                                text = "规范标题：${validation.canonicalTitle}",
                                fontFamily = ThbCodeFontFamily,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                trailingIcon = if (rawTitleInput.isNotEmpty()) {
                    {
                        IconButton(onClick = { rawTitleInput = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "清空标题")
                        }
                    }
                } else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        val pf = preflight
                        if (pf != null && pf.canLaunchEditor) {
                            onLaunchCreateEditor(
                                ArticleEditRequest(
                                    title = pf.canonicalTitle,
                                    displayTitle = pf.canonicalTitle,
                                    isCreateNewPage = true,
                                    initialTemplateContent = effectiveInitialContent,
                                    initialSummary = effectiveInitialSummary
                                )
                            )
                        }
                    }
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Live existence, permission & protection preflight status
            AnimatedVisibility(
                visible = validation.isValid,
                enter = wikiExpandTransition(),
                exit = wikiCollapseTransition()
            ) {
                PreflightStatusDetailCard(
                    preflight = preflight,
                    isLoading = isCheckingPreflight,
                    errorMessage = preflightError,
                    onRetry = { preflightNonce += 1 }
                )
            }

            // Starter skeleton + Official THBWiki page boilerplate selector when eligible
            AnimatedVisibility(
                visible = validation.isValid && !isCheckingPreflight && preflight?.canLaunchEditor == true,
                enter = wikiExpandTransition(),
                exit = wikiCollapseTransition()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CreatePageSkeletonPicker(
                        skeletons = skeletons,
                        selectedSkeleton = selectedSkeleton,
                        onSelectSkeleton = {
                            selectedOfficialBoilerplate = null
                            selectedSkeletonId = it.id
                        }
                    )
                    if (officialBoilerplates.isNotEmpty() && (effectiveNsId == 0 || effectiveNsId == 512 || effectiveNsId == 508)) {
                        val relevantBoilerplates = remember(officialBoilerplates, effectiveNsId) {
                            when (effectiveNsId) {
                                512 -> officialBoilerplates.filter { it.recommendedNamespaceId == 512 }
                                508 -> officialBoilerplates.filter { it.recommendedNamespaceId == 508 }
                                else -> officialBoilerplates.filter { it.recommendedNamespaceId == 0 }
                            }
                        }
                        if (relevantBoilerplates.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "官方页面模板",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    relevantBoilerplates.forEach { bp ->
                                        FilterChip(
                                            selected = selectedOfficialBoilerplate?.fullTitle == bp.fullTitle,
                                            onClick = {
                                                selectedOfficialBoilerplate = if (selectedOfficialBoilerplate?.fullTitle == bp.fullTitle) {
                                                    null
                                                } else {
                                                    bp
                                                }
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            label = { Text(bp.name, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                                if (isLoadingOfficialBoilerplate) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                                        Text(
                                            text = "加载 ${selectedOfficialBoilerplate?.fullTitle.orEmpty()}…",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else if (selectedOfficialBoilerplate != null && !officialBoilerplateContent.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = officialBoilerplateContent.orEmpty().trimEnd(),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = ThbCodeFontFamily,
                                                lineHeight = 15.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 6,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )

            // Bottom action bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) {
                    Text("取消")
                }

                when {
                    !validation.isValid || isCheckingPreflight -> {
                        Button(
                            onClick = {},
                            enabled = false,
                            shape = CircleShape
                        ) {
                            Text(if (isCheckingPreflight) "检查中…" else "创建并编辑")
                        }
                    }

                    !preflightError.isNullOrBlank() -> {
                        FilledTonalButton(
                            onClick = { preflightNonce += 1 },
                            shape = CircleShape
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("重试")
                        }
                    }

                    preflight?.status == CreatePageEligibilityStatus.ALREADY_EXISTS -> {
                        FilledTonalButton(
                            onClick = {
                                val target = preflight?.canonicalTitle ?: validation.canonicalTitle
                                onOpenExistingArticle(target)
                            },
                            shape = CircleShape
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("打开页面", fontWeight = FontWeight.Bold)
                        }
                    }

                    preflight?.status == CreatePageEligibilityStatus.NOT_LOGGED_IN -> {
                        Button(
                            onClick = { showLoginSheet = true },
                            shape = CircleShape
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("登录", fontWeight = FontWeight.Bold)
                        }
                    }

                    preflight?.status == CreatePageEligibilityStatus.CAN_CREATE -> {
                        Button(
                            onClick = {
                                val pf = preflight ?: return@Button
                                onLaunchCreateEditor(
                                    ArticleEditRequest(
                                        title = pf.canonicalTitle,
                                        displayTitle = pf.canonicalTitle,
                                        isCreateNewPage = true,
                                        initialTemplateContent = effectiveInitialContent,
                                        initialSummary = effectiveInitialSummary
                                    )
                                )
                            },
                            shape = CircleShape
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("创建并编辑", fontWeight = FontWeight.Bold)
                        }
                    }

                    else -> {
                        OutlinedButton(
                            onClick = { preflightNonce += 1 },
                            shape = CircleShape
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("重新检查")
                        }
                    }
                }
            }
        }
    }

    if (showLoginSheet) {
        AuthLoginSheet(
            authRepository = gateway.authRepository,
            contextHint = "登录后自动核验创建权限与页面保护状态",
            onDismiss = { showLoginSheet = false },
            onLoginSuccess = {
                showLoginSheet = false
                preflightNonce += 1
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreatePageSkeletonPicker(
    skeletons: List<CreatePageSkeleton>,
    selectedSkeleton: CreatePageSkeleton,
    onSelectSkeleton: (CreatePageSkeleton) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "预置骨架",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            skeletons.forEach { sk ->
                FilterChip(
                    selected = sk.id == selectedSkeleton.id,
                    onClick = { onSelectSkeleton(sk) },
                    shape = CircleShape,
                    label = { Text(sk.label) }
                )
            }
        }
        Text(
            text = selectedSkeleton.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (selectedSkeleton.wikitext.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = selectedSkeleton.wikitext.trimEnd(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = ThbCodeFontFamily,
                        lineHeight = 16.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun PreflightStatusDetailCard(
    preflight: CreatePagePreflightResult?,
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    when {
        isLoading -> {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "检查页面状态…",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        !errorMessage.isNullOrBlank() -> {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colorScheme.errorContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = colorScheme.onErrorContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onRetry) {
                        Text("重试", color = colorScheme.onErrorContainer, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        preflight != null -> {
            val (bg, fg, border, icon) = when (preflight.status) {
                CreatePageEligibilityStatus.CAN_CREATE -> QuadVisual(
                    bg = colorScheme.primaryContainer.copy(alpha = 0.55f),
                    fg = colorScheme.onPrimaryContainer,
                    border = colorScheme.primary.copy(alpha = 0.25f),
                    icon = Icons.Rounded.CheckCircle
                )
                CreatePageEligibilityStatus.ALREADY_EXISTS -> QuadVisual(
                    bg = colorScheme.secondaryContainer.copy(alpha = 0.72f),
                    fg = colorScheme.onSecondaryContainer,
                    border = colorScheme.secondary.copy(alpha = 0.28f),
                    icon = Icons.Rounded.WarningAmber
                )
                CreatePageEligibilityStatus.NOT_LOGGED_IN -> QuadVisual(
                    bg = colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                    fg = colorScheme.onTertiaryContainer,
                    border = colorScheme.tertiary.copy(alpha = 0.28f),
                    icon = Icons.AutoMirrored.Rounded.Login
                )
                CreatePageEligibilityStatus.CREATE_PROTECTED -> QuadVisual(
                    bg = colorScheme.errorContainer.copy(alpha = 0.8f),
                    fg = colorScheme.onErrorContainer,
                    border = colorScheme.error.copy(alpha = 0.3f),
                    icon = Icons.Rounded.Lock
                )
                else -> QuadVisual(
                    bg = colorScheme.errorContainer.copy(alpha = 0.8f),
                    fg = colorScheme.onErrorContainer,
                    border = colorScheme.error.copy(alpha = 0.3f),
                    icon = Icons.Rounded.Block
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = bg,
                border = BorderStroke(0.6.dp, border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = preflight.headline,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = fg
                        )
                    }
                    Text(
                        text = preflight.detail,
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                        color = fg.copy(alpha = 0.9f)
                    )
                    if (preflight.isFlowDefaultTalk && preflight.status == CreatePageEligibilityStatus.CAN_CREATE) {
                        Text(
                            text = "此空间默认使用结构化讨论（Flow）。",
                            style = MaterialTheme.typography.labelSmall.copy(lineHeight = 16.sp),
                            color = fg.copy(alpha = 0.82f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CreatePagePillBadge(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = CircleShape,
        color = containerColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

private data class QuadVisual(
    val bg: Color,
    val fg: Color,
    val border: Color,
    val icon: ImageVector
)

private data class MissingHeaderVisuals(
    val icon: ImageVector,
    val bg: Color,
    val fg: Color,
    val statusLabel: String
)

@Composable
private fun resolveMissingHeaderVisuals(
    preflight: CreatePagePreflightResult?,
    isLoading: Boolean,
    hasError: Boolean
): MissingHeaderVisuals {
    val cs = MaterialTheme.colorScheme
    if (isLoading) {
        return MissingHeaderVisuals(Icons.AutoMirrored.Rounded.NoteAdd, cs.surfaceContainerHigh, cs.onSurfaceVariant, "校验中")
    }
    if (hasError) {
        return MissingHeaderVisuals(Icons.Rounded.ErrorOutline, cs.errorContainer, cs.onErrorContainer, "校验失败")
    }
    return when (preflight?.status) {
        CreatePageEligibilityStatus.CAN_CREATE -> MissingHeaderVisuals(
            Icons.AutoMirrored.Rounded.NoteAdd, cs.primaryContainer, cs.onPrimaryContainer, "尚未创建"
        )
        CreatePageEligibilityStatus.ALREADY_EXISTS -> MissingHeaderVisuals(
            Icons.Rounded.WarningAmber, cs.secondaryContainer, cs.onSecondaryContainer, "页面已存在"
        )
        CreatePageEligibilityStatus.NOT_LOGGED_IN -> MissingHeaderVisuals(
            Icons.AutoMirrored.Rounded.Login, cs.tertiaryContainer, cs.onTertiaryContainer, "需要登录"
        )
        CreatePageEligibilityStatus.CREATE_PROTECTED -> MissingHeaderVisuals(
            Icons.Rounded.Lock, cs.errorContainer, cs.onErrorContainer, "创建保护"
        )
        CreatePageEligibilityStatus.USER_BLOCKED -> MissingHeaderVisuals(
            Icons.Rounded.Block, cs.errorContainer, cs.onErrorContainer, "账号受限"
        )
        CreatePageEligibilityStatus.MISSING_PERMISSION -> MissingHeaderVisuals(
            Icons.Rounded.Block, cs.errorContainer, cs.onErrorContainer, "权限不足"
        )
        CreatePageEligibilityStatus.TITLE_BLACKLISTED -> MissingHeaderVisuals(
            Icons.Rounded.Block, cs.errorContainer, cs.onErrorContainer, "标题受限"
        )
        CreatePageEligibilityStatus.INVALID_TITLE -> MissingHeaderVisuals(
            Icons.Rounded.ErrorOutline, cs.errorContainer, cs.onErrorContainer, "标题无效"
        )
        null -> MissingHeaderVisuals(
            Icons.AutoMirrored.Rounded.NoteAdd, cs.primaryContainer, cs.onPrimaryContainer, "尚未创建"
        )
    }
}
