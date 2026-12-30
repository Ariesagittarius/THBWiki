package cc.thbwiki.reader.ui.navigation

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import cc.thbwiki.reader.data.editor.ArticleEditRequest
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.components.LocalEditingCapabilities
import cc.thbwiki.reader.ui.components.editor.EditorTemplateToolOverlay
import cc.thbwiki.reader.ui.screens.AdvancedSearchSessionCache
import cc.thbwiki.reader.ui.screens.ArticleEditorScreen
import cc.thbwiki.reader.ui.screens.ArticleScreen
import cc.thbwiki.reader.ui.screens.ArticleSessionCache
import cc.thbwiki.reader.ui.screens.SearchSessionCache
import cc.thbwiki.reader.ui.screens.SitewideCommentsScreen
import cc.thbwiki.reader.ui.screens.TemplateBrowserScreen
import cc.thbwiki.reader.ui.screens.TemplateInspectorScreen
import cc.thbwiki.reader.ui.screens.UserProfileScreen
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.viewmodel.LocalOverlaySavedStateHandle
import cc.thbwiki.reader.ui.viewmodel.OverlayStackStoreViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.pow
import kotlin.math.tanh

internal sealed interface ReaderOverlayEntry {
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
        val userId: Int = 0,
        val initialTab: Int = 0
    ) : ReaderOverlayEntry {
        override val breadcrumbLabel: String get() = "用户:$username"
    }

    data class SpecialPage(
        override val slotId: String = UUID.randomUUID().toString(),
        override val pageId: String = UUID.randomUUID().toString(),
        val destination: SpecialPageDestination
    ) : ReaderOverlayEntry {
        override val breadcrumbLabel: String get() = destination.overlayBreadcrumbLabel()
    }

    data class SitewideComments(
        override val slotId: String = UUID.randomUUID().toString(),
        override val pageId: String = UUID.randomUUID().toString()
    ) : ReaderOverlayEntry {
        override val breadcrumbLabel: String get() = "全站实时评论"
    }

    data class TemplateBrowser(
        override val slotId: String = UUID.randomUUID().toString(),
        override val pageId: String = UUID.randomUUID().toString()
    ) : ReaderOverlayEntry {
        override val breadcrumbLabel: String get() = "模板浏览器"
    }

    data class TemplateInspector(
        override val slotId: String = UUID.randomUUID().toString(),
        override val pageId: String = UUID.randomUUID().toString(),
        val templateName: String
    ) : ReaderOverlayEntry {
        override val breadcrumbLabel: String get() = "模板:$templateName"
    }
}

/**
 * Renders the layered `ArticleStack` overlay (supporting live 2-phase predictive back across
 * CrossActivity / SharedAxisX / Crossfade modes and peer fade-through transitions) plus the
 * full-screen [ArticleEditorScreen] overlay mounted above it.
 */
@Composable
internal fun ReaderOverlayStackLayer(
    articleStack: SnapshotStateList<ReaderOverlayEntry>,
    overlayStoreVm: OverlayStackStoreViewModel,
    repository: WikiRepository,
    navController: NavHostController,
    scope: CoroutineScope,
    density: Density,
    isDarkTheme: Boolean,
    pageTransitionMode: Int,
    emphasizedDecelerate: Easing,
    emphasizedAccelerate: Easing,
    containerWidthPx: Float,
    containerHeightPx: Float,
    enterProgress: Animatable<Float, AnimationVector1D>,
    backProgress: Animatable<Float, AnimationVector1D>,
    verticalFloatPx: Animatable<Float, AnimationVector1D>,
    exitAlpha: Animatable<Float, AnimationVector1D>,
    swipeEdgeDir: Float,
    onActiveSwipeEdgeChange: (Int) -> Unit,
    isDraggingBack: Boolean,
    onIsDraggingBackChange: (Boolean) -> Unit,
    isEjectingBack: Boolean,
    onIsEjectingBackChange: (Boolean) -> Unit,
    isDirectFadingOut: Boolean,
    onIsDirectFadingOutChange: (Boolean) -> Unit,
    isInPlaceReplacing: Boolean,
    underRecedeFactor: Float,
    rootUnderTransformActive: Boolean,
    originTabLabel: String,
    activeEditorRequest: ArticleEditRequest?,
    activeEditorSessionId: String?,
    lastEditorRequest: ArticleEditRequest?,
    lastEditorSessionId: String?,
    onActiveEditorRequestChange: (ArticleEditRequest?) -> Unit,
    onEditorDisposed: (String) -> Unit,
    articlePublishRefreshMap: Map<String, Int>,
    onArticlePublishRefreshMapChange: (Map<String, Int>) -> Unit,
    openArticle: (String) -> Unit,
    openArticleFromArticle: (String) -> Unit,
    updateArticleInPlace: (String) -> Unit,
    switchArticlePeerInPlace: (String) -> Unit,
    openArticleRevision: (ArticleRevisionSnapshot) -> Unit,
    openUserProfile: (username: String, userId: Int) -> Unit,
    openUserProfileWithTab: (username: String, userId: Int, initialTab: Int) -> Unit,
    openSpecialDestination: (SpecialPageDestination) -> Boolean,
    openSitewideComments: () -> Unit,
    openTemplateBrowser: () -> Unit,
    openTemplateInspector: (String) -> Unit,
    onOpenCreatePage: (() -> Unit)? = null,
    popArticlesDirect: (Int) -> Unit
) {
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
            onIsDraggingBackChange(true)
            var initialTouchY: Float? = null
            var maxRawProgress = 0f
            try {
                progressFlow.collect { event ->
                    if (initialTouchY == null) initialTouchY = event.touchY
                    onActiveSwipeEdgeChange(event.swipeEdge)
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
                    onIsDraggingBackChange(false)
                    onIsDirectFadingOutChange(true)
                    backProgress.snapTo(0f)
                    verticalFloatPx.snapTo(0f)
                    exitAlpha.animateTo(0f, tween(105, easing = FastOutLinearInEasing))
                    if (articleStack.isNotEmpty()) articleStack.removeAt(articleStack.lastIndex)
                    exitAlpha.snapTo(1f)
                    enterProgress.snapTo(1f)
                    onIsDirectFadingOutChange(false)
                } else {
                    // Real predictive drag release -> crisp post-commit layered eject
                    onIsEjectingBackChange(true)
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
                    onIsDraggingBackChange(false)
                    onIsEjectingBackChange(false)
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
                    onIsDraggingBackChange(false)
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
                        val hostLifecycleOwner = LocalLifecycleOwner.current
                        val entryScopeKey = "overlay_${targetEntry.pageId}"
                        val entryOwner = remember(entryScopeKey) {
                            overlayStoreVm.ownerFor(entryScopeKey)
                        }
                        val entryHandle = remember(entryScopeKey) {
                            overlayStoreVm.savedStateHandleFor(entryScopeKey)
                        }
                        DisposableEffect(entryOwner, hostLifecycleOwner, isTop) {
                            val observer = LifecycleEventObserver { source, _ ->
                                entryOwner.syncLifecycleState(source.lifecycle.currentState, isTop)
                            }
                            entryOwner.syncLifecycleState(hostLifecycleOwner.lifecycle.currentState, isTop)
                            hostLifecycleOwner.lifecycle.addObserver(observer)
                            onDispose {
                                hostLifecycleOwner.lifecycle.removeObserver(observer)
                            }
                        }
                        CompositionLocalProvider(
                            LocalViewModelStoreOwner provides entryOwner,
                            LocalSavedStateRegistryOwner provides entryOwner,
                            LocalLifecycleOwner provides entryOwner,
                            LocalOverlaySavedStateHandle provides entryHandle
                        ) {
                        when (targetEntry) {
                            is ReaderOverlayEntry.Article -> {
                                ArticleScreen(
                                    title = targetEntry.rawTitle,
                                    gateway = repository,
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
                                    onOpenEditor = if (LocalEditingCapabilities.current.canOpenEditor) {
                                        { editReq ->
                                            onActiveEditorRequestChange(editReq)
                                        }
                                    } else null,
                                    onOpenTemplateInspector = openTemplateInspector,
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
                                    initialTab = targetEntry.initialTab,
                                    gateway = repository,
                                    onBack = { popArticlesDirect(1) },
                                    onOpenArticle = openArticle,
                                    onOpenUserProfile = openUserProfile,
                                    onPreviewRevision = openArticleRevision
                                )
                            }
                            is ReaderOverlayEntry.SpecialPage -> {
                                SpecialPageOverlayContent(
                                    destination = targetEntry.destination,
                                    repository = repository,
                                    onBack = { popArticlesDirect(1) },
                                    onOpenArticle = openArticle,
                                    onOpenArticleRevision = openArticleRevision,
                                    onOpenUserProfile = openUserProfile,
                                    onOpenUserProfileWithTab = openUserProfileWithTab,
                                    onNavigateSpecial = openSpecialDestination,
                                    onOpenSitewideComments = openSitewideComments,
                                    onOpenTemplateBrowser = openTemplateBrowser,
                                    onOpenCreatePage = if (LocalEditingCapabilities.current.canCreatePages) {
                                        onOpenCreatePage
                                    } else null
                                )
                            }
                            is ReaderOverlayEntry.SitewideComments -> {
                                SitewideCommentsScreen(
                                    repository = repository,
                                    onBack = { popArticlesDirect(1) },
                                    onOpenArticle = openArticle,
                                    onOpenUserProfile = openUserProfile
                                )
                            }
                            is ReaderOverlayEntry.TemplateBrowser -> {
                                TemplateBrowserScreen(
                                    repository = repository,
                                    onBack = { popArticlesDirect(1) },
                                    onOpenTemplateInspector = openTemplateInspector,
                                    onOpenArticle = openArticle
                                )
                            }
                            is ReaderOverlayEntry.TemplateInspector -> {
                                TemplateInspectorScreen(
                                    templateName = targetEntry.templateName,
                                    repository = repository,
                                    onBack = { popArticlesDirect(1) },
                                    onOpenArticle = openArticle,
                                    onOpenTemplateInspector = openTemplateInspector
                                )
                            }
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
    val reduceMotion = LocalThbReduceMotion.current
    val canOpenEditor = LocalEditingCapabilities.current.canOpenEditor
    AnimatedVisibility(
        visible = canOpenEditor && activeEditorRequest != null,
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
        val editorSid = activeEditorSessionId ?: lastEditorSessionId ?: return@AnimatedVisibility
        val hostLifecycleOwner = LocalLifecycleOwner.current
        val isEditorActive = activeEditorRequest != null
        val editorScopeKey = "editor_$editorSid"
        val editorOwner = remember(editorScopeKey) {
            overlayStoreVm.ownerFor(editorScopeKey)
        }
        val editorHandle = remember(editorScopeKey) {
            overlayStoreVm.savedStateHandleFor(editorScopeKey)
        }
        DisposableEffect(editorOwner, hostLifecycleOwner, isEditorActive) {
            val observer = LifecycleEventObserver { source, _ ->
                editorOwner.syncLifecycleState(source.lifecycle.currentState, isTop = isEditorActive)
            }
            editorOwner.syncLifecycleState(hostLifecycleOwner.lifecycle.currentState, isTop = isEditorActive)
            hostLifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                hostLifecycleOwner.lifecycle.removeObserver(observer)
            }
        }
        DisposableEffect(editorSid) {
            onDispose {
                onEditorDisposed(editorSid)
            }
        }
        CompositionLocalProvider(
            LocalViewModelStoreOwner provides editorOwner,
            LocalSavedStateRegistryOwner provides editorOwner,
            LocalLifecycleOwner provides editorOwner,
            LocalOverlaySavedStateHandle provides editorHandle
        ) {
        ArticleEditorScreen(
            request = editorReq,
            gateway = repository,
            createPageGateway = repository,
            templateToolOverlay = { stack, onInsertAndClose ->
                EditorTemplateToolOverlay(
                    stack = stack,
                    articleGateway = repository,
                    templateRepository = repository,
                    onInsertSnippetAndClose = onInsertAndClose,
                    onFallbackSpecialDestination = openSpecialDestination,
                    onOpenSitewideComments = openSitewideComments
                )
            },
            onClose = { onActiveEditorRequestChange(null) },
            onPublished = { canonicalTitle, noChange ->
                onActiveEditorRequestChange(null)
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
                    onArticlePublishRefreshMapChange(updatedMap)
                    if (editorReq.isCreateNewPage) {
                        val isSameTop = topArticle != null &&
                            WikiTargetRef.isSamePageTitle(topArticle.cleanTitle, canonicalTitle)
                        if (!isSameTop) {
                            openArticle(canonicalTitle)
                        }
                    }
                }
            }
        )
        }
    }
}
