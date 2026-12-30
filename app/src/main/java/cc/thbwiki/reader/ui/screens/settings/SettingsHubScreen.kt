package cc.thbwiki.reader.ui.screens.settings

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import cc.thbwiki.reader.BuildConfig
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.editor.EditSubmissionPolicy
import cc.thbwiki.reader.data.editor.LocalEditorPreferences
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.components.AuthLoginSheet
import cc.thbwiki.reader.ui.components.editor.ParserFunctionDocCacheSheet
import cc.thbwiki.reader.ui.components.AuthLogoutConfirmDialog
import cc.thbwiki.reader.ui.navigation.ExternalBrowserLauncher
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import kotlinx.coroutines.launch

private enum class SettingsSubPage(val depth: Int) {
    ROOT(0),
    ACCOUNT(1),
    APPEARANCE(1),
    CONTENT_RATING(1),
    EDITOR(1),
    EDITOR_VIEW(2),
    FEED(1),
    PRIVACY_SITE(1),
    FEEDBACK(1),
    ABOUT(1)
}

private val THEME_MODE_LABELS = listOf("系统", "浅色", "深色")

/**
 * Neural Expressive Settings Hub: minimal grouped root page with focused sub-screens,
 * unifying local device preferences and MediaWiki remote account preferences.
 */
@Composable
fun SettingsHubScreen(
    repository: WikiRepository,
    onBack: () -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onOpenTitlesAndAchievements: () -> Unit = {},
    onOpenWatchlist: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenSpecialTarget: (String) -> Unit = {},
    onOpenCreatePage: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val snackbarHostState = remember { SnackbarHostState() }

    val authState by repository.auth.sessionState.collectAsState()
    val savedAccounts by repository.auth.savedAccounts.collectAsState()
    val switchingAccountKey by repository.auth.switchingAccountKey.collectAsState()
    val syncState by repository.userSettings.accountSyncState.collectAsState()
    val editorDefaults by repository.userSettings.editorDefaults.collectAsState()
    val feedDefaults by repository.userSettings.feedDefaults.collectAsState()
    val readingDisplayDefaults by repository.userSettings.readingDisplayDefaults.collectAsState()
    val contentRatingPolicy by repository.userSettings.contentRatingPolicy.collectAsState()
    val resolvedTitleDisplay by repository.userSettings.resolvedAchievementTitleDisplay.collectAsState()

    val themeMode by repository.preferences.themeMode.collectAsState(initial = 0)
    val themeSeedIndex by repository.preferences.themeSeedIndex.collectAsState(initial = 0)
    val immersiveThemeEnabled by repository.preferences.immersiveThemeEnabled.collectAsState(initial = false)
    val fontScale by repository.preferences.fontScale.collectAsState(initial = 1.0f)
    val headingWeightOffset by repository.preferences.headingWeightOffset.collectAsState(initial = 0)
    val bodyWeightOffset by repository.preferences.bodyWeightOffset.collectAsState(initial = 0)
    val pageTransitionMode by repository.preferences.pageTransitionMode.collectAsState(initial = 1)
    val linkOpenMode by repository.preferences.linkOpenMode.collectAsState(initial = 0)
    val linkModeFabEnabled by repository.preferences.linkModeFabEnabled.collectAsState(initial = false)
    val analyticsEnabled by repository.preferences.analyticsEnabled.collectAsState(initial = true)
    val editingFeaturesEnabled by repository.preferences.editingFeaturesEnabled.collectAsState(initial = true)
    val localEditorPrefs by repository.preferences.localEditorPreferences.collectAsState(
        initial = LocalEditorPreferences()
    )
    val parserFunctionDocStatus by repository.parserFunctionDocs.status.collectAsState()

    LaunchedEffect(Unit) {
        repository.parserFunctionDocs.ensureLoaded()
    }

    var showLoginSheet by remember { mutableStateOf(false) }
    var isAddingAccountMode by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    var isLoggingOut by remember { mutableStateOf(false) }
    var showParserFunctionDocCacheSheet by remember { mutableStateOf(false) }

    var currentPageName by rememberSaveable { mutableStateOf(SettingsSubPage.ROOT.name) }
    val currentPage = remember(currentPageName) {
        runCatching { SettingsSubPage.valueOf(currentPageName) }.getOrDefault(SettingsSubPage.ROOT)
    }

    fun navigateTo(page: SettingsSubPage) {
        currentPageName = page.name
    }

    fun navigateBack() {
        when (currentPage) {
            SettingsSubPage.ROOT -> onBack()
            SettingsSubPage.EDITOR_VIEW -> currentPageName = SettingsSubPage.EDITOR.name
            else -> currentPageName = SettingsSubPage.ROOT.name
        }
    }

    BackHandler(enabled = currentPage != SettingsSubPage.ROOT) {
        navigateBack()
    }

    val loggedInUser = (authState as? AuthSessionState.LoggedIn)?.user
    val isLoggedIn = loggedInUser != null

    LaunchedEffect(repository.userSettings) {
        repository.userSettings.syncErrors.collect { event ->
            val result = snackbarHostState.showSnackbar(
                message = event.message,
                actionLabel = if (event.canRetry) "重试" else null,
                withDismissAction = true,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed && event.canRetry) {
                repository.userSettings.retryLastFailedUpdate()
            }
        }
    }

    val openWebPreferences: () -> Unit = {
        val prefsUrl = ThbWikiSiteConfig.articleUrl("特殊:参数设置")
        val opened = ExternalBrowserLauncher.openInExternalBrowser(context, prefsUrl)
        if (!opened) {
            scope.launch {
                snackbarHostState.showSnackbar("未找到可用的外部浏览器")
            }
        }
    }

    AnimatedContent(
        targetState = currentPage,
        transitionSpec = {
            if (reduceMotion) {
                fadeIn(snap()) togetherWith fadeOut(snap())
            } else if (targetState.depth >= initialState.depth) {
                (slideInHorizontally(tween(220)) { it / 6 } + fadeIn(tween(180))) togetherWith
                    (slideOutHorizontally(tween(220)) { -it / 10 } + fadeOut(tween(140)))
            } else {
                (slideInHorizontally(tween(220)) { -it / 6 } + fadeIn(tween(180))) togetherWith
                    (slideOutHorizontally(tween(220)) { it / 10 } + fadeOut(tween(140)))
            }
        },
        modifier = modifier,
        label = "settingsSubPageRouter"
    ) { page ->
        when (page) {
            SettingsSubPage.ROOT -> {
                val accountSummaryText = when {
                    loggedInUser != null && savedAccounts.size > 1 ->
                        "${loggedInUser.username} (+${savedAccounts.size - 1})"
                    loggedInUser != null -> loggedInUser.username
                    savedAccounts.isNotEmpty() -> "${savedAccounts.size} 个已保存"
                    else -> null
                }
                SettingsRootPage(
                    loggedInUsername = accountSummaryText,
                    currentTitleLabel = resolvedTitleDisplay,
                    themeMode = themeMode,
                    onThemeModeChange = { mode ->
                        scope.launch { repository.preferences.setThemeMode(mode) }
                    },
                    showFeedback = BuildConfig.ANALYTICS_ENABLED,
                    snackbarHostState = snackbarHostState,
                    onBack = onBack,
                    onOpenAccount = { navigateTo(SettingsSubPage.ACCOUNT) },
                    onOpenTitlesAndAchievements = onOpenTitlesAndAchievements,
                    onOpenAppearance = { navigateTo(SettingsSubPage.APPEARANCE) },
                    onOpenContentRating = { navigateTo(SettingsSubPage.CONTENT_RATING) },
                    onOpenEditor = { navigateTo(SettingsSubPage.EDITOR) },
                    onOpenFeed = { navigateTo(SettingsSubPage.FEED) },
                    onOpenPrivacySite = { navigateTo(SettingsSubPage.PRIVACY_SITE) },
                    onOpenSpecialPages = { onOpenSpecialTarget("特殊:特殊页面") },
                    onOpenFeedback = { navigateTo(SettingsSubPage.FEEDBACK) },
                    onOpenAbout = { navigateTo(SettingsSubPage.ABOUT) }
                )
            }

            SettingsSubPage.ACCOUNT -> {
                SettingsAccountSubScreen(
                    authState = authState,
                    syncState = syncState,
                    savedAccounts = savedAccounts,
                    switchingAccountKey = switchingAccountKey,
                    snackbarHostState = snackbarHostState,
                    onBack = ::navigateBack,
                    onRequestLogin = {
                        isAddingAccountMode = false
                        showLoginSheet = true
                    },
                    onRequestAddAccount = {
                        isAddingAccountMode = true
                        showLoginSheet = true
                    },
                    onSwitchAccount = { target ->
                        scope.launch {
                            val result = repository.auth.switchAccount(target.accountKey)
                            result.onSuccess { switched ->
                                Toast.makeText(
                                    context,
                                    "已切换至 ${switched.username}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                snackbarHostState.showSnackbar(
                                    err.message?.takeIf { it.isNotBlank() } ?: "切换账号失败"
                                )
                            }
                        }
                    },
                    onRemoveSavedAccount = { target ->
                        scope.launch {
                            repository.auth.removeSavedAccount(target.accountKey)
                            snackbarHostState.showSnackbar("已移除 ${target.username}")
                        }
                    },
                    onOpenUserProfile = onOpenUserProfile,
                    onRefreshSync = {
                        repository.userSettings.refreshRemoteOptions(emitErrorOnFailure = true)
                    },
                    onOpenWebPreferences = openWebPreferences,
                    onRequestLogout = { showLogoutDialog = true }
                )
            }

            SettingsSubPage.APPEARANCE -> {
                SettingsAppearanceSubScreen(
                    themeSeedIndex = themeSeedIndex,
                    onThemeSeedChange = { idx ->
                        scope.launch { repository.preferences.setThemeSeedIndex(idx) }
                    },
                    immersiveThemeEnabled = immersiveThemeEnabled,
                    onImmersiveThemeChange = { enabled ->
                        scope.launch { repository.preferences.setImmersiveThemeEnabled(enabled) }
                    },
                    fontScale = fontScale,
                    onFontScaleChange = { scale ->
                        scope.launch { repository.preferences.setFontScale(scale) }
                    },
                    headingWeightOffset = headingWeightOffset,
                    onHeadingWeightOffsetChange = { offset ->
                        scope.launch { repository.preferences.setHeadingWeightOffset(offset) }
                    },
                    bodyWeightOffset = bodyWeightOffset,
                    onBodyWeightOffsetChange = { offset ->
                        scope.launch { repository.preferences.setBodyWeightOffset(offset) }
                    },
                    pageTransitionMode = pageTransitionMode,
                    onPageTransitionModeChange = { mode ->
                        scope.launch { repository.preferences.setPageTransitionMode(mode) }
                    },
                    linkOpenMode = linkOpenMode,
                    onLinkOpenModeChange = { mode ->
                        scope.launch { repository.preferences.setLinkOpenMode(mode) }
                    },
                    linkModeFabEnabled = linkModeFabEnabled,
                    onLinkModeFabEnabledChange = { enabled ->
                        scope.launch { repository.preferences.setLinkModeFabEnabled(enabled) }
                    },
                    showHiddenCategories = readingDisplayDefaults.showHiddenCategories,
                    onShowHiddenCategoriesChange = { show ->
                        repository.userSettings.setShowHiddenCategories(show)
                    },
                    isLoggedIn = isLoggedIn,
                    snackbarHostState = snackbarHostState,
                    onBack = ::navigateBack
                )
            }

            SettingsSubPage.CONTENT_RATING -> {
                SettingsContentRatingSubScreen(
                    policy = contentRatingPolicy,
                    isLoggedIn = isLoggedIn,
                    snackbarHostState = snackbarHostState,
                    onBack = ::navigateBack,
                    onRequestLogin = { showLoginSheet = true },
                    onShowR15Change = { repository.userSettings.setShowR15(it) },
                    onShowR18Change = { repository.userSettings.setShowR18(it) },
                    onShowR18GChange = { repository.userSettings.setShowR18G(it) }
                )
            }

            SettingsSubPage.EDITOR -> {
                SettingsEditorSubScreen(
                    editingFeaturesEnabled = editingFeaturesEnabled,
                    onEditingFeaturesEnabledChange = { enabled ->
                        scope.launch { repository.preferences.setEditingFeaturesEnabled(enabled) }
                    },
                    editorDefaults = editorDefaults,
                    isLoggedIn = isLoggedIn,
                    snackbarHostState = snackbarHostState,
                    onBack = ::navigateBack,
                    onRequestLogin = { showLoginSheet = true },
                    onOpenEditorView = { navigateTo(SettingsSubPage.EDITOR_VIEW) },
                    parserFunctionDocStatus = parserFunctionDocStatus,
                    onOpenParserFunctionDocCache = { showParserFunctionDocCacheSheet = true },
                    onMinorDefaultChange = { repository.userSettings.setMinorDefault(it) },
                    onForceEditSummaryChange = { repository.userSettings.setForceEditSummary(it) },
                    onUseEditWarningChange = { repository.userSettings.setUseEditWarning(it) },
                    onEditFontChange = { repository.userSettings.setEditFont(it) }
                )
            }

            SettingsSubPage.EDITOR_VIEW -> {
                SettingsEditorViewSubScreen(
                    localEditorPrefs = localEditorPrefs,
                    onLocalEditorPrefsChange = { transform ->
                        scope.launch { repository.preferences.updateLocalEditorPreferences(transform) }
                    },
                    snackbarHostState = snackbarHostState,
                    onBack = ::navigateBack
                )
            }

            SettingsSubPage.FEED -> {
                SettingsFeedSubScreen(
                    feedDefaults = feedDefaults,
                    isLoggedIn = isLoggedIn,
                    snackbarHostState = snackbarHostState,
                    onBack = ::navigateBack,
                    onRequestLogin = { showLoginSheet = true },
                    onRecentChangesDaysChange = { repository.userSettings.setRecentChangesDays(it) },
                    onRecentChangesLimitChange = { repository.userSettings.setRecentChangesLimit(it) },
                    onRecentChangesHideMinorChange = { repository.userSettings.setRecentChangesHideMinor(it) },
                    onWatchlistDaysChange = { repository.userSettings.setWatchlistDays(it) },
                    onWatchlistLimitChange = { repository.userSettings.setWatchlistLimit(it) },
                    onWatchlistHideMinorChange = { repository.userSettings.setWatchlistHideMinor(it) }
                )
            }

            SettingsSubPage.PRIVACY_SITE -> {
                SettingsPrivacySiteSubScreen(
                    analyticsEnabled = analyticsEnabled,
                    onAnalyticsEnabledChange = { enabled ->
                        scope.launch { repository.preferences.setAnalyticsEnabled(enabled) }
                    },
                    canSwitchSite = EditSubmissionPolicy.isPrivilegedEditor(loggedInUser),
                    snackbarHostState = snackbarHostState,
                    onBack = ::navigateBack
                )
            }

            SettingsSubPage.FEEDBACK -> {
                SettingsFeedbackSubScreen(
                    snackbarHostState = snackbarHostState,
                    onBack = ::navigateBack
                )
            }

            SettingsSubPage.ABOUT -> {
                SettingsAboutSubScreen(
                    snackbarHostState = snackbarHostState,
                    onBack = ::navigateBack,
                    onOpenUserProfile = onOpenUserProfile
                )
            }
        }
    }

    if (showLoginSheet) {
        AuthLoginSheet(
            authRepository = repository.auth,
            contextHint = if (isAddingAccountMode) {
                "添加后可在设置中切换"
            } else {
                "同步偏好与编辑设置"
            },
            isAddingAccount = isAddingAccountMode,
            onDismiss = {
                showLoginSheet = false
                isAddingAccountMode = false
            },
            onLoginSuccess = { user ->
                Toast.makeText(
                    context,
                    if (isAddingAccountMode) "已添加并切换至 ${user.username}" else "已登录为 ${user.username}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    if (showLogoutDialog) {
        val currentName = loggedInUser?.username.orEmpty()
        AuthLogoutConfirmDialog(
            username = currentName.ifBlank { "当前用户" },
            isLoggingOut = isLoggingOut,
            onDismiss = { showLogoutDialog = false },
            onConfirmLogout = {
                if (isLoggingOut) return@AuthLogoutConfirmDialog
                isLoggingOut = true
                scope.launch {
                    repository.auth.logout()
                    isLoggingOut = false
                    showLogoutDialog = false
                    Toast.makeText(context, "已退出登录", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    if (showParserFunctionDocCacheSheet) {
        ParserFunctionDocCacheSheet(
            status = parserFunctionDocStatus,
            onDismiss = { showParserFunctionDocCacheSheet = false },
            onDownloadOrUpdate = {
                scope.launch {
                    val result = repository.parserFunctionDocs.downloadLatest()
                    if (result.isSuccess) {
                        snackbarHostState.showSnackbar("已更新解析函数文档")
                    }
                }
            },
            onCheckUpdates = {
                scope.launch {
                    val hasUpdate = repository.parserFunctionDocs.checkForUpdates(force = true).getOrDefault(false)
                    snackbarHostState.showSnackbar(
                        if (hasUpdate) "发现新版本，可更新文档" else "当前已是最新版本"
                    )
                }
            },
            onClearCache = {
                scope.launch {
                    repository.parserFunctionDocs.clearCache()
                    snackbarHostState.showSnackbar("已清除解析函数文档缓存")
                }
            }
        )
    }
}

@Composable
private fun SettingsRootPage(
    loggedInUsername: String?,
    currentTitleLabel: String?,
    themeMode: Int,
    onThemeModeChange: (Int) -> Unit,
    showFeedback: Boolean,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenTitlesAndAchievements: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenContentRating: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenFeed: () -> Unit,
    onOpenPrivacySite: () -> Unit,
    onOpenSpecialPages: () -> Unit,
    onOpenFeedback: () -> Unit,
    onOpenAbout: () -> Unit
) {
    NeuralSettingsPageScaffold(
        title = "设置",
        onBack = onBack,
        snackbarHostState = snackbarHostState
    ) {
        item(key = "root_account_group") {
            NeuralSettingsCard {
                NeuralSettingsNavRow(
                    title = "管理账号",
                    trailingValue = loggedInUsername ?: "未登录",
                    leadingIcon = Icons.Outlined.PersonOutline,
                    onClick = onOpenAccount
                )
                NeuralSettingsDivider()
                NeuralSettingsNavRow(
                    title = "头衔与成就",
                    trailingValue = currentTitleLabel?.takeIf { it.isNotBlank() },
                    leadingIcon = Icons.Outlined.EmojiEvents,
                    onClick = onOpenTitlesAndAchievements
                )
            }
        }

        item(key = "root_preferences_group") {
            Column(modifier = Modifier.fillMaxWidth()) {
                NeuralSettingsSectionLabel("偏好设置")
                NeuralSettingsCard {
                    NeuralSettingsPickerRow(
                        title = "主题",
                        options = THEME_MODE_LABELS,
                        selectedIndex = themeMode.coerceIn(0, 2),
                        onSelect = onThemeModeChange,
                        leadingIcon = Icons.Outlined.Brightness6
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsNavRow(
                        title = "外观与阅读",
                        leadingIcon = Icons.Outlined.Palette,
                        onClick = onOpenAppearance
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsNavRow(
                        title = "内容分级",
                        leadingIcon = Icons.Outlined.Shield,
                        onClick = onOpenContentRating
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsNavRow(
                        title = "编辑",
                        leadingIcon = Icons.Outlined.EditNote,
                        onClick = onOpenEditor
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsNavRow(
                        title = "动态与监视",
                        leadingIcon = Icons.Outlined.History,
                        onClick = onOpenFeed
                    )
                }
            }
        }

        item(key = "root_support_group") {
            Column(modifier = Modifier.fillMaxWidth()) {
                NeuralSettingsSectionLabel("数据与支持")
                NeuralSettingsCard {
                    NeuralSettingsNavRow(
                        title = "隐私与站点",
                        leadingIcon = Icons.Outlined.Public,
                        onClick = onOpenPrivacySite
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsNavRow(
                        title = "特殊页面",
                        leadingIcon = Icons.Outlined.Apps,
                        onClick = onOpenSpecialPages
                    )
                    if (showFeedback) {
                        NeuralSettingsDivider()
                        NeuralSettingsNavRow(
                            title = "发送反馈",
                            leadingIcon = Icons.Outlined.Feedback,
                            onClick = onOpenFeedback
                        )
                    }
                    NeuralSettingsDivider()
                    NeuralSettingsNavRow(
                        title = "关于",
                        leadingIcon = Icons.Outlined.Info,
                        onClick = onOpenAbout
                    )
                }
            }
        }
    }
}
