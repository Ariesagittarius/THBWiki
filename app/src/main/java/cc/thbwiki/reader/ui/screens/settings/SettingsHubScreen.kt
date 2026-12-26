package cc.thbwiki.reader.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.settings.AccountSettingsSyncState
import cc.thbwiki.reader.ui.components.AuthLoginSheet
import cc.thbwiki.reader.ui.components.AuthLogoutConfirmDialog
import cc.thbwiki.reader.ui.navigation.ExternalBrowserLauncher
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
import kotlinx.coroutines.launch

/**
 * Pure-native Material 3 Expressive Settings Center unifying local device preferences and
 * MediaWiki remote account preferences via [WikiRepository.userSettings].
 */
@Composable
fun SettingsHubScreen(
    repository: WikiRepository,
    onBack: () -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onOpenTitlesAndAchievements: () -> Unit = {},
    onOpenWatchlist: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val adaptive = rememberThbAdaptiveMetrics()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val authState by repository.auth.sessionState.collectAsState()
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

    var showLoginSheet by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    var isLoggingOut by remember { mutableStateOf(false) }

    val loggedInUser = (authState as? AuthSessionState.LoggedIn)?.user
    val isLoggedIn = loggedInUser != null

    // Surface remote preference sync/rollback failures via Snackbar with direct retry action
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

    val topSubtitle = when (val s = syncState) {
        is AccountSettingsSyncState.LoggedOut -> "外观、阅读与本地偏好"
        is AccountSettingsSyncState.Syncing -> if (s.isSaving) "正在保存账号偏好…" else "正在同步账号偏好…"
        is AccountSettingsSyncState.Synced -> "已登录 ${loggedInUser?.username.orEmpty()} · 偏好已同步"
        is AccountSettingsSyncState.Error -> "同步未完成，可下拉或点击刷新重试"
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding()
            )
        },
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        text = "设置",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                subtitle = {
                    Text(
                        text = topSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = adaptive.browseMaxWidth)
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    start = adaptive.browseHorizontalPadding,
                    end = adaptive.browseHorizontalPadding,
                    top = 8.dp,
                    bottom = 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // 0. Top compact account banner card
                item(key = "settings_account_banner") {
                    SettingsAccountBannerCard(
                        authState = authState,
                        syncState = syncState,
                        onRequestLogin = { showLoginSheet = true },
                        onOpenUserProfile = onOpenUserProfile,
                        onRefreshSync = {
                            repository.userSettings.refreshRemoteOptions(emitErrorOnFailure = true)
                        },
                        onRequestLogout = { showLogoutDialog = true }
                    )
                }

                // 1. Account & profile info + titles/achievements + web security entry
                item(key = "settings_account_profile") {
                    SettingsAccountProfileSection(
                        user = loggedInUser,
                        currentTitleLabel = resolvedTitleDisplay,
                        onOpenTitlesAndAchievements = onOpenTitlesAndAchievements,
                        onOpenWebPreferences = {
                            val prefsUrl = ThbWikiSiteConfig.articleUrl("特殊:参数设置")
                            val opened = ExternalBrowserLauncher.openInExternalBrowser(context, prefsUrl)
                            if (!opened) {
                                scope.launch {
                                    snackbarHostState.showSnackbar("未找到可用的外部浏览器")
                                }
                            }
                        }
                    )
                }

                // 2. Appearance & reading (local prefs + remote showhiddencats)
                item(key = "settings_appearance") {
                    SettingsAppearanceSection(
                        themeMode = themeMode,
                        onThemeModeChange = { mode ->
                            scope.launch { repository.preferences.setThemeMode(mode) }
                        },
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
                        isLoggedIn = isLoggedIn
                    )
                }

                // 2.5 Content rating & safety (THBWiki MediaContentRating custom extension)
                item(key = "settings_content_rating") {
                    SettingsContentRatingSection(
                        policy = contentRatingPolicy,
                        isLoggedIn = isLoggedIn,
                        onRequestLogin = { showLoginSheet = true },
                        onShowR15Change = { repository.userSettings.setShowR15(it) },
                        onShowR18Change = { repository.userSettings.setShowR18(it) },
                        onShowR18GChange = { repository.userSettings.setShowR18G(it) }
                    )
                }

                // 3. Editor preferences (account synced)
                item(key = "settings_editor") {
                    SettingsEditorSection(
                        editorDefaults = editorDefaults,
                        isLoggedIn = isLoggedIn,
                        onRequestLogin = { showLoginSheet = true },
                        onMinorDefaultChange = { repository.userSettings.setMinorDefault(it) },
                        onForceEditSummaryChange = { repository.userSettings.setForceEditSummary(it) },
                        onUseEditWarningChange = { repository.userSettings.setUseEditWarning(it) },
                        onEditFontChange = { repository.userSettings.setEditFont(it) }
                    )
                }

                // 4. Recent changes & watchlist preferences (account synced)
                item(key = "settings_feed") {
                    SettingsFeedSection(
                        feedDefaults = feedDefaults,
                        isLoggedIn = isLoggedIn,
                        onRequestLogin = { showLoginSheet = true },
                        onRecentChangesDaysChange = { repository.userSettings.setRecentChangesDays(it) },
                        onRecentChangesLimitChange = { repository.userSettings.setRecentChangesLimit(it) },
                        onRecentChangesHideMinorChange = { repository.userSettings.setRecentChangesHideMinor(it) },
                        onWatchlistDaysChange = { repository.userSettings.setWatchlistDays(it) },
                        onWatchlistLimitChange = { repository.userSettings.setWatchlistLimit(it) },
                        onWatchlistHideMinorChange = { repository.userSettings.setWatchlistHideMinor(it) },
                        onOpenWatchlist = onOpenWatchlist
                    )
                }

                // 5. Storage, privacy & version info
                item(key = "settings_privacy_about") {
                    SettingsPrivacyAboutSection(
                        analyticsEnabled = analyticsEnabled,
                        onAnalyticsEnabledChange = { enabled ->
                            scope.launch { repository.preferences.setAnalyticsEnabled(enabled) }
                        },
                        modifier = Modifier.navigationBarsPadding()
                    )
                }
            }
        }
    }

    if (showLoginSheet) {
        AuthLoginSheet(
            authRepository = repository.auth,
            contextHint = "登录后自动同步编辑、最近更改与隐藏分类设置",
            onDismiss = { showLoginSheet = false },
            onLoginSuccess = { user ->
                Toast.makeText(context, "已登录为 ${user.username}", Toast.LENGTH_SHORT).show()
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
                    Toast.makeText(context, "已退出登录并清除本地会话", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
}
