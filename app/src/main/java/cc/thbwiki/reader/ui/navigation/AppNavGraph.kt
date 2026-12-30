package cc.thbwiki.reader.ui.navigation

import androidx.activity.BackEventCompat
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import cc.thbwiki.reader.BuildConfig
import cc.thbwiki.reader.analytics.AnalyticsBridge
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.editor.ArticleEditRequest
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.network.AppUpdateNotice
import cc.thbwiki.reader.data.network.UpdateNoticeService
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.components.LocalEditingCapabilities
import cc.thbwiki.reader.ui.components.TouhouSparkleIcon
import cc.thbwiki.reader.ui.components.claritySafeHazeBackdrop
import cc.thbwiki.reader.ui.components.editor.CreatePageSheet
import cc.thbwiki.reader.ui.screens.ExploreScreen
import cc.thbwiki.reader.ui.screens.HomeScreen
import cc.thbwiki.reader.ui.screens.LibraryScreen
import cc.thbwiki.reader.ui.screens.MemberDirectoryScreen
import cc.thbwiki.reader.ui.screens.NotificationsScreen
import cc.thbwiki.reader.ui.screens.RecentChangesScreen
import cc.thbwiki.reader.ui.screens.SearchScreen
import cc.thbwiki.reader.ui.screens.SearchSessionCache
import cc.thbwiki.reader.ui.screens.SitewideCommentsScreen
import cc.thbwiki.reader.ui.screens.UserProfileScreen
import cc.thbwiki.reader.ui.screens.WatchlistScreen
import cc.thbwiki.reader.ui.screens.settings.SettingsHubScreen
import cc.thbwiki.reader.ui.screens.settings.TitlesAndAchievementsScreen
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
import cc.thbwiki.reader.ui.viewmodel.OverlayStackStoreViewModel
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
object HomeRoute

@Serializable
object ExploreRoute

@Serializable
object LibraryRoute

@Serializable
object SearchRoute

@Serializable
object MemberDirectoryRoute

@Serializable
object RecentChangesRoute

@Serializable
object SettingsRoute

@Serializable
object TitlesAndAchievementsRoute

@Serializable
object WatchlistRoute

@Serializable
object NotificationsRoute

@Serializable
object SitewideCommentsRoute

@Serializable
object TemplateBrowserRoute

@Serializable
data class TemplateInspectorRoute(
    val templateName: String
)

@Serializable
data class SpecialDiffRoute(
    val fromRevId: Long = 0L,
    val toRevId: Long = 0L,
    val relative: String = ""
)

@Serializable
data class SpecialPermalinkRoute(
    val revId: Long = 0L
)

@Serializable
data class SpecialWhatLinksHereRoute(
    val targetTitle: String = "",
    val namespaceId: Int = -1,
    val hideLinks: Boolean = false,
    val hideTransclusions: Boolean = false,
    val hideRedirects: Boolean = false,
    val hideImages: Boolean = false
)

@Serializable
data class SpecialPrefixIndexRoute(
    val prefix: String = "",
    val namespaceId: Int = 0,
    val hideRedirects: Boolean = false
)

@Serializable
data class SpecialAllPagesRoute(
    val from: String = "",
    val namespaceId: Int = 0,
    val hideRedirects: Boolean = false
)

@Serializable
data class SpecialLogRoute(
    val logType: String = "",
    val user: String = "",
    val targetPage: String = ""
)

@Serializable
data class SpecialCategoriesRoute(
    val from: String = ""
)

@Serializable
object SpecialStatisticsRoute

@Serializable
object SpecialVersionRoute

@Serializable
object SpecialPagesRoute

@Serializable
data class SpecialListFilesRoute(
    val initialUser: String = "",
    val initialPrefix: String = "",
    val preferNewest: Boolean = true
)

@Serializable
data class SpecialNewPagesRoute(
    val namespaceId: Int = -1,
    val excludeRedirects: Boolean = true,
    val creator: String = ""
)

@Serializable
data class SpecialCategoryTreeRoute(
    val rootCategory: String = ""
)

@Serializable
data class SpecialQueryPageRoute(
    val boardId: String = "longpages"
)

@Serializable
data class SpecialRecentChangesLinkedRoute(
    val targetTitle: String = "",
    val showLinkedTo: Boolean = false,
    val namespaceId: Int = -1,
    val days: Int = 7,
    val hideMinor: Boolean = false,
    val hideBots: Boolean = true
)

@Serializable
data class SpecialPageInfoRoute(
    val targetTitle: String = ""
)

@Serializable
data class SpecialCiteThisPageRoute(
    val targetTitle: String = "",
    val revId: Long = 0L
)

@Serializable
data class SpecialTopUsersRoute(
    val period: String = "all"
)

@Serializable
data class SpecialContributionScoresRoute(
    val period: String = "7"
)

@Serializable
data class ArticleRoute(
    val title: String,
    val queryParams: Map<String, String> = emptyMap()
)

@Serializable
data class UserProfileRoute(
    val encodedUsername: String,
    val userId: Int = 0,
    val initialTab: Int = 0
) {
    fun decodedUsername(): String = WikiUserIdentity.decodeRouteUsername(encodedUsername)

    companion object {
        fun create(username: String, userId: Int = 0, initialTab: Int = 0): UserProfileRoute {
            val normalized = WikiUserIdentity.normalizeUsername(username).ifBlank { "匿名访客" }
            return UserProfileRoute(
                encodedUsername = WikiUserIdentity.encodeRouteUsername(normalized),
                userId = userId.coerceAtLeast(0),
                initialTab = initialTab.coerceIn(0, 1)
            )
        }
    }
}

private data class BottomNavTab(
    val label: String,
    val icon: ImageVector,
    val route: Any
)

@Composable
fun ThbWikiNavRoot(
    repository: WikiRepository,
    initialArticleTitle: String? = null,
    incomingArticleRequest: Pair<Long, String>? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    var exploreTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var exploreTabRequestSeq by rememberSaveable { mutableIntStateOf(0) }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

    val dismissedUpdateId by repository.preferences.dismissedUpdateId.collectAsState(initial = "")
    var activeUpdateNotice by remember { mutableStateOf<AppUpdateNotice?>(null) }
    var pendingSpecialWebFallback by remember { mutableStateOf<SpecialPageDestination.WebFallback?>(null) }
    var pendingSpecialDirectedRequest by remember { mutableStateOf<SpecialDirectedRequest?>(null) }
    val navAuthState by repository.auth.sessionState.collectAsState()
    val navLoggedInUserId = (navAuthState as? AuthSessionState.LoggedIn)?.user?.userId

    LaunchedEffect(navLoggedInUserId) {
        if (navLoggedInUserId != null) {
            runCatching { repository.notifications.refreshUnreadCount() }
        } else {
            repository.notifications.clearCachedState()
        }
    }

    LaunchedEffect(Unit) {
        if (!BuildConfig.SELF_UPDATE_ENABLED) return@LaunchedEffect
        val fetched = UpdateNoticeService.fetchLatestNotice() ?: return@LaunchedEffect
        val valid = UpdateNoticeService.shouldShowUpdate(
            notice = fetched,
            currentVersionCode = BuildConfig.VERSION_CODE,
            currentVersionName = BuildConfig.VERSION_NAME
        )
        if (valid) {
            activeUpdateNotice = fetched
        }
    }

    val topTabs = listOf(
        BottomNavTab("首页", Icons.Rounded.Home, HomeRoute),
        BottomNavTab("图鉴", Icons.Rounded.Explore, ExploreRoute),
        BottomNavTab("历史", Icons.Rounded.History, LibraryRoute)
    )

    val showBottomBar = currentDest == null ||
        currentDest.hasRoute<HomeRoute>() ||
        currentDest.hasRoute<ExploreRoute>() ||
        currentDest.hasRoute<LibraryRoute>()

    val startDestination: Any = HomeRoute

    // Scroll-reactive bottom bar visibility with smooth hysteresis
    var bottomBarVisible by remember { mutableStateOf(true) }
    var originTabLabel by rememberSaveable { mutableStateOf("首页") }
    val overlayStoreVm: OverlayStackStoreViewModel = viewModel()
    val articleStack = remember {
        val restored = restoreOverlayStackFromHandle(overlayStoreVm.rootSavedStateHandle)
        mutableStateListOf<ReaderOverlayEntry>().apply {
            if (restored != null) {
                addAll(restored)
            } else if (!initialArticleTitle.isNullOrBlank()) {
                val parsed = WikiTargetRef.parse(initialArticleTitle)
                val directUser = if (parsed.queryParams.isEmpty() && parsed.fragment == null) {
                    WikiUserIdentity.extractDirectUserPageName(initialArticleTitle)
                } else {
                    null
                }
                if (directUser != null) {
                    val userRoute = UserProfileRoute.create(directUser, 0)
                    add(
                        ReaderOverlayEntry.UserProfile(
                            encodedUsername = userRoute.encodedUsername,
                            username = userRoute.decodedUsername(),
                            userId = userRoute.userId
                        )
                    )
                } else {
                    val clean = parsed.pageTitle.ifBlank { initialArticleTitle }
                    add(
                        ReaderOverlayEntry.Article(
                            rawTitle = initialArticleTitle,
                            cleanTitle = clean,
                            queryParams = parsed.queryParams
                        )
                    )
                }
            }
        }
    }

    val pageTransitionMode by repository.preferences.pageTransitionMode.collectAsState(initial = 1)
    val linkOpenMode by repository.preferences.linkOpenMode.collectAsState(initial = 0)
    val emphasizedDecelerate = remember { CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f) }
    val emphasizedAccelerate = remember { CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f) }

    // Real 2-phase predictive back & direct-back state for ArticleStack
    var containerWidthPx by remember { mutableFloatStateOf(1080f) }
    var containerHeightPx by remember { mutableFloatStateOf(2400f) }
    val enterProgress = remember { Animatable(1f) }
    val backProgress = remember { Animatable(0f) }
    val verticalFloatPx = remember { Animatable(0f) }
    val exitAlpha = remember { Animatable(1f) }
    var activeSwipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_RIGHT) }
    var isDraggingBack by remember { mutableStateOf(false) }
    var isEjectingBack by remember { mutableStateOf(false) }
    var isDirectFadingOut by remember { mutableStateOf(false) }
    var isInPlaceReplacing by remember { mutableStateOf(false) }
    val editingCapabilities = LocalEditingCapabilities.current
    val initialRestoredEditor = remember {
        if (editingCapabilities.canOpenEditor) {
            restoreActiveEditorFromHandle(overlayStoreVm.rootSavedStateHandle)
        } else {
            null
        }
    }
    var activeEditorRequest by remember { mutableStateOf<ArticleEditRequest?>(initialRestoredEditor?.first) }
    var activeEditorSessionId by remember { mutableStateOf<String?>(initialRestoredEditor?.second) }
    var lastEditorRequest by remember { mutableStateOf<ArticleEditRequest?>(initialRestoredEditor?.first) }
    var lastEditorSessionId by remember { mutableStateOf<String?>(initialRestoredEditor?.second) }
    var exitingEditorSessionId by remember { mutableStateOf<String?>(null) }
    var showCreatePageSheet by remember { mutableStateOf(false) }
    val setActiveEditorRequest: (ArticleEditRequest?) -> Unit = { req ->
        val sanitized = editingCapabilities.sanitizeEditorRequest(req)
        if (sanitized == null) {
            if (activeEditorSessionId != null) {
                exitingEditorSessionId = activeEditorSessionId
            }
            activeEditorRequest = null
            activeEditorSessionId = null
        } else {
            val nextSessionId = if (activeEditorRequest == null) {
                UUID.randomUUID().toString()
            } else {
                activeEditorSessionId ?: UUID.randomUUID().toString()
            }
            exitingEditorSessionId = null
            activeEditorRequest = sanitized
            activeEditorSessionId = nextSessionId
            lastEditorRequest = sanitized
            lastEditorSessionId = nextSessionId
        }
    }
    LaunchedEffect(editingCapabilities.canOpenEditor) {
        if (!editingCapabilities.canOpenEditor) {
            setActiveEditorRequest(null)
            showCreatePageSheet = false
        }
    }
    LaunchedEffect(overlayStoreVm) {
        snapshotFlow {
            Triple(
                articleStack.toList(),
                activeEditorRequest,
                activeEditorSessionId to exitingEditorSessionId
            )
        }.collect { (entries, editorReq, sessionPair) ->
            val (curEditorSid, exitingSid) = sessionPair
            saveOverlayStackToHandle(overlayStoreVm.rootSavedStateHandle, entries)
            saveActiveEditorToHandle(overlayStoreVm.rootSavedStateHandle, editorReq, curEditorSid)
            val activeKeys = buildSet {
                entries.forEach { add("overlay_${it.pageId}") }
                if (!curEditorSid.isNullOrBlank()) add("editor_$curEditorSid")
                if (!exitingSid.isNullOrBlank()) add("editor_$exitingSid")
            }
            overlayStoreVm.retainActiveKeys(activeKeys)
        }
    }
    var articlePublishRefreshMap by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }

    val updateArticleInPlace: (String) -> Unit = { rawTitle ->
        val currentTop = articleStack.lastOrNull()
        if (currentTop is ReaderOverlayEntry.Article && !isEjectingBack && !isDirectFadingOut) {
            val parsed = WikiTargetRef.parse(rawTitle)
            val resolvedRef = if (parsed.isSamePageQuery) {
                parsed.copy(pageTitle = currentTop.cleanTitle)
            } else {
                parsed
            }
            val clean = resolvedRef.pageTitle.ifBlank { currentTop.cleanTitle }
            val routeTarget = resolvedRef.toRouteTarget().ifBlank { rawTitle }
            isDraggingBack = false
            isInPlaceReplacing = true
            // Keep BOTH slotId and pageId so same-page `#urlget` parameter changes never push onto the
            // back stack and never tear down / flash the ArticleScreen composable.
            articleStack[articleStack.lastIndex] = currentTop.copy(
                rawTitle = routeTarget,
                cleanTitle = clean,
                queryParams = resolvedRef.queryParams,
                inPlaceReloadNonce = currentTop.inPlaceReloadNonce + 1,
                initialRevisionSnapshot = null
            )
        }
    }

    val openUserProfileWithTab: (String, Int, Int) -> Unit = { rawUsername, userId, initialTab ->
        if (!isEjectingBack && !isDirectFadingOut) {
            val route = UserProfileRoute.create(rawUsername, userId, initialTab)
            val decoded = route.decodedUsername()
            if (articleStack.isEmpty()) {
                navController.navigate(route) {
                    launchSingleTop = false
                }
            } else {
                val topProfile = articleStack.lastOrNull() as? ReaderOverlayEntry.UserProfile
                if (topProfile == null ||
                    !topProfile.username.equals(decoded, ignoreCase = true) ||
                    topProfile.initialTab != route.initialTab
                ) {
                    isDraggingBack = false
                    isInPlaceReplacing = false
                    scope.launch {
                        backProgress.snapTo(0f)
                        verticalFloatPx.snapTo(0f)
                        exitAlpha.snapTo(1f)
                        enterProgress.snapTo(0f)
                        articleStack.add(
                            ReaderOverlayEntry.UserProfile(
                                encodedUsername = route.encodedUsername,
                                username = decoded,
                                userId = route.userId,
                                initialTab = route.initialTab
                            )
                        )
                        val enterDuration = when (pageTransitionMode) {
                            1 -> 200
                            2 -> 160
                            else -> 240
                        }
                        enterProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(enterDuration, easing = emphasizedDecelerate)
                        )
                    }
                }
            }
        }
    }

    val openUserProfile: (String, Int) -> Unit = { rawUsername, userId ->
        openUserProfileWithTab(rawUsername, userId, 0)
    }

    val openArticleDirect: (String) -> Unit = { rawTitle ->
        if (!isEjectingBack && !isDirectFadingOut) {
            val parsed = WikiTargetRef.parse(rawTitle)
            val clean = parsed.pageTitle.ifBlank { rawTitle }
            val topArticle = articleStack.lastOrNull() as? ReaderOverlayEntry.Article
            if (topArticle != null && (parsed.isSamePageQuery || WikiTargetRef.isSamePageTitle(clean, topArticle.cleanTitle))) {
                updateArticleInPlace(rawTitle)
            } else {
                isDraggingBack = false
                isInPlaceReplacing = false
                scope.launch {
                    backProgress.snapTo(0f)
                    verticalFloatPx.snapTo(0f)
                    exitAlpha.snapTo(1f)
                    enterProgress.snapTo(0f)
                    articleStack.add(
                        ReaderOverlayEntry.Article(
                            rawTitle = rawTitle,
                            cleanTitle = clean,
                            queryParams = parsed.queryParams
                        )
                    )
                    val enterDuration = when (pageTransitionMode) {
                        1 -> 200
                        2 -> 160
                        else -> 240
                    }
                    enterProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(enterDuration, easing = emphasizedDecelerate)
                    )
                }
            }
        }
    }

    val openSitewideComments: () -> Unit = {
        if (articleStack.isEmpty()) {
            navController.navigate(SitewideCommentsRoute) { launchSingleTop = true }
        } else if (!isEjectingBack && !isDirectFadingOut) {
            if (articleStack.lastOrNull() !is ReaderOverlayEntry.SitewideComments) {
                isDraggingBack = false
                isInPlaceReplacing = false
                scope.launch {
                    backProgress.snapTo(0f)
                    verticalFloatPx.snapTo(0f)
                    exitAlpha.snapTo(1f)
                    enterProgress.snapTo(0f)
                    articleStack.add(ReaderOverlayEntry.SitewideComments())
                    val enterDuration = when (pageTransitionMode) {
                        1 -> 200
                        2 -> 160
                        else -> 240
                    }
                    enterProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(enterDuration, easing = emphasizedDecelerate)
                    )
                }
            }
        }
    }

    val openTemplateBrowser: () -> Unit = {
        if (articleStack.isEmpty()) {
            navController.navigate(TemplateBrowserRoute) { launchSingleTop = true }
        } else if (!isEjectingBack && !isDirectFadingOut) {
            if (articleStack.lastOrNull() !is ReaderOverlayEntry.TemplateBrowser) {
                isDraggingBack = false
                isInPlaceReplacing = false
                scope.launch {
                    backProgress.snapTo(0f)
                    verticalFloatPx.snapTo(0f)
                    exitAlpha.snapTo(1f)
                    enterProgress.snapTo(0f)
                    articleStack.add(ReaderOverlayEntry.TemplateBrowser())
                    val enterDuration = when (pageTransitionMode) {
                        1 -> 200
                        2 -> 160
                        else -> 240
                    }
                    enterProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(enterDuration, easing = emphasizedDecelerate)
                    )
                }
            }
        }
    }

    val openTemplateInspector: (String) -> Unit = { rawTemplateName ->
        val cleanName = cc.thbwiki.reader.data.template.WikitextTemplateAnalyzer
            .normalizeTemplateName(rawTemplateName)
            .ifBlank { rawTemplateName.trim() }
        if (cleanName.isNotEmpty()) {
            if (articleStack.isEmpty()) {
                navController.navigate(TemplateInspectorRoute(templateName = cleanName))
            } else if (!isEjectingBack && !isDirectFadingOut) {
                val topInspector = articleStack.lastOrNull() as? ReaderOverlayEntry.TemplateInspector
                if (topInspector == null || !topInspector.templateName.equals(cleanName, ignoreCase = true)) {
                    isDraggingBack = false
                    isInPlaceReplacing = false
                    scope.launch {
                        backProgress.snapTo(0f)
                        verticalFloatPx.snapTo(0f)
                        exitAlpha.snapTo(1f)
                        enterProgress.snapTo(0f)
                        articleStack.add(ReaderOverlayEntry.TemplateInspector(templateName = cleanName))
                        val enterDuration = when (pageTransitionMode) {
                            1 -> 200
                            2 -> 160
                            else -> 240
                        }
                        enterProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(enterDuration, easing = emphasizedDecelerate)
                        )
                    }
                }
            }
        }
    }

    val openSpecialInOverlay: (SpecialPageDestination) -> Boolean = { dest ->
        if (articleStack.isEmpty() || !dest.supportsOverlayStack()) {
            false
        } else {
            if (!isEjectingBack && !isDirectFadingOut) {
                val topSpecial = articleStack.lastOrNull() as? ReaderOverlayEntry.SpecialPage
                if (topSpecial?.destination != dest) {
                    isDraggingBack = false
                    isInPlaceReplacing = false
                    scope.launch {
                        backProgress.snapTo(0f)
                        verticalFloatPx.snapTo(0f)
                        exitAlpha.snapTo(1f)
                        enterProgress.snapTo(0f)
                        articleStack.add(
                            ReaderOverlayEntry.SpecialPage(destination = dest)
                        )
                        val enterDuration = when (pageTransitionMode) {
                            1 -> 200
                            2 -> 160
                            else -> 240
                        }
                        enterProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(enterDuration, easing = emphasizedDecelerate)
                        )
                    }
                }
            }
            true
        }
    }

    val handleSpecialPageDestination: (SpecialPageDestination) -> Boolean = { dest ->
        dispatchSpecialPageDestination(
            dest = dest,
            navController = navController,
            authState = navAuthState,
            clearOverlayStack = { articleStack.clear() },
            openSpecialInOverlay = openSpecialInOverlay,
            openArticleDirect = openArticleDirect,
            openUserProfileWithTab = openUserProfileWithTab,
            onRequestDirectedAction = { pendingSpecialDirectedRequest = it },
            onRequestWebFallback = { pendingSpecialWebFallback = it }
        )
    }

    val openArticle: (String) -> Unit = { rawTitle ->
        val specialDest = SpecialPageRouter.resolve(rawTitle)
        if (specialDest != null && handleSpecialPageDestination(specialDest)) {
            // Handled natively, via directed action, or via web fallback dialog
        } else {
            openArticleDirect(rawTitle)
        }
    }

    val openArticleRevision: (ArticleRevisionSnapshot) -> Unit = { snapshot ->
        if (!isEjectingBack && !isDirectFadingOut) {
            val rawTitle = snapshot.title
            val clean = WikiTargetRef.parse(rawTitle).pageTitle.ifBlank { rawTitle }
            isDraggingBack = false
            isInPlaceReplacing = false
            scope.launch {
                backProgress.snapTo(0f)
                verticalFloatPx.snapTo(0f)
                exitAlpha.snapTo(1f)
                enterProgress.snapTo(0f)
                articleStack.add(
                    ReaderOverlayEntry.Article(
                        rawTitle = rawTitle,
                        cleanTitle = clean,
                        initialRevisionSnapshot = snapshot
                    )
                )
                val enterDuration = when (pageTransitionMode) {
                    1 -> 200
                    2 -> 160
                    else -> 240
                }
                enterProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(enterDuration, easing = emphasizedDecelerate)
                )
            }
        }
    }

    val openArticleOrUserProfile: (String) -> Unit = { rawTitle ->
        val parsed = WikiTargetRef.parse(rawTitle)
        val directUser = if (parsed.queryParams.isEmpty() && parsed.fragment == null) {
            WikiUserIdentity.extractDirectUserPageName(rawTitle)
        } else {
            null
        }
        if (directUser != null) {
            openUserProfile(directUser, 0)
        } else {
            openArticle(rawTitle)
        }
    }

    LaunchedEffect(incomingArticleRequest?.first) {
        val target = incomingArticleRequest?.second ?: return@LaunchedEffect
        if (target.isNotBlank()) {
            openArticleOrUserProfile(target)
        }
    }

    val openArticleFromArticle: (String) -> Unit = { rawTitle ->
        val specialDest = SpecialPageRouter.resolve(rawTitle)
        if (specialDest != null && handleSpecialPageDestination(specialDest)) {
            // Handled natively or via web fallback dialog
        } else {
            val currentTop = articleStack.lastOrNull()
            val parsed = WikiTargetRef.parse(rawTitle)
            val clean = parsed.pageTitle.ifBlank { rawTitle }
            if (currentTop is ReaderOverlayEntry.Article && !isEjectingBack && !isDirectFadingOut &&
                (parsed.isSamePageQuery || WikiTargetRef.isSamePageTitle(clean, currentTop.cleanTitle))
            ) {
                updateArticleInPlace(rawTitle)
            } else if (linkOpenMode == 1 && currentTop is ReaderOverlayEntry.Article && !isEjectingBack && !isDirectFadingOut) {
                isDraggingBack = false
                isInPlaceReplacing = false
                // Keep the same slotId so the opaque container stays rock-solid while AnimatedContent runs M3 Fade-Through
                articleStack[articleStack.lastIndex] = currentTop.copy(
                    pageId = UUID.randomUUID().toString(),
                    rawTitle = rawTitle,
                    cleanTitle = clean,
                    queryParams = parsed.queryParams,
                    inPlaceReloadNonce = 0,
                    initialRevisionSnapshot = null
                )
            } else {
                openArticle(rawTitle)
            }
        }
    }

    val popArticlesDirect: (Int) -> Unit = { count ->
        if (count > 0 && articleStack.isNotEmpty() && !isEjectingBack && !isDirectFadingOut) {
            scope.launch {
                isDirectFadingOut = true
                isDraggingBack = false
                if (pageTransitionMode == 0) {
                    // SharedAxisX direct back: brisk horizontal slide + fade
                    coroutineScope {
                        launch {
                            backProgress.animateTo(1f, tween(180, easing = emphasizedDecelerate))
                        }
                        launch {
                            exitAlpha.animateTo(0f, tween(140, easing = emphasizedAccelerate))
                        }
                    }
                } else {
                    // CrossActivity (X-style) & Crossfade direct back: instant clean fadeOut without card shrink
                    backProgress.snapTo(0f)
                    verticalFloatPx.snapTo(0f)
                    exitAlpha.animateTo(0f, tween(105, easing = FastOutLinearInEasing))
                }
                repeat(count.coerceAtMost(articleStack.size)) {
                    if (articleStack.isNotEmpty()) articleStack.removeAt(articleStack.lastIndex)
                }
                backProgress.snapTo(0f)
                verticalFloatPx.snapTo(0f)
                exitAlpha.snapTo(1f)
                enterProgress.snapTo(1f)
                isDirectFadingOut = false
            }
        }
    }

    val switchArticlePeerInPlace: (String) -> Unit = { rawTitle ->
        val currentTop = articleStack.lastOrNull() as? ReaderOverlayEntry.Article
        val previousArticle = if (articleStack.size >= 2) {
            articleStack[articleStack.lastIndex - 1] as? ReaderOverlayEntry.Article
        } else {
            null
        }
        val parsed = WikiTargetRef.parse(rawTitle)
        val clean = parsed.pageTitle.ifBlank { rawTitle }
        when (
            resolvePeerNavigationAction(
                topArticleCleanTitle = currentTop?.cleanTitle,
                previousArticleCleanTitle = previousArticle?.cleanTitle,
                targetCleanTitle = clean
            )
        ) {
            PeerNavAction.NO_OP -> Unit
            PeerNavAction.POP_TO_PREVIOUS -> popArticlesDirect(1)
            PeerNavAction.PUSH_NEW -> openArticleDirect(rawTitle)
        }
    }

    LaunchedEffect(backStackEntry?.id, articleStack.lastOrNull()?.pageId) {
        when (val topEntry = articleStack.lastOrNull()) {
            is ReaderOverlayEntry.Article -> {
                AnalyticsBridge.screen("Article", mapOf("title" to topEntry.rawTitle))
                return@LaunchedEffect
            }
            is ReaderOverlayEntry.UserProfile -> {
                AnalyticsBridge.screen("UserProfile", mapOf("username" to topEntry.username))
                return@LaunchedEffect
            }
            is ReaderOverlayEntry.SpecialPage -> {
                AnalyticsBridge.screen(topEntry.destination.analyticsScreenName())
                return@LaunchedEffect
            }
            is ReaderOverlayEntry.SitewideComments -> {
                AnalyticsBridge.screen("SitewideComments")
                return@LaunchedEffect
            }
            is ReaderOverlayEntry.TemplateBrowser -> {
                AnalyticsBridge.screen("TemplateBrowser")
                return@LaunchedEffect
            }
            is ReaderOverlayEntry.TemplateInspector -> {
                AnalyticsBridge.screen("TemplateInspector", mapOf("template" to topEntry.templateName))
                return@LaunchedEffect
            }
            null -> Unit
        }
        bottomBarVisible = true
        val entry = backStackEntry ?: return@LaunchedEffect
        val dest = entry.destination
        originTabLabel = resolveOriginTabLabel(dest)
        trackNavDestinationAnalytics(dest)
    }

    val bottomBarNestedScroll = remember {
        object : NestedScrollConnection {
            private var accumulatedDelta = 0f
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy != 0f) {
                    // Reset accumulator when scroll direction reverses for snappy response
                    if ((dy > 0f && accumulatedDelta < 0f) || (dy < 0f && accumulatedDelta > 0f)) {
                        accumulatedDelta = 0f
                    }
                    accumulatedDelta += dy
                    if (accumulatedDelta < -28f && bottomBarVisible) {
                        bottomBarVisible = false
                        accumulatedDelta = 0f
                    } else if (accumulatedDelta > 18f && !bottomBarVisible) {
                        bottomBarVisible = true
                        accumulatedDelta = 0f
                    }
                }
                return Offset.Zero
            }
        }
    }
    val density = LocalDensity.current
    val bottomBarProgress by animateFloatAsState(
        targetValue = if (bottomBarVisible) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = 340f
        ),
        label = "floatingBottomBarReveal"
    )

    val bottomBarHazeState = rememberHazeState()
    val adaptive = rememberThbAdaptiveMetrics()
    val showNavigationRail = adaptive.useNavigationRail && showBottomBar && articleStack.isEmpty()
    val showFloatingBottomBar = !adaptive.useNavigationRail && showBottomBar

    val isDarkTheme = LocalThbDarkTheme.current
    val bottomBarGlassStyle = remember(isDarkTheme) {
        if (isDarkTheme) {
            HazeStyle(
                backgroundColor = Color(0xFF191619),
                tint = HazeTint(Color(0xFF1E1A1E).copy(alpha = 0.72f)),
                blurRadius = 26.dp,
                noiseFactor = 0.03f
            )
        } else {
            HazeStyle(
                backgroundColor = Color.White,
                tint = HazeTint(Color.White.copy(alpha = 0.60f)),
                blurRadius = 26.dp,
                noiseFactor = 0.03f
            )
        }
    }

    val swipeEdgeDir = if (activeSwipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
    val underRecedeFactor = when {
        articleStack.isEmpty() -> 0f
        isDirectFadingOut -> 0f
        isDraggingBack || isEjectingBack -> (1f - backProgress.value).coerceIn(0f, 1f)
        enterProgress.value < 0.999f -> enterProgress.value.coerceIn(0f, 1f)
        else -> 1f
    }
    val rootUnderTransformActive = articleStack.size == 1 && pageTransitionMode == 1 && underRecedeFactor > 0.001f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .onSizeChanged {
                if (it.width > 0) containerWidthPx = it.width.toFloat()
                if (it.height > 0) containerHeightPx = it.height.toFloat()
            }
            .then(
                if (showFloatingBottomBar && articleStack.isEmpty()) Modifier.nestedScroll(bottomBarNestedScroll)
                else Modifier
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (rootUnderTransformActive) {
                        val s = 1f - 0.045f * underRecedeFactor
                        scaleX = s
                        scaleY = s
                        translationX = -swipeEdgeDir * containerWidthPx * 0.018f * underRecedeFactor
                    }
                }
        ) {
            if (showNavigationRail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    header = {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(top = 12.dp, bottom = 10.dp)
                        ) {
                            TouhouSparkleIcon(
                                size = 22.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            FilledTonalIconButton(
                                onClick = {
                                    SearchSessionCache.clearActiveSearch()
                                    navController.navigate(SearchRoute)
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "搜索"
                                )
                            }
                        }
                    }
                ) {
                    Spacer(Modifier.height(8.dp))
                    topTabs.forEach { tab ->
                        val selected = when (tab.route) {
                            HomeRoute -> currentDest?.hasRoute<HomeRoute>() == true || currentDest == null
                            ExploreRoute -> currentDest?.hasRoute<ExploreRoute>() == true
                            LibraryRoute -> currentDest?.hasRoute<LibraryRoute>() == true
                            else -> false
                        }
                        NavigationRailItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(HomeRoute) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
                            alwaysShowLabel = true,
                            colors = NavigationRailItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    NavigationRailItem(
                        selected = currentDest?.hasRoute<SettingsRoute>() == true,
                        onClick = {
                            navController.navigate(SettingsRoute) {
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.Rounded.Settings, contentDescription = "设置") },
                        label = { Text("设置", style = MaterialTheme.typography.labelMedium) },
                        alwaysShowLabel = true,
                        colors = NavigationRailItemDefaults.colors(
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }
                VerticalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                )
            }

            SharedTransitionLayout(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = startDestination,
                        enterTransition = {
                            fadeIn(animationSpec = tween(210, delayMillis = 50, easing = emphasizedDecelerate)) +
                                scaleIn(animationSpec = tween(260, easing = emphasizedDecelerate), initialScale = 0.985f)
                        },
                        exitTransition = {
                            fadeOut(animationSpec = tween(110, easing = emphasizedAccelerate))
                        },
                        popEnterTransition = {
                            fadeIn(animationSpec = tween(210, delayMillis = 50, easing = emphasizedDecelerate)) +
                                scaleIn(animationSpec = tween(260, easing = emphasizedDecelerate), initialScale = 0.985f)
                        },
                        popExitTransition = {
                            fadeOut(animationSpec = tween(110, easing = emphasizedAccelerate))
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .hazeSource(state = bottomBarHazeState)
                    ) {
                        composable<HomeRoute> {
                            HomeScreen(
                                gateway = repository,
                                onOpenArticle = openArticle,
                                onOpenSearch = {
                                    SearchSessionCache.clearActiveSearch()
                                    navController.navigate(SearchRoute)
                                },
                                onOpenExploreTab = { tabIdx ->
                                    exploreTabIndex = tabIdx
                                    exploreTabRequestSeq += 1
                                    navController.navigate(ExploreRoute) {
                                        popUpTo(HomeRoute) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = false
                                    }
                                },
                                onOpenUserProfile = openUserProfile,
                                onOpenRecentChanges = {
                                    navController.navigate(RecentChangesRoute) {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenSettings = {
                                    navController.navigate(SettingsRoute) {
                                        launchSingleTop = true
                                    }
                                },
                                sharedTransitionScope = this@SharedTransitionLayout,
                                animatedVisibilityScope = this@composable
                            )
                        }

                        composable<ExploreRoute> {
                            ExploreScreen(
                                gateway = repository,
                                initialTab = exploreTabIndex,
                                tabRequestSeq = exploreTabRequestSeq,
                                onOpenArticle = openArticle,
                                onOpenMemberDirectory = {
                                    navController.navigate(MemberDirectoryRoute) {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenSpecialPages = { openArticle("特殊:特殊页面") },
                                modifier = Modifier.statusBarsPadding()
                            )
                        }

                        composable<LibraryRoute> {
                            LibraryScreen(
                                gateway = repository,
                                onOpenArticle = openArticle,
                                onOpenWatchlist = {
                                    navController.navigate(WatchlistRoute) {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenNotifications = {
                                    navController.navigate(NotificationsRoute) {
                                        launchSingleTop = true
                                    }
                                },
                                modifier = Modifier.statusBarsPadding()
                            )
                        }

                        composable<SearchRoute>(
                            enterTransition = { fadeIn(animationSpec = tween(240)) },
                            exitTransition = { fadeOut(animationSpec = tween(180)) },
                            popEnterTransition = { fadeIn(animationSpec = tween(200)) },
                            popExitTransition = { fadeOut(animationSpec = tween(180)) }
                        ) {
                            SearchScreen(
                                gateway = repository,
                                createPageGateway = repository,
                                onBack = { navController.popBackStack() },
                                onOpenArticle = openArticleOrUserProfile,
                                onOpenEditor = if (editingCapabilities.canCreatePages) {
                                    { editReq -> setActiveEditorRequest(editReq) }
                                } else null,
                                sharedTransitionScope = this@SharedTransitionLayout,
                                animatedVisibilityScope = this@composable,
                                modifier = Modifier.statusBarsPadding()
                            )
                        }

                        composable<MemberDirectoryRoute>(
                            enterTransition = {
                                fadeIn(animationSpec = tween(210, delayMillis = 40, easing = emphasizedDecelerate)) +
                                    scaleIn(animationSpec = tween(260, easing = emphasizedDecelerate), initialScale = 0.98f)
                            },
                            exitTransition = {
                                fadeOut(animationSpec = tween(120, easing = emphasizedAccelerate))
                            },
                            popEnterTransition = {
                                fadeIn(animationSpec = tween(200, delayMillis = 40, easing = emphasizedDecelerate)) +
                                    scaleIn(animationSpec = tween(240, easing = emphasizedDecelerate), initialScale = 0.985f)
                            },
                            popExitTransition = {
                                fadeOut(animationSpec = tween(120, easing = emphasizedAccelerate))
                            }
                        ) {
                            MemberDirectoryScreen(
                                repository = repository,
                                onBack = { navController.popBackStack() },
                                onOpenUserProfile = openUserProfile,
                                onOpenTopUsers = {
                                    navController.navigate(SpecialTopUsersRoute()) {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenContributionScores = {
                                    navController.navigate(SpecialContributionScoresRoute()) {
                                        launchSingleTop = true
                                    }
                                }
                            )
                        }

                        composable<RecentChangesRoute>(
                            enterTransition = {
                                fadeIn(animationSpec = tween(210, delayMillis = 40, easing = emphasizedDecelerate)) +
                                    scaleIn(animationSpec = tween(260, easing = emphasizedDecelerate), initialScale = 0.98f)
                            },
                            exitTransition = {
                                fadeOut(animationSpec = tween(120, easing = emphasizedAccelerate))
                            },
                            popEnterTransition = {
                                fadeIn(animationSpec = tween(200, delayMillis = 40, easing = emphasizedDecelerate)) +
                                    scaleIn(animationSpec = tween(240, easing = emphasizedDecelerate), initialScale = 0.985f)
                            },
                            popExitTransition = {
                                fadeOut(animationSpec = tween(120, easing = emphasizedAccelerate))
                            }
                        ) {
                            RecentChangesScreen(
                                repository = repository,
                                onBack = { navController.popBackStack() },
                                onOpenArticle = openArticle,
                                onPreviewRevision = openArticleRevision,
                                onOpenUserProfile = openUserProfile
                            )
                        }

                        composable<SettingsRoute>(
                            enterTransition = {
                                fadeIn(animationSpec = tween(210, delayMillis = 40, easing = emphasizedDecelerate)) +
                                    scaleIn(animationSpec = tween(260, easing = emphasizedDecelerate), initialScale = 0.98f)
                            },
                            exitTransition = {
                                fadeOut(animationSpec = tween(120, easing = emphasizedAccelerate))
                            },
                            popEnterTransition = {
                                fadeIn(animationSpec = tween(200, delayMillis = 40, easing = emphasizedDecelerate)) +
                                    scaleIn(animationSpec = tween(240, easing = emphasizedDecelerate), initialScale = 0.985f)
                            },
                            popExitTransition = {
                                fadeOut(animationSpec = tween(120, easing = emphasizedAccelerate))
                            }
                        ) {
                            SettingsHubScreen(
                                repository = repository,
                                onBack = { navController.popBackStack() },
                                onOpenUserProfile = openUserProfile,
                                onOpenTitlesAndAchievements = {
                                    navController.navigate(TitlesAndAchievementsRoute) {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenWatchlist = {
                                    navController.navigate(WatchlistRoute) {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenNotifications = {
                                    navController.navigate(NotificationsRoute) {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenSpecialTarget = openArticle,
                                onOpenCreatePage = if (editingCapabilities.canCreatePages) {
                                    { showCreatePageSheet = true }
                                } else null
                            )
                        }

                        composable<WatchlistRoute>(
                            enterTransition = {
                                fadeIn(animationSpec = tween(210, delayMillis = 40, easing = emphasizedDecelerate)) +
                                    scaleIn(animationSpec = tween(260, easing = emphasizedDecelerate), initialScale = 0.98f)
                            },
                            exitTransition = {
                                fadeOut(animationSpec = tween(120, easing = emphasizedAccelerate))
                            },
                            popEnterTransition = {
                                fadeIn(animationSpec = tween(200, delayMillis = 40, easing = emphasizedDecelerate)) +
                                    scaleIn(animationSpec = tween(240, easing = emphasizedDecelerate), initialScale = 0.985f)
                            },
                            popExitTransition = {
                                fadeOut(animationSpec = tween(120, easing = emphasizedAccelerate))
                            }
                        ) {
                            WatchlistScreen(
                                repository = repository,
                                onBack = { navController.popBackStack() },
                                onOpenArticle = openArticle,
                                onPreviewRevision = openArticleRevision,
                                onOpenUserProfile = openUserProfile
                            )
                        }

                        composable<NotificationsRoute>(
                            enterTransition = {
                                fadeIn(animationSpec = tween(210, delayMillis = 40, easing = emphasizedDecelerate)) +
                                    scaleIn(animationSpec = tween(260, easing = emphasizedDecelerate), initialScale = 0.98f)
                            },
                            exitTransition = {
                                fadeOut(animationSpec = tween(120, easing = emphasizedAccelerate))
                            },
                            popEnterTransition = {
                                fadeIn(animationSpec = tween(200, delayMillis = 40, easing = emphasizedDecelerate)) +
                                    scaleIn(animationSpec = tween(240, easing = emphasizedDecelerate), initialScale = 0.985f)
                            },
                            popExitTransition = {
                                fadeOut(animationSpec = tween(120, easing = emphasizedAccelerate))
                            }
                        ) {
                            NotificationsScreen(
                                repository = repository,
                                onBack = { navController.popBackStack() },
                                onOpenArticle = openArticle,
                                onOpenUserProfile = openUserProfile
                            )
                        }

                        composable<SitewideCommentsRoute>(
                            enterTransition = {
                                fadeIn(animationSpec = tween(210, delayMillis = 40, easing = emphasizedDecelerate)) +
                                    scaleIn(animationSpec = tween(260, easing = emphasizedDecelerate), initialScale = 0.98f)
                            },
                            exitTransition = {
                                fadeOut(animationSpec = tween(120, easing = emphasizedAccelerate))
                            },
                            popEnterTransition = {
                                fadeIn(animationSpec = tween(200, delayMillis = 40, easing = emphasizedDecelerate)) +
                                    scaleIn(animationSpec = tween(240, easing = emphasizedDecelerate), initialScale = 0.985f)
                            },
                            popExitTransition = {
                                fadeOut(animationSpec = tween(120, easing = emphasizedAccelerate))
                            }
                        ) {
                            SitewideCommentsScreen(
                                repository = repository,
                                onBack = { navController.popBackStack() },
                                onOpenArticle = openArticle,
                                onOpenUserProfile = openUserProfile
                            )
                        }

                        registerSpecialPageRoutes(
                            repository = repository,
                            navController = navController,
                            openArticle = openArticle,
                            openArticleRevision = openArticleRevision,
                            openUserProfile = openUserProfile,
                            openUserProfileWithTab = openUserProfileWithTab,
                            openSitewideComments = openSitewideComments,
                            openTemplateBrowser = openTemplateBrowser,
                            openTemplateInspector = openTemplateInspector,
                            onOpenCreatePage = if (editingCapabilities.canCreatePages) {
                                { showCreatePageSheet = true }
                            } else null
                        )

                        composable<TitlesAndAchievementsRoute>(
                            enterTransition = {
                                fadeIn(animationSpec = tween(210, delayMillis = 40, easing = emphasizedDecelerate)) +
                                    scaleIn(animationSpec = tween(260, easing = emphasizedDecelerate), initialScale = 0.98f)
                            },
                            exitTransition = {
                                fadeOut(animationSpec = tween(120, easing = emphasizedAccelerate))
                            },
                            popEnterTransition = {
                                fadeIn(animationSpec = tween(200, delayMillis = 40, easing = emphasizedDecelerate)) +
                                    scaleIn(animationSpec = tween(240, easing = emphasizedDecelerate), initialScale = 0.985f)
                            },
                            popExitTransition = {
                                fadeOut(animationSpec = tween(120, easing = emphasizedAccelerate))
                            }
                        ) {
                            TitlesAndAchievementsScreen(
                                repository = repository,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<UserProfileRoute>(
                            enterTransition = {
                                fadeIn(animationSpec = tween(210, delayMillis = 40, easing = emphasizedDecelerate)) +
                                    scaleIn(animationSpec = tween(260, easing = emphasizedDecelerate), initialScale = 0.975f)
                            },
                            exitTransition = {
                                fadeOut(animationSpec = tween(120, easing = emphasizedAccelerate))
                            },
                            popEnterTransition = {
                                fadeIn(animationSpec = tween(200, delayMillis = 40, easing = emphasizedDecelerate)) +
                                    scaleIn(animationSpec = tween(240, easing = emphasizedDecelerate), initialScale = 0.98f)
                            },
                            popExitTransition = {
                                fadeOut(animationSpec = tween(120, easing = emphasizedAccelerate))
                            }
                        ) { entry ->
                            val route = entry.toRoute<UserProfileRoute>()
                            UserProfileScreen(
                                username = route.decodedUsername(),
                                initialUserId = route.userId,
                                initialTab = route.initialTab,
                                gateway = repository,
                                onBack = { navController.popBackStack() },
                                onOpenArticle = openArticle,
                                onOpenUserProfile = openUserProfile,
                                onPreviewRevision = openArticleRevision
                            )
                        }
                    }

                    // Expressive Real-Time Gaussian-Blurred Frosted White Pill Bottom Bar (Compact windows only)
                    if (showFloatingBottomBar) {
                        val hideOffsetPx = with(density) { 128.dp.toPx() }
                        val pillShape = CircleShape
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(horizontal = 24.dp, vertical = 14.dp)
                                .graphicsLayer {
                                    val p = bottomBarProgress.coerceIn(0f, 1f)
                                    translationY = (1f - p) * hideOffsetPx
                                    alpha = p
                                }
                                .clip(pillShape)
                                .border(
                                    0.9.dp,
                                    if (isDarkTheme) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.88f),
                                    pillShape
                                )
                                .border(
                                    0.5.dp,
                                    if (isDarkTheme) Color.Black.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.08f),
                                    pillShape
                                )
                        ) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .clip(pillShape)
                                    .claritySafeHazeBackdrop(
                                        state = bottomBarHazeState,
                                        style = bottomBarGlassStyle,
                                        fallbackScrim = if (isDarkTheme) Color(0xFF1C181C).copy(alpha = 0.92f) else Color.White.copy(alpha = 0.88f)
                                    )
                            )
                            Row(
                                modifier = Modifier
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                topTabs.forEach { tab ->
                                    val selected = when (tab.route) {
                                        HomeRoute -> currentDest?.hasRoute<HomeRoute>() == true || currentDest == null
                                        ExploreRoute -> currentDest?.hasRoute<ExploreRoute>() == true
                                        LibraryRoute -> currentDest?.hasRoute<LibraryRoute>() == true
                                        else -> false
                                    }
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = {
                                            bottomBarVisible = true
                                            navController.navigate(tab.route) {
                                                popUpTo(HomeRoute) { saveState = true }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.86f),
                                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            unselectedIconColor = if (isDarkTheme) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF3A3438),
                                            unselectedTextColor = if (isDarkTheme) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF453F43)
                                        ),
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                    }

                    // Remote Update Notice Bottom Sheet (pushed on demand via app.astrolib.cloud/thbwiki/update.json)
                    val notice = activeUpdateNotice
                    if (notice != null && (notice.force || notice.id != dismissedUpdateId)) {
                        AppUpdateNoticeSheet(
                            notice = notice,
                            context = context,
                            onDismissNotice = {
                                activeUpdateNotice = null
                                scope.launch { repository.preferences.setDismissedUpdateId(notice.id) }
                            }
                        )
                    }
                }
            }
        }

        ReaderOverlayStackLayer(
            articleStack = articleStack,
            overlayStoreVm = overlayStoreVm,
            repository = repository,
            navController = navController,
            scope = scope,
            density = density,
            isDarkTheme = isDarkTheme,
            pageTransitionMode = pageTransitionMode,
            emphasizedDecelerate = emphasizedDecelerate,
            emphasizedAccelerate = emphasizedAccelerate,
            containerWidthPx = containerWidthPx,
            containerHeightPx = containerHeightPx,
            enterProgress = enterProgress,
            backProgress = backProgress,
            verticalFloatPx = verticalFloatPx,
            exitAlpha = exitAlpha,
            swipeEdgeDir = swipeEdgeDir,
            onActiveSwipeEdgeChange = { activeSwipeEdge = it },
            isDraggingBack = isDraggingBack,
            onIsDraggingBackChange = { isDraggingBack = it },
            isEjectingBack = isEjectingBack,
            onIsEjectingBackChange = { isEjectingBack = it },
            isDirectFadingOut = isDirectFadingOut,
            onIsDirectFadingOutChange = { isDirectFadingOut = it },
            isInPlaceReplacing = isInPlaceReplacing,
            underRecedeFactor = underRecedeFactor,
            rootUnderTransformActive = rootUnderTransformActive,
            originTabLabel = originTabLabel,
            activeEditorRequest = activeEditorRequest,
            activeEditorSessionId = activeEditorSessionId,
            lastEditorRequest = lastEditorRequest,
            lastEditorSessionId = lastEditorSessionId,
            onActiveEditorRequestChange = setActiveEditorRequest,
            onEditorDisposed = { disposedSid ->
                if (exitingEditorSessionId == disposedSid) {
                    exitingEditorSessionId = null
                }
            },
            articlePublishRefreshMap = articlePublishRefreshMap,
            onArticlePublishRefreshMapChange = { articlePublishRefreshMap = it },
            openArticle = openArticle,
            openArticleFromArticle = openArticleFromArticle,
            updateArticleInPlace = updateArticleInPlace,
            switchArticlePeerInPlace = switchArticlePeerInPlace,
            openArticleRevision = openArticleRevision,
            openUserProfile = openUserProfile,
            openUserProfileWithTab = openUserProfileWithTab,
            openSpecialDestination = handleSpecialPageDestination,
            openSitewideComments = openSitewideComments,
            openTemplateBrowser = openTemplateBrowser,
            openTemplateInspector = openTemplateInspector,
            onOpenCreatePage = if (editingCapabilities.canCreatePages) {
                { showCreatePageSheet = true }
            } else null,
            popArticlesDirect = popArticlesDirect
        )

        if (editingCapabilities.sanitizeCreatePageSheetVisible(showCreatePageSheet)) {
            CreatePageSheet(
                gateway = repository,
                onDismiss = { showCreatePageSheet = false },
                onLaunchCreateEditor = { req ->
                    showCreatePageSheet = false
                    setActiveEditorRequest(req)
                },
                onOpenExistingArticle = { existingTitle ->
                    showCreatePageSheet = false
                    openArticle(existingTitle)
                }
            )
        }

        SpecialDirectedActionHost(
            request = pendingSpecialDirectedRequest,
            repository = repository,
            context = context,
            onDismiss = { pendingSpecialDirectedRequest = null },
            onOpenArticle = openArticle,
            onOpenArticleOrUserProfile = openArticleOrUserProfile,
            onOpenArticleRevision = openArticleRevision,
            onOpenUserProfile = openUserProfileWithTab
        )

        pendingSpecialWebFallback?.let { fallback ->
            SpecialWebFallbackDialog(
                fallback = fallback,
                context = context,
                onDismiss = { pendingSpecialWebFallback = null }
            )
        }
    }
}
