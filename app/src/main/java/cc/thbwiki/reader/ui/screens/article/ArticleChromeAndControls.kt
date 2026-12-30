package cc.thbwiki.reader.ui.screens.article

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.ui.components.ArticleInPageSearchBar
import cc.thbwiki.reader.ui.components.claritySafeHazeBackdrop
import cc.thbwiki.reader.ui.components.safeNonNegativeDp
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

@Stable
internal class ArticleToolbarChromeState(
    toolbarVisibleState: MutableState<Boolean>,
    toolbarProgressState: State<Float>,
    val nestedScrollConnection: NestedScrollConnection,
    val isDarkTheme: Boolean,
    val hazeState: HazeState,
    val glassStyle: HazeStyle
) {
    var toolbarVisible by toolbarVisibleState
    val toolbarProgress by toolbarProgressState
}

@Composable
internal fun rememberArticleToolbarChromeState(): ArticleToolbarChromeState {
    val toolbarVisibleState = remember { mutableStateOf(true) }
    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            private var accumulatedDelta = 0f
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy != 0f) {
                    if ((dy > 0f && accumulatedDelta < 0f) || (dy < 0f && accumulatedDelta > 0f)) {
                        accumulatedDelta = 0f
                    }
                    accumulatedDelta += dy
                    if (accumulatedDelta < -28f && toolbarVisibleState.value) {
                        toolbarVisibleState.value = false
                        accumulatedDelta = 0f
                    } else if (accumulatedDelta > 18f && !toolbarVisibleState.value) {
                        toolbarVisibleState.value = true
                        accumulatedDelta = 0f
                    }
                }
                return Offset.Zero
            }
        }
    }
    val toolbarProgressState = animateFloatAsState(
        targetValue = if (toolbarVisibleState.value) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = 340f
        ),
        label = "articleToolbarReveal"
    )
    val isDarkTheme = LocalThbDarkTheme.current
    val hazeState = rememberHazeState()
    val glassStyle = remember(isDarkTheme) {
        if (isDarkTheme) {
            HazeStyle(
                backgroundColor = Color(0xFF191619),
                tint = HazeTint(Color(0xFF1E1A1E).copy(alpha = 0.72f)),
                blurRadius = 24.dp,
                noiseFactor = 0.03f
            )
        } else {
            HazeStyle(
                backgroundColor = Color.White,
                tint = HazeTint(Color.White.copy(alpha = 0.62f)),
                blurRadius = 24.dp,
                noiseFactor = 0.03f
            )
        }
    }
    return ArticleToolbarChromeState(
        toolbarVisibleState = toolbarVisibleState,
        toolbarProgressState = toolbarProgressState,
        nestedScrollConnection = nestedScrollConnection,
        isDarkTheme = isDarkTheme,
        hazeState = hazeState,
        glassStyle = glassStyle
    )
}

@Composable
internal fun BoxScope.ArticleBottomFloatingControls(
    showBackToTop: Boolean,
    toolbarProgress: Float,
    isDarkTheme: Boolean,
    toolbarHazeState: HazeState,
    toolbarGlassStyle: HazeStyle,
    hasTocSections: Boolean,
    canShowInPageSearch: Boolean,
    showSearchBar: Boolean,
    totalComments: Int,
    showNavboxOrBreadcrumbAction: Boolean,
    isFavorite: Boolean,
    onBackToTop: () -> Unit,
    onTocClick: () -> Unit,
    onToggleSearchClick: () -> Unit,
    onCommentsClick: () -> Unit,
    onNavboxClick: () -> Unit,
    onToggleFavoriteClick: () -> Unit,
    onFontSheetClick: () -> Unit
) {
    val density = LocalDensity.current

    // 7. Back-to-Top Floating Button (spring-animated!)
    AnimatedVisibility(
        visible = showBackToTop,
        enter = scaleIn(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeIn(),
        exit = scaleOut(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .navigationBarsPadding()
            .padding(end = 18.dp, bottom = (20f + 64f * toolbarProgress.coerceIn(0f, 1f)).dp)
    ) {
        SmallFloatingActionButton(
            onClick = onBackToTop,
            shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
        ) {
            Icon(Icons.Rounded.ArrowUpward, contentDescription = "回到顶部")
        }
    }

    // 8. Real-Time Gaussian-Blurred Frosted White Expressive Floating Toolbar (auto-hides on scroll down)
    // Layered Box + dedicated matchParentSize haze backdrop strictly clipped to CircleShape
    // so RenderNode blur and border never overflow pill corners on any Android OEM.
    val toolbarHideOffsetPx = with(density) { 128.dp.toPx() }
    val pillShape = CircleShape
    Box(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = 14.dp)
            .graphicsLayer {
                val p = toolbarProgress.coerceIn(0f, 1f)
                translationY = (1f - p) * toolbarHideOffsetPx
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
        val toolbarIconTint = if (isDarkTheme) MaterialTheme.colorScheme.onSurface else Color(0xFF1F1A1D)
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(pillShape)
                .claritySafeHazeBackdrop(
                    state = toolbarHazeState,
                    style = toolbarGlassStyle,
                    fallbackScrim = if (isDarkTheme) Color(0xFF1C181C).copy(alpha = 0.92f) else Color.White.copy(alpha = 0.88f)
                )
        )
        Row(
            modifier = Modifier
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (hasTocSections) {
                IconButton(onClick = onTocClick) {
                    Icon(
                        Icons.AutoMirrored.Rounded.FormatListBulleted,
                        contentDescription = "目录",
                        tint = toolbarIconTint
                    )
                }
            }

            if (canShowInPageSearch) {
                IconButton(onClick = onToggleSearchClick) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = "页内搜索",
                        tint = if (showSearchBar) MaterialTheme.colorScheme.primary else toolbarIconTint
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onCommentsClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChatBubbleOutline,
                    contentDescription = "访客评论",
                    tint = toolbarIconTint,
                    modifier = Modifier.size(22.dp)
                )
                if (totalComments > 0) {
                    Badge(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 5.dp, end = 3.dp)
                    ) {
                        Text(
                            text = if (totalComments > 99) "99+" else "$totalComments",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = showNavboxOrBreadcrumbAction,
                enter = fadeIn(animationSpec = tween(260)) +
                    expandHorizontally(
                        expandFrom = Alignment.CenterHorizontally,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) +
                    scaleIn(
                        initialScale = 0.72f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ),
                exit = fadeOut(animationSpec = tween(180)) +
                    shrinkHorizontally(shrinkTowards = Alignment.CenterHorizontally) +
                    scaleOut(targetScale = 0.72f)
            ) {
                IconButton(onClick = onNavboxClick) {
                    Icon(
                        Icons.Rounded.Explore,
                        contentDescription = "相关导航",
                        tint = toolbarIconTint
                    )
                }
            }

            IconButton(onClick = onToggleFavoriteClick) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    contentDescription = "收藏",
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else toolbarIconTint
                )
            }

            IconButton(onClick = onFontSheetClick) {
                Icon(
                    Icons.Rounded.FormatSize,
                    contentDescription = "字号设置",
                    tint = toolbarIconTint
                )
            }
        }
    }
}

@Composable
internal fun BoxScope.ArticleTopChromeOverlay(
    isInPlaceQueryLoading: Boolean,
    showStickyBar: Boolean,
    hasArticle: Boolean,
    showSearchBar: Boolean,
    displayTitle: String,
    revisionSnapshot: ArticleRevisionSnapshot?,
    showDualPane: Boolean,
    isSupportingPaneOpen: Boolean,
    linkModeFabEnabled: Boolean,
    linkOpenMode: Int,
    canShowEditAction: Boolean,
    isSandboxPage: Boolean,
    searchQuery: String,
    safeSearchHitIdx: Int,
    totalSearchHits: Int,
    onReturnToLatestVersion: () -> Unit,
    onToggleSupportingPane: () -> Unit,
    onToggleLinkOpenMode: (Int) -> Unit,
    onDetachLinkModeFab: () -> Unit,
    onEditClick: () -> Unit,
    onShareClick: () -> Unit,
    onBack: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onPreviousSearchHit: () -> Unit,
    onNextSearchHit: () -> Unit,
    onClearSearchQuery: () -> Unit,
    onCloseSearchBar: () -> Unit
) {
    val reduceMotion = LocalThbReduceMotion.current
    val haptic = LocalHapticFeedback.current

    // Subtle top-edge MD3E wavy progress bar during same-page `#urlget` in-place query refreshes
    AnimatedVisibility(
        visible = isInPlaceQueryLoading,
        enter = if (reduceMotion) fadeIn(snap()) else fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
        exit = if (reduceMotion) fadeOut(snap()) else fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        modifier = Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
    ) {
        LinearWavyProgressIndicator(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
            amplitude = if (reduceMotion) 0f else 1f,
            wavelength = 24.dp
        )
    }

    // Sticky translucent top bar fades in smoothly only after scrolling past the hero
    AnimatedVisibility(
        visible = showStickyBar && hasArticle && !showSearchBar,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.align(Alignment.TopCenter)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 64.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                revisionSnapshot?.let { snap ->
                    Surface(
                        onClick = onReturnToLatestVersion,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Restore,
                                contentDescription = "返回最新版本",
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "#${snap.revId}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = ThbCodeFontFamily
                                ),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                if (showDualPane) {
                    IconButton(onClick = onToggleSupportingPane) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ViewSidebar,
                            contentDescription = if (isSupportingPaneOpen) "收起侧边栏" else "展开侧边栏",
                            tint = if (isSupportingPaneOpen) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }
                }
                AnimatedVisibility(
                    visible = !linkModeFabEnabled,
                    enter = fadeIn(tween(200)) +
                        scaleIn(tween(220, easing = FastOutSlowInEasing), initialScale = 0.72f) +
                        expandHorizontally(tween(220, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(150)) +
                        scaleOut(tween(180, easing = FastOutSlowInEasing), targetScale = 0.72f) +
                        shrinkHorizontally(tween(200, easing = FastOutSlowInEasing))
                ) {
                    val isSamePageMode = linkOpenMode == 1
                    val iconTint by animateColorAsState(
                        targetValue = if (isSamePageMode) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        animationSpec = tween(180),
                        label = "topBarLinkModeTint"
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = {
                                    val nextMode = if (isSamePageMode) 0 else 1
                                    onToggleLinkOpenMode(nextMode)
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onDetachLinkModeFab()
                                }
                            )
                    ) {
                        AnimatedContent(
                            targetState = isSamePageMode,
                            transitionSpec = {
                                (fadeIn(tween(160)) + scaleIn(tween(180), initialScale = 0.75f))
                                    .togetherWith(fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.75f))
                            },
                            label = "topBarLinkModeIcon"
                        ) { samePage ->
                            Icon(
                                imageVector = if (samePage) Icons.Rounded.SwapHoriz else Icons.Rounded.Layers,
                                contentDescription = if (samePage) "原页面打开（点击切换，长按转为悬浮按钮）" else "新页面打开（点击切换，长按转为悬浮按钮）",
                                tint = iconTint,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
                if (canShowEditAction) {
                    IconButton(onClick = onEditClick) {
                        Icon(
                            imageVector = Icons.Rounded.EditNote,
                            contentDescription = "编辑词条",
                            tint = if (isSandboxPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                IconButton(onClick = onShareClick) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "分享词条",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }

    // Floating Circular Back Button (auto-hides when in-page search takes over the full top bar)
    AnimatedVisibility(
        visible = !showSearchBar,
        enter = if (reduceMotion) {
            fadeIn(snap())
        } else {
            fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) +
                scaleIn(MaterialTheme.motionScheme.fastSpatialSpec(), initialScale = 0.82f)
        },
        exit = if (reduceMotion) {
            fadeOut(snap())
        } else {
            fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                scaleOut(MaterialTheme.motionScheme.fastSpatialSpec(), targetScale = 0.82f)
        },
        modifier = Modifier
            .align(Alignment.TopStart)
            .statusBarsPadding()
            .padding(start = 14.dp, top = 8.dp)
    ) {
        Surface(
            onClick = onBack,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            shadowElevation = 4.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier.size(42.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }

    // Full-width MD3E Floating In-Page Search Capsule (takes over entire top bar with integrated back button)
    ArticleInPageSearchBar(
        visible = showSearchBar && hasArticle,
        query = searchQuery,
        onQueryChange = onSearchQueryChange,
        currentHitIndex = safeSearchHitIdx,
        totalHits = totalSearchHits,
        onPreviousHit = onPreviousSearchHit,
        onNextHit = onNextSearchHit,
        onClearQuery = onClearSearchQuery,
        onClose = onCloseSearchBar,
        modifier = Modifier.align(Alignment.TopCenter)
    )
}

/**
 * Draggable Mini Floating Action Button for Link Open Mode (detached from TopBar).
 * Preserves 1:1 rubber-band tracking, inertial decay glide, soft spring settle, and long-press dock-back.
 */
@Composable
internal fun ArticleLinkModeDraggableFab(
    linkModeFabEnabled: Boolean,
    linkModeFabXFraction: Float,
    linkModeFabYFraction: Float,
    linkOpenMode: Int,
    onToggleLinkOpenMode: (Int) -> Unit,
    onDockToTopBar: suspend () -> Unit,
    onPersistPosition: suspend (xFraction: Float, yFraction: Float) -> Unit
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val containerW = with(density) { maxWidth.toPx() }
        val containerH = with(density) { maxHeight.toPx() }
        val fabSizeDp = 42.dp
        val fabSizePx = with(density) { fabSizeDp.toPx() }
        val edgeMarginPx = with(density) { 12.dp.toPx() }
        val minY = with(density) { 96.dp.toPx() }
        val maxY = (containerH - fabSizePx - with(density) { 132.dp.toPx() }).coerceAtLeast(minY)
        val minX = edgeMarginPx
        val maxX = (containerW - fabSizePx - edgeMarginPx).coerceAtLeast(minX)
        val dragSlopPx = with(density) { 6.dp.toPx() }

        fun rubberBand(value: Float, minVal: Float, maxVal: Float): Float = when {
            value < minVal -> minVal - (minVal - value) * 0.28f
            value > maxVal -> maxVal + (value - maxVal) * 0.28f
            else -> value
        }

        var fabX by remember {
            mutableFloatStateOf((minX + (maxX - minX) * linkModeFabXFraction).coerceIn(minX, maxX))
        }
        var fabY by remember {
            mutableFloatStateOf((minY + (maxY - minY) * linkModeFabYFraction).coerceIn(minY, maxY))
        }
        var isPressedFab by remember { mutableStateOf(false) }
        var isDraggingFab by remember { mutableStateOf(false) }
        var dragTiltTarget by remember { mutableFloatStateOf(0f) }
        var iconNudgeTargetX by remember { mutableFloatStateOf(0f) }
        var iconNudgeTargetY by remember { mutableFloatStateOf(0f) }
        var settleJob by remember { mutableStateOf<Job?>(null) }

        LaunchedEffect(linkModeFabEnabled, linkModeFabXFraction, linkModeFabYFraction, maxX, maxY) {
            if (!isDraggingFab && settleJob?.isActive != true) {
                fabX = (minX + (maxX - minX) * linkModeFabXFraction).coerceIn(minX, maxX)
                fabY = (minY + (maxY - minY) * linkModeFabYFraction).coerceIn(minY, maxY)
            }
        }

        val dragScale by animateFloatAsState(
            targetValue = when {
                isDraggingFab -> 1.13f
                isPressedFab -> 0.93f
                else -> 1f
            },
            animationSpec = spring(dampingRatio = 0.68f, stiffness = 560f),
            label = "linkFabDragScale"
        )
        val dragShadow by animateDpAsState(
            targetValue = if (isDraggingFab) 14.dp else if (isPressedFab) 4.dp else 7.dp,
            animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
            label = "linkFabShadow"
        )
        val dragTilt by animateFloatAsState(
            targetValue = dragTiltTarget,
            animationSpec = spring(dampingRatio = 0.62f, stiffness = 480f),
            label = "linkFabTilt"
        )
        val iconNudgeX by animateFloatAsState(
            targetValue = iconNudgeTargetX,
            animationSpec = spring(dampingRatio = 0.65f, stiffness = 520f),
            label = "linkFabIconNudgeX"
        )
        val iconNudgeY by animateFloatAsState(
            targetValue = iconNudgeTargetY,
            animationSpec = spring(dampingRatio = 0.65f, stiffness = 520f),
            label = "linkFabIconNudgeY"
        )

        val isSamePageMode = linkOpenMode == 1
        val fabContainerColor by animateColorAsState(
            targetValue = if (isSamePageMode) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            animationSpec = tween(200),
            label = "linkFabContainerColor"
        )
        val fabContentColor by animateColorAsState(
            targetValue = if (isSamePageMode) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            animationSpec = tween(200),
            label = "linkFabContentColor"
        )

        val currentIsSamePage by rememberUpdatedState(isSamePageMode)

        AnimatedVisibility(
            visible = linkModeFabEnabled,
            enter = fadeIn(tween(220)) +
                scaleIn(spring(dampingRatio = 0.72f, stiffness = 420f), initialScale = 0.55f),
            exit = fadeOut(tween(160)) +
                scaleOut(tween(180, easing = FastOutSlowInEasing), targetScale = 0.55f),
            modifier = Modifier.offset {
                IntOffset(fabX.roundToInt(), fabY.roundToInt())
            }
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = fabContainerColor,
                shadowElevation = safeNonNegativeDp(dragShadow),
                modifier = Modifier
                    .size(fabSizeDp)
                    .graphicsLayer {
                        scaleX = dragScale
                        scaleY = dragScale
                        rotationZ = dragTilt
                    }
                    .pointerInput(minX, maxX, minY, maxY) {
                        val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            settleJob?.cancel()
                            settleJob = null
                            isPressedFab = true

                            val velocityTracker = VelocityTracker()
                            velocityTracker.addPosition(
                                down.uptimeMillis,
                                Offset(fabX + down.position.x, fabY + down.position.y)
                            )

                            var totalDx = 0f
                            var totalDy = 0f
                            var unclampedX = fabX
                            var unclampedY = fabY
                            var dragging = false
                            var longPressTriggered = false

                            val longPressJob = scope.launch {
                                delay(longPressTimeoutMs)
                                if (!dragging) {
                                    longPressTriggered = true
                                    isPressedFab = false
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onDockToTopBar()
                                }
                            }

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                        ?: event.changes.firstOrNull()
                                        ?: break
                                    if (!change.pressed) {
                                        change.consume()
                                        break
                                    }
                                    if (longPressTriggered) {
                                        change.consume()
                                        continue
                                    }

                                    val delta = change.positionChange()
                                    if (delta != Offset.Zero) {
                                        totalDx += delta.x
                                        totalDy += delta.y
                                        if (!dragging && hypot(totalDx.toDouble(), totalDy.toDouble()) >= dragSlopPx) {
                                            dragging = true
                                            isDraggingFab = true
                                            longPressJob.cancel()
                                            unclampedX = fabX
                                            unclampedY = fabY
                                        }
                                        if (dragging) {
                                            change.consume()
                                            unclampedX += delta.x
                                            unclampedY += delta.y
                                            // Synchronous 1:1 update with soft rubber-band past safe bounds
                                            fabX = rubberBand(unclampedX, minX, maxX)
                                            fabY = rubberBand(unclampedY, minY, maxY)
                                            velocityTracker.addPosition(
                                                change.uptimeMillis,
                                                Offset(fabX + change.position.x, fabY + change.position.y)
                                            )
                                            dragTiltTarget = (delta.x * 0.42f).coerceIn(-11f, 11f)
                                            iconNudgeTargetX = (delta.x * 0.28f).coerceIn(-6f, 6f)
                                            iconNudgeTargetY = (delta.y * 0.28f).coerceIn(-6f, 6f)
                                        }
                                    }
                                }
                            } finally {
                                longPressJob.cancel()
                                isPressedFab = false
                                isDraggingFab = false
                                dragTiltTarget = 0f
                                iconNudgeTargetX = 0f
                                iconNudgeTargetY = 0f
                            }

                            if (longPressTriggered) return@awaitEachGesture

                            if (!dragging) {
                                // Clean tap -> toggle link open mode
                                val nextMode = if (currentIsSamePage) 0 else 1
                                onToggleLinkOpenMode(nextMode)
                            } else {
                                // Free placement with natural inertial glide + soft boundary spring settle
                                val velocity = velocityTracker.calculateVelocity()
                                val vx = velocity.x.coerceIn(-2800f, 2800f)
                                val vy = velocity.y.coerceIn(-2800f, 2800f)
                                val startX = fabX
                                val startY = fabY
                                settleJob = scope.launch {
                                    val decaySpec = exponentialDecay<Float>(frictionMultiplier = 4.6f)
                                    val animX = Animatable(startX)
                                    val animY = Animatable(startY)
                                    coroutineScope {
                                        launch {
                                            if (startX in minX..maxX && abs(vx) > 90f) {
                                                animX.updateBounds(minX, maxX)
                                                animX.animateDecay(vx, decaySpec) { fabX = value }
                                            } else if (startX !in minX..maxX) {
                                                animX.animateTo(
                                                    startX.coerceIn(minX, maxX),
                                                    spring(dampingRatio = 0.72f, stiffness = 460f)
                                                ) { fabX = value }
                                            }
                                        }
                                        launch {
                                            if (startY in minY..maxY && abs(vy) > 90f) {
                                                animY.updateBounds(minY, maxY)
                                                animY.animateDecay(vy, decaySpec) { fabY = value }
                                            } else if (startY !in minY..maxY) {
                                                animY.animateTo(
                                                    startY.coerceIn(minY, maxY),
                                                    spring(dampingRatio = 0.72f, stiffness = 460f)
                                                ) { fabY = value }
                                            }
                                        }
                                    }
                                    val finalX = fabX.coerceIn(minX, maxX)
                                    val finalY = fabY.coerceIn(minY, maxY)
                                    fabX = finalX
                                    fabY = finalY
                                    val xFrac = if (maxX > minX) (finalX - minX) / (maxX - minX) else 1f
                                    val yFrac = if (maxY > minY) (finalY - minY) / (maxY - minY) else 0.58f
                                    onPersistPosition(xFrac, yFrac)
                                }
                            }
                        }
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    AnimatedContent(
                        targetState = isSamePageMode,
                        transitionSpec = {
                            (fadeIn(tween(160)) + scaleIn(tween(180), initialScale = 0.72f))
                                .togetherWith(fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.72f))
                        },
                        label = "linkFabIcon"
                    ) { samePage ->
                        Icon(
                            imageVector = if (samePage) Icons.Rounded.SwapHoriz else Icons.Rounded.Layers,
                            contentDescription = if (samePage) "原页面打开（点击切换，拖动移位，长按归位）" else "新页面打开（点击切换，拖动移位，长按归位）",
                            tint = fabContentColor,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer {
                                    translationX = iconNudgeX
                                    translationY = iconNudgeY
                                }
                        )
                    }
                }
            }
        }
    }
}
