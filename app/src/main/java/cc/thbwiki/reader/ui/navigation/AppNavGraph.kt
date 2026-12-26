package cc.thbwiki.reader.ui.navigation

import android.content.Intent
import android.net.Uri
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.snap
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import cc.thbwiki.reader.BuildConfig
import cc.thbwiki.reader.data.editor.ArticleEditRequest
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.network.AppUpdateNotice
import cc.thbwiki.reader.data.network.UpdateNoticeService
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.screens.AdvancedSearchSessionCache
import cc.thbwiki.reader.ui.screens.ArticleEditorScreen
import cc.thbwiki.reader.ui.screens.ArticleScreen
import cc.thbwiki.reader.ui.screens.ArticleSessionCache
import cc.thbwiki.reader.ui.screens.ExploreScreen
import cc.thbwiki.reader.ui.screens.HomeScreen
import cc.thbwiki.reader.ui.screens.LibraryScreen
import cc.thbwiki.reader.ui.screens.MemberDirectoryScreen
import cc.thbwiki.reader.ui.screens.RecentChangesScreen
import cc.thbwiki.reader.ui.screens.SearchScreen
import cc.thbwiki.reader.ui.screens.SearchSessionCache
import cc.thbwiki.reader.ui.screens.UserProfileScreen
import cc.thbwiki.reader.ui.screens.WatchlistScreen
import cc.thbwiki.reader.ui.screens.settings.SettingsHubScreen
import cc.thbwiki.reader.ui.screens.settings.TitlesAndAchievementsScreen
import cc.thbwiki.reader.ui.components.TouhouSparkleIcon
import cc.thbwiki.reader.ui.theme.rememberThbAdaptiveMetrics
import cc.thbwiki.reader.analytics.AnalyticsBridge
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import cc.thbwiki.reader.ui.components.claritySafeHazeBackdrop
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.math.pow
import kotlin.math.tanh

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
data class ArticleRoute(
    val title: String,
    val queryParams: Map<String, String> = emptyMap()
)

@Serializable
data class UserProfileRoute(
    val encodedUsername: String,
    val userId: Int = 0
) {
    fun decodedUsername(): String = WikiUserIdentity.decodeRouteUsername(encodedUsername)

    companion object {
        fun create(username: String, userId: Int = 0): UserProfileRoute {
            val normalized = WikiUserIdentity.normalizeUsername(username).ifBlank { "匿名访客" }
            return UserProfileRoute(
                encodedUsername = WikiUserIdentity.encodeRouteUsername(normalized),
                userId = userId.coerceAtLeast(0)
            )
        }
    }
}

private data class BottomNavTab(
    val label: String,
    val icon: ImageVector,
    val route: Any
)

private sealed interface ReaderOverlayEntry {
    val slotId: String
    val pageId: String
    val breadcrumbLabel: String

    data class Article(
        override val slotId: String = UUID.randomUUID().toString(),
        override val pageId: String = UUID.randomUUID().toString(),
        val rawTitle: String,
        val cleanTitle: String,
        val queryParams: Map<String, String> = emptyMap(),
        val inPlaceReloadNonce: Int = 0,
        val initialRevisionSnapshot: ArticleRevisionSnapshot? = null
    ) : ReaderOverlayEntry {
        override val breadcrumbLabel: String get() = cleanTitle
    }

    data class UserProfile(
        override val slotId: String = UUID.randomUUID().toString(),
        override val pageId: String = UUID.randomUUID().toString(),
        val encodedUsername: String,
        val username: String,
        val userId: Int = 0
    ) : ReaderOverlayEntry {
        override val breadcrumbLabel: String get() = "用户:$username"
    }
}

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
    val articleStack = remember {
        mutableStateListOf<ReaderOverlayEntry>().apply {
            if (!initialArticleTitle.isNullOrBlank()) {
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
    var activeEditorRequest by remember { mutableStateOf<ArticleEditRequest?>(null) }
    var lastEditorRequest by remember { mutableStateOf<ArticleEditRequest?>(null) }
    LaunchedEffect(activeEditorRequest) {
        val req = activeEditorRequest
        if (req != null) {
            lastEditorRequest = req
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

    val openArticle: (String) -> Unit = { rawTitle ->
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

    val openArticleRevision: (ArticleRevisionSnapshot) -> Unit = { snapshot ->
        if (!isEjectingBack && !isDirectFadingOut) {
            val rawTitle = snapshot.title
            val clean = cc.thbwiki.reader.data.model.WikiTargetRef
                .parse(rawTitle).pageTitle.ifBlank { rawTitle }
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

    val openUserProfile: (String, Int) -> Unit = { rawUsername, userId ->
        if (!isEjectingBack && !isDirectFadingOut) {
            val route = UserProfileRoute.create(rawUsername, userId)
            val decoded = route.decodedUsername()
            if (articleStack.isEmpty()) {
                navController.navigate(route) {
                    launchSingleTop = false
                }
            } else {
                val topProfile = articleStack.lastOrNull() as? ReaderOverlayEntry.UserProfile
                if (topProfile == null || !topProfile.username.equals(decoded, ignoreCase = true)) {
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
                                userId = route.userId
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

    val switchArticlePeerInPlace: (String) -> Unit = { rawTitle ->
        val currentTop = articleStack.lastOrNull()
        if (currentTop is ReaderOverlayEntry.Article && !isEjectingBack && !isDirectFadingOut) {
            val parsed = WikiTargetRef.parse(rawTitle)
            val clean = parsed.pageTitle.ifBlank { rawTitle }
            isDraggingBack = false
            isInPlaceReplacing = false
            // Replace in-place keeping slotId so toggling 词条 ↔ 讨论 never creates back-stack ping-pong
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

    // PredictiveBackHandler for ArticleStack is mounted inside the ArticleStack overlay (after NavHost)
    // so it always has higher dispatch priority than NavHost's own BackHandler (e.g. when SearchRoute is active).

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
            null -> Unit
        }
        bottomBarVisible = true
        val entry = backStackEntry ?: return@LaunchedEffect
        val dest = entry.destination
        originTabLabel = when {
            dest.hasRoute<ExploreRoute>() -> "图鉴"
            dest.hasRoute<LibraryRoute>() -> "历史"
            dest.hasRoute<SearchRoute>() -> "搜索"
            dest.hasRoute<MemberDirectoryRoute>() -> "维基成员"
            dest.hasRoute<RecentChangesRoute>() -> "最近更改"
            dest.hasRoute<SettingsRoute>() -> "设置"
            dest.hasRoute<TitlesAndAchievementsRoute>() -> "头衔及成就"
            dest.hasRoute<WatchlistRoute>() -> "监视列表"
            dest.hasRoute<UserProfileRoute>() -> "用户主页"
            else -> "首页"
        }
        when {
            dest.hasRoute<HomeRoute>() -> AnalyticsBridge.screen("Home")
            dest.hasRoute<ExploreRoute>() -> AnalyticsBridge.screen("Explore")
            dest.hasRoute<LibraryRoute>() -> AnalyticsBridge.screen("Library")
            dest.hasRoute<SearchRoute>() -> AnalyticsBridge.screen("Search")
            dest.hasRoute<MemberDirectoryRoute>() -> AnalyticsBridge.screen("MemberDirectory")
            dest.hasRoute<RecentChangesRoute>() -> AnalyticsBridge.screen("RecentChanges")
            dest.hasRoute<SettingsRoute>() -> AnalyticsBridge.screen("Settings")
            dest.hasRoute<TitlesAndAchievementsRoute>() -> AnalyticsBridge.screen("TitlesAndAchievements")
            dest.hasRoute<WatchlistRoute>() -> AnalyticsBridge.screen("Watchlist")
            dest.hasRoute<UserProfileRoute>() -> AnalyticsBridge.screen("UserProfile")
        }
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

    val isDarkTheme = cc.thbwiki.reader.ui.theme.LocalThbDarkTheme.current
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
                    repository = repository,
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
                    repository = repository,
                    initialTab = exploreTabIndex,
                    tabRequestSeq = exploreTabRequestSeq,
                    onOpenArticle = openArticle,
                    onOpenMemberDirectory = {
                        navController.navigate(MemberDirectoryRoute) {
                            launchSingleTop = true
                        }
                    },
                    modifier = Modifier.statusBarsPadding()
                )
            }

            composable<LibraryRoute> {
                LibraryScreen(
                    repository = repository,
                    onOpenArticle = openArticle,
                    onOpenWatchlist = {
                        navController.navigate(WatchlistRoute) {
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
                    repository = repository,
                    onBack = { navController.popBackStack() },
                    onOpenArticle = openArticleOrUserProfile,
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
                    onOpenUserProfile = openUserProfile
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
                    }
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
                    repository = repository,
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
            ModalBottomSheet(
                onDismissRequest = {
                    if (!notice.force) {
                        activeUpdateNotice = null
                        scope.launch { repository.preferences.setDismissedUpdateId(notice.id) }
                    }
                }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 8.dp)
                        .navigationBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdateAlt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .padding(10.dp)
                                    .size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = notice.title.ifBlank { "发现新版本" },
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (notice.versionName.isNotBlank()) {
                                val localVer = BuildConfig.VERSION_NAME.substringBefore("-")
                                Text(
                                    text = "v$localVer → v${notice.versionName.removePrefix("v").removePrefix("V")}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    if (notice.message.isNotBlank()) {
                        Text(
                            text = notice.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!notice.force) {
                            OutlinedButton(
                                onClick = {
                                    activeUpdateNotice = null
                                    scope.launch { repository.preferences.setDismissedUpdateId(notice.id) }
                                },
                                shape = CircleShape,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("稍后再说")
                            }
                        }
                        if (notice.downloadUrl.isNotBlank()) {
                            Button(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(notice.downloadUrl))
                                        )
                                    }
                                    if (!notice.force) {
                                        activeUpdateNotice = null
                                        scope.launch { repository.preferences.setDismissedUpdateId(notice.id) }
                                    }
                                },
                                shape = CircleShape,
                                modifier = Modifier.weight(1.3f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("前往下载")
                            }
                        }
                    }
                }
            }
        }
        }
        }
        }

        // Underlying dim scrim for Layer 0 (NavHost + bottom bar) during CrossActivity article transitions
        if (rootUnderTransformActive && underRecedeFactor > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.36f * underRecedeFactor))
            )
        }

        // ArticleStack overlay (renders up to top 2 entries for live layered predictive back)
        if (articleStack.isNotEmpty()) {
            PredictiveBackHandler(enabled = activeEditorRequest == null) { progressFlow ->
                if (isEjectingBack || isDirectFadingOut) return@PredictiveBackHandler
                isDraggingBack = true
                var initialTouchY: Float? = null
                var maxRawProgress = 0f
                try {
                    progressFlow.collect { event ->
                        if (initialTouchY == null) initialTouchY = event.touchY
                        activeSwipeEdge = event.swipeEdge
                        val rawP = event.progress.coerceIn(0f, 1f)
                        if (rawP > maxRawProgress) maxRawProgress = rawP
                        val easedP = 1f - (1f - rawP).pow(1.65f)
                        backProgress.snapTo(easedP)
                        if (pageTransitionMode == 1) {
                            val dy = event.touchY - (initialTouchY ?: event.touchY)
                            val maxFloatY = (containerHeightPx * 0.06f).coerceAtLeast(42f)
                            val scaleY = (containerHeightPx * 0.22f).coerceAtLeast(160f)
                            val dampedY = maxFloatY * tanh((dy / scaleY).toDouble()).toFloat()
                            verticalFloatPx.snapTo(dampedY)
                            exitAlpha.snapTo(1f)
                        } else if (pageTransitionMode == 2) {
                            exitAlpha.snapTo((1f - rawP * 0.85f).coerceIn(0.15f, 1f))
                        } else {
                            exitAlpha.snapTo((1f - rawP * 0.65f).coerceIn(0.35f, 1f))
                        }
                    }
                    // Finger lifted -> commit back
                    if (pageTransitionMode == 1 && maxRawProgress <= 0.07f) {
                        // Quick tap/flick back -> skip CrossActivity card shrink, instant crisp fadeOut
                        isDraggingBack = false
                        isDirectFadingOut = true
                        backProgress.snapTo(0f)
                        verticalFloatPx.snapTo(0f)
                        exitAlpha.animateTo(0f, tween(105, easing = FastOutLinearInEasing))
                        if (articleStack.isNotEmpty()) articleStack.removeAt(articleStack.lastIndex)
                        exitAlpha.snapTo(1f)
                        enterProgress.snapTo(1f)
                        isDirectFadingOut = false
                    } else {
                        // Real predictive drag release -> crisp post-commit layered eject
                        isEjectingBack = true
                        coroutineScope {
                            launch {
                                val targetBack = if (pageTransitionMode == 1) 1.20f else 1.0f
                                backProgress.animateTo(targetBack, tween(115, easing = FastOutLinearInEasing))
                            }
                            launch {
                                exitAlpha.animateTo(0f, tween(105, easing = FastOutLinearInEasing))
                            }
                        }
                        if (articleStack.isNotEmpty()) articleStack.removeAt(articleStack.lastIndex)
                        backProgress.snapTo(0f)
                        verticalFloatPx.snapTo(0f)
                        exitAlpha.snapTo(1f)
                        enterProgress.snapTo(1f)
                        isDraggingBack = false
                        isEjectingBack = false
                    }
                } catch (e: CancellationException) {
                    // Cancelled -> elastic spring back to full screen
                    scope.launch {
                        coroutineScope {
                            launch {
                                backProgress.animateTo(0f, spring(dampingRatio = 0.84f, stiffness = 500f))
                            }
                            launch {
                                verticalFloatPx.animateTo(0f, spring(dampingRatio = 0.84f, stiffness = 500f))
                            }
                            launch {
                                exitAlpha.animateTo(1f, tween(110))
                            }
                        }
                        isDraggingBack = false
                    }
                    throw e
                }
            }
            val fixedCardShape = remember { RoundedCornerShape(28.dp) }
            val startIdx = (articleStack.size - 2).coerceAtLeast(0)
            for (idx in startIdx until articleStack.size) {
                val entry = articleStack[idx]
                val isTop = idx == articleStack.lastIndex
                val isImmediateUnder = idx == articleStack.lastIndex - 1
                key(entry.slotId) {
                    val breadcrumbs = articleStack.subList(0, idx + 1).map { it.breadcrumbLabel }
                    val isTopCardRounded = isTop && pageTransitionMode == 1 && !isDirectFadingOut && !isInPlaceReplacing &&
                        (isDraggingBack || isEjectingBack || enterProgress.value < 0.995f)
                    val underScrimForThis = if (isImmediateUnder && pageTransitionMode == 1) {
                        0.36f * underRecedeFactor
                    } else {
                        0f
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                if (isTop) {
                                    when (pageTransitionMode) {
                                        1 -> {
                                            if (isDirectFadingOut) {
                                                alpha = exitAlpha.value
                                            } else if (isDraggingBack || isEjectingBack) {
                                                val p = backProgress.value
                                                val s = (1f - 0.105f * p).coerceIn(0.84f, 1f)
                                                scaleX = s
                                                scaleY = s
                                                translationX = swipeEdgeDir * containerWidthPx * 0.055f * p
                                                translationY = verticalFloatPx.value
                                                alpha = exitAlpha.value
                                                shape = fixedCardShape
                                                clip = true
                                                shadowElevation = with(density) { 24.dp.toPx() }
                                                ambientShadowColor = Color.Black
                                                spotShadowColor = Color.Black
                                            } else if (enterProgress.value < 0.995f) {
                                                val ep = enterProgress.value
                                                if (isInPlaceReplacing) {
                                                    alpha = ep
                                                } else {
                                                    val s = 0.93f + 0.07f * ep
                                                    scaleX = s
                                                    scaleY = s
                                                    alpha = (ep / 0.42f).coerceIn(0f, 1f)
                                                    shape = fixedCardShape
                                                    clip = true
                                                }
                                            }
                                        }
                                        2 -> {
                                            alpha = if (isDraggingBack || isEjectingBack || isDirectFadingOut) {
                                                exitAlpha.value
                                            } else {
                                                enterProgress.value
                                            }
                                        }
                                        else -> {
                                            if (isDraggingBack || isEjectingBack || isDirectFadingOut) {
                                                val p = backProgress.value
                                                val s = 1f - 0.03f * p
                                                scaleX = s
                                                scaleY = s
                                                translationX = swipeEdgeDir * containerWidthPx * 0.12f * p
                                                alpha = exitAlpha.value
                                            } else if (enterProgress.value < 0.995f) {
                                                val ep = enterProgress.value
                                                if (isInPlaceReplacing) {
                                                    alpha = ep
                                                } else {
                                                    val s = 0.97f + 0.03f * ep
                                                    scaleX = s
                                                    scaleY = s
                                                    translationX = containerWidthPx * 0.10f * (1f - ep)
                                                    alpha = (ep / 0.6f).coerceIn(0f, 1f)
                                                }
                                            }
                                        }
                                    }
                                } else if (isImmediateUnder && pageTransitionMode == 1 && underRecedeFactor > 0.001f) {
                                    val s = 1f - 0.045f * underRecedeFactor
                                    scaleX = s
                                    scaleY = s
                                    translationX = -swipeEdgeDir * containerWidthPx * 0.018f * underRecedeFactor
                                }
                            }
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {}
                                )
                        )
                        AnimatedContent(
                            targetState = entry,
                            contentKey = { it.pageId },
                            transitionSpec = {
                                (fadeIn(
                                    animationSpec = tween(
                                        durationMillis = 210,
                                        delayMillis = 70,
                                        easing = emphasizedDecelerate
                                    )
                                ) + scaleIn(
                                    animationSpec = tween(
                                        durationMillis = 240,
                                        delayMillis = 70,
                                        easing = emphasizedDecelerate
                                    ),
                                    initialScale = 0.985f
                                )).togetherWith(
                                    fadeOut(
                                        animationSpec = tween(
                                            durationMillis = 100,
                                            easing = emphasizedAccelerate
                                        )
                                    ) + scaleOut(
                                        animationSpec = tween(
                                            durationMillis = 120,
                                            easing = emphasizedAccelerate
                                        ),
                                        targetScale = 0.985f
                                    )
                                )
                            },
                            label = "peerArticleFadeThrough",
                            modifier = Modifier.fillMaxSize()
                        ) { targetEntry ->
                            when (targetEntry) {
                                is ReaderOverlayEntry.Article -> {
                                    ArticleScreen(
                                        title = targetEntry.rawTitle,
                                        repository = repository,
                                        originLabel = originTabLabel,
                                        breadcrumbs = breadcrumbs,
                                        onReturnToOrigin = { popArticlesDirect(articleStack.size) },
                                        onBreadcrumbClick = { targetIdx ->
                                            val pops = idx - targetIdx
                                            if (pops > 0) popArticlesDirect(pops)
                                        },
                                        onBack = { popArticlesDirect(1) },
                                        onOpenArticle = openArticleFromArticle,
                                        onUpdateArticleInPlace = updateArticleInPlace,
                                        onSwitchNamespacePeer = switchArticlePeerInPlace,
                                        initialRevisionSnapshot = targetEntry.initialRevisionSnapshot,
                                        inPlaceReloadNonce = targetEntry.inPlaceReloadNonce,
                                        onOpenUserProfile = openUserProfile,
                                        onOpenEditor = { editReq ->
                                            activeEditorRequest = editReq
                                        },
                                        externalRefreshNonce = articlePublishRefreshMap[targetEntry.cleanTitle]
                                            ?: articlePublishRefreshMap[targetEntry.rawTitle]
                                            ?: 0,
                                        onPivotSemanticSearch = { req ->
                                            AdvancedSearchSessionCache.applyPivotRequest(req)
                                            SearchSessionCache.mode = 1
                                            if (articleStack.isNotEmpty()) {
                                                popArticlesDirect(articleStack.size)
                                            }
                                            navController.navigate(SearchRoute) {
                                                launchSingleTop = true
                                            }
                                        }
                                    )
                                }
                                is ReaderOverlayEntry.UserProfile -> {
                                    UserProfileScreen(
                                        username = targetEntry.username,
                                        initialUserId = targetEntry.userId,
                                        repository = repository,
                                        onBack = { popArticlesDirect(1) },
                                        onOpenArticle = openArticle,
                                        onOpenUserProfile = openUserProfile,
                                        onPreviewRevision = openArticleRevision
                                    )
                                }
                            }
                        }
                        if (isTopCardRounded) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .border(
                                        width = 0.75.dp,
                                        color = if (isDarkTheme) {
                                            Color.White.copy(alpha = 0.14f)
                                        } else {
                                            Color.Black.copy(alpha = 0.08f)
                                        },
                                        shape = fixedCardShape
                                    )
                            )
                        }
                        if (underScrimForThis > 0.005f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = underScrimForThis))
                            )
                        }
                    }
                }
            }
        }

        // Step 2 Native Wikitext Editor full-screen overlay (mounted above ArticleStack so its
        // BackHandler intercepts system back for unsaved-draft protection without losing scroll state)
        val reduceMotion = cc.thbwiki.reader.ui.theme.LocalThbReduceMotion.current
        AnimatedVisibility(
            visible = activeEditorRequest != null,
            enter = if (reduceMotion) {
                fadeIn(snap())
            } else {
                slideInVertically(
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                    initialOffsetY = { it / 8 }
                ) + fadeIn(MaterialTheme.motionScheme.fastEffectsSpec())
            },
            exit = if (reduceMotion) {
                fadeOut(snap())
            } else {
                slideOutVertically(
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    targetOffsetY = { it / 8 }
                ) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
            },
            modifier = Modifier.fillMaxSize()
        ) {
            val editorReq = activeEditorRequest ?: lastEditorRequest ?: return@AnimatedVisibility
            ArticleEditorScreen(
                request = editorReq,
                repository = repository,
                onClose = { activeEditorRequest = null },
                onPublished = { canonicalTitle, noChange ->
                    activeEditorRequest = null
                    if (!noChange) {
                        val topArticle = articleStack.lastOrNull() as? ReaderOverlayEntry.Article
                        val keysToRefresh = listOfNotNull(
                            canonicalTitle,
                            editorReq.title,
                            topArticle?.cleanTitle,
                            topArticle?.rawTitle
                        ).distinct()
                        val updatedMap = articlePublishRefreshMap.toMutableMap()
                        keysToRefresh.forEach { key ->
                            repository.evictArticleCache(key)
                            ArticleSessionCache.remove(key)
                            updatedMap[key] = (updatedMap[key] ?: 0) + 1
                        }
                        articlePublishRefreshMap = updatedMap
                    }
                }
            )
        }
    }
}
