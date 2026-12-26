package cc.thbwiki.reader.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import cc.thbwiki.reader.data.model.WikiBlock
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import cc.thbwiki.reader.data.model.HomeNewsItem
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * Material 3 Expressive scalloped petal / flower shape (花瓣).
 */
fun ScallopPetalShape(lobes: Int = 8, amplitude: Float = 0.068f): Shape = GenericShape { size, _ ->
    val cx = size.width / 2f
    val cy = size.height / 2f
    val maxR = minOf(cx, cy)
    val steps = 180
    for (i in 0..steps) {
        val theta = (i.toFloat() / steps) * (2f * PI.toFloat())
        val r = maxR * (1f - amplitude + amplitude * cos(lobes * theta))
        val x = cx + r * cos(theta)
        val y = cy + r * sin(theta)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/**
 * Smooth organic exhibition oval/superellipse window.
 */
fun OrganicOvalShape(): Shape = GenericShape { size, _ ->
    val cx = size.width / 2f
    val cy = size.height / 2f
    val rx = size.width * 0.49f
    val ry = size.height * 0.48f
    val steps = 120
    val n = 2.5f
    for (i in 0..steps) {
        val t = (i.toFloat() / steps) * (2f * PI.toFloat())
        val ct = cos(t)
        val st = sin(t)
        val x = cx + rx * sign(ct) * abs(ct).toDouble().pow((2.0 / n)).toFloat()
        val y = cy + ry * sign(st) * abs(st).toDouble().pow((2.0 / n)).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/**
 * Borderless tonal expressive chip using secondary/primary theme containers with tight spacing.
 */
@Composable
fun ExpressiveCategoryChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    useSecondary: Boolean = true,
    accentVariant: Int = -1
) {
    val resolvedVariant = if (accentVariant >= 0) accentVariant else if (useSecondary) 1 else 0
    val (bg, fg) = when (resolvedVariant) {
        1 -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.74f) to
            MaterialTheme.colorScheme.onTertiaryContainer
        2 -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f) to
            MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.68f) to
            MaterialTheme.colorScheme.onPrimaryContainer
    }
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = bg,
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            ),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
    }
}

/**
 * Dual-row slowly counter-scrolling ("缓慢双向奔赴") trending marquee pills
 * filled with borderless secondary / tertiary theme colors.
 */
@Composable
fun DualOppositeMarquee(
    items: List<HomeNewsItem>,
    onItemClick: (HomeNewsItem) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val reduceMotion = cc.thbwiki.reader.ui.theme.LocalThbReduceMotion.current
    val topRow = remember(items, reduceMotion) {
        val raw = items.filterIndexed { idx, _ -> idx % 2 == 0 }.ifEmpty { items }
        if (reduceMotion) raw else raw + raw + raw
    }
    val bottomRow = remember(items, reduceMotion) {
        val raw = items.filterIndexed { idx, _ -> idx % 2 == 1 }.ifEmpty { items }
        if (reduceMotion) raw else raw + raw + raw
    }

    val topScroll = rememberScrollState()
    val bottomScroll = rememberScrollState()

    LaunchedEffect(topRow, reduceMotion) {
        if (reduceMotion) return@LaunchedEffect
        var lastNanos = 0L
        var accum = 0f
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L && !topScroll.isScrollInProgress && topScroll.maxValue > 0) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    accum += dt * 34f
                    val step = accum.toInt()
                    if (step > 0) {
                        accum -= step
                        val third = (topScroll.maxValue / 3).coerceAtLeast(1)
                        val next = topScroll.value + step
                        topScroll.dispatchRawDelta(
                            if (next >= third * 2) -(third.toFloat()) else step.toFloat()
                        )
                    }
                }
                lastNanos = now
            }
        }
    }

    LaunchedEffect(bottomRow, reduceMotion) {
        if (reduceMotion) return@LaunchedEffect
        var initialized = false
        var lastNanos = 0L
        var accum = 0f
        while (true) {
            withFrameNanos { now ->
                if (bottomScroll.maxValue > 0) {
                    val third = (bottomScroll.maxValue / 3).coerceAtLeast(1)
                    if (!initialized) {
                        bottomScroll.dispatchRawDelta((third * 2).toFloat())
                        initialized = true
                    } else if (lastNanos != 0L && !bottomScroll.isScrollInProgress) {
                        val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                        accum += dt * 30f
                        val step = accum.toInt()
                        if (step > 0) {
                            accum -= step
                            val next = bottomScroll.value - step
                            bottomScroll.dispatchRawDelta(
                                if (next <= third / 2) third.toFloat() else -step.toFloat()
                            )
                        }
                    }
                }
                lastNanos = now
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(topScroll)
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            topRow.forEachIndexed { idx, item ->
                MarqueeTrendPill(
                    item = item,
                    useTertiary = false,
                    rising = idx % 2 == 0,
                    onClick = { onItemClick(item) }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(bottomScroll)
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            bottomRow.forEachIndexed { idx, item ->
                MarqueeTrendPill(
                    item = item,
                    useTertiary = true,
                    rising = idx % 2 == 1,
                    onClick = { onItemClick(item) }
                )
            }
        }
    }
}

@Composable
private fun MarqueeTrendPill(
    item: HomeNewsItem,
    useTertiary: Boolean,
    rising: Boolean,
    onClick: () -> Unit
) {
    val fg = MaterialTheme.colorScheme.onSurface
    val borderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
    val arrowTint = if (rising) Color(0xFF1E8E3E) else Color(0xFFD93025)

    Surface(
        onClick = onClick,
        enabled = !item.targetPage.isNullOrBlank(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.2.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (useTertiary) Icons.AutoMirrored.Rounded.MenuBook else Icons.Rounded.Image,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = item.text.take(24) + if (item.text.length > 24) "…" else "",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                ),
                color = fg,
                maxLines = 1
            )
            Icon(
                imageVector = if (rising) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                contentDescription = null,
                tint = arrowTint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

data class ParallaxWanderItem(
    val kicker: String,
    val title: String,
    val targetPage: String,
    val summary: String,
    val imageUrl: String? = null
)

/**
 * Japanese-inspired layered parallax card stack ("漫游") — borderless, using secondary theme container.
 * Drag horizontally to flip through randomized Gensokyo characters/entries with multi-layer depth parallax.
 */
@Composable
fun GensokyoParallaxDeckCard(
    items: List<ParallaxWanderItem>,
    onItemClick: (ParallaxWanderItem) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return

    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { items.size })
    val activeItem = items[pagerState.currentPage.coerceIn(0, items.lastIndex)]
    val dragOffset = remember { Animatable(0f) }

    val secondary = MaterialTheme.colorScheme.secondary
    val secondaryContainer = MaterialTheme.colorScheme.secondaryContainer
    val surfaceColor = MaterialTheme.colorScheme.surface

    Surface(
        shape = RoundedCornerShape(32.dp),
        color = secondaryContainer.copy(alpha = 0.42f),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Dynamic artwork-matched ambient backdrop that crossfades smoothly with each swiped card
            Crossfade(
                targetState = activeItem.imageUrl,
                animationSpec = tween(durationMillis = 520),
                modifier = Modifier.matchParentSize(),
                label = "wanderBackdrop"
            ) { url ->
                if (!url.isNullOrBlank()) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = url,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .blur(48.dp)
                                .alpha(0.52f)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to surfaceColor.copy(alpha = 0.56f),
                                        0.5f to surfaceColor.copy(alpha = 0.42f),
                                        1.0f to surfaceColor.copy(alpha = 0.58f)
                                    )
                                )
                        )
                    }
                }
            }

            // Subtle Japanese Seigaiha / concentric wave parallax motif in background (smooth, continuous, zero wrap-around jump)
            Canvas(modifier = Modifier.matchParentSize()) {
                val continuousPage = pagerState.currentPage + pagerState.currentPageOffsetFraction
                val maxSpan = (items.size - 1).coerceAtLeast(1).toFloat()
                val progress = (continuousPage / maxSpan).coerceIn(0f, 1f)
                val waveShiftX = (progress - 0.5f) * size.width * 0.28f
                val waveBreathY = kotlin.math.sin(progress * kotlin.math.PI).toFloat() * 18f
                val waveColor = secondary.copy(alpha = 0.13f)
                val radii = listOf(58f, 96f, 134f, 172f)
                val centers = listOf(
                    Offset(size.width * 0.22f - waveShiftX, size.height * 0.88f - waveBreathY),
                    Offset(size.width * 0.78f + waveShiftX * 0.85f, size.height * 0.20f + waveBreathY)
                )
                centers.forEach { c ->
                    radii.forEach { r ->
                        drawCircle(
                            color = waveColor,
                            radius = r,
                            center = c,
                            style = Stroke(width = 1.6f)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header row: "漫游" pill badge + editorial index counter (e.g. 01 / 08)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Explore,
                                contentDescription = null,
                                tint = secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "漫游",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    val currentNum = (pagerState.currentPage + 1).coerceIn(1, items.size)
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.68f),
                        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = "%02d / %02d".format(currentNum, items.size),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                // Multi-Layer 3D Depth Parallax Gallery Pager (五层真景深视差展架)
                HorizontalPager(
                    state = pagerState,
                    contentPadding = PaddingValues(horizontal = 32.dp),
                    pageSpacing = 6.dp,
                    beyondViewportPageCount = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(326.dp)
                ) { page ->
                    val item = items[page]
                    val pageOffset = (
                        (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                    ).coerceIn(-2f, 2f)
                    val absOffset = abs(pageOffset).coerceIn(0f, 1.5f)
                    val focusFactor = (1f - absOffset).coerceIn(0f, 1f)

                    val cardScale = 0.86f + 0.14f * focusFactor
                    val arcDropPx = absOffset * 20f
                    val perspectiveYaw = (-pageOffset * 12f).coerceIn(-16f, 16f)
                    val gentleTilt = -pageOffset * 2.2f
                    val inactiveDimAlpha = ((1f - focusFactor) * 0.28f).coerceIn(0f, 0.30f)

                    Surface(
                        onClick = {
                            if (pagerState.currentPage == page) {
                                onItemClick(item)
                            } else {
                                scope.launch { pagerState.animateScrollToPage(page) }
                            }
                        },
                        shape = RoundedCornerShape(30.dp),
                        color = Color(0xFF141114),
                        border = BorderStroke(
                            width = 0.9.dp,
                            color = Color.White.copy(alpha = 0.12f + 0.16f * focusFactor)
                        ),
                        shadowElevation = (4 + 8 * focusFactor).dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(302.dp)
                            .zIndex(focusFactor)
                            .graphicsLayer {
                                cameraDistance = 14f * density
                                scaleX = cardScale
                                scaleY = cardScale
                                translationY = arcDropPx
                                rotationY = perspectiveYaw
                                rotationZ = gentleTilt
                            }
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            // Layer 1: Deep window-frame parallax artwork (1.28x overscan + strong opposite horizontal glide)
                            if (!item.imageUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = item.imageUrl,
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            scaleX = 1.28f
                                            scaleY = 1.28f
                                            translationX = pageOffset * 135f
                                            translationY = absOffset * -14f
                                        }
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.linearGradient(
                                                listOf(secondary, MaterialTheme.colorScheme.tertiary)
                                            )
                                        )
                                )
                            }

                            // Layer 2: Dynamic specular light sweep that glides across the print surface during swipe
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        translationX = pageOffset * 180f
                                        alpha = (0.14f + 0.18f * absOffset).coerceIn(0f, 0.28f)
                                    }
                                    .background(
                                        Brush.linearGradient(
                                            colorStops = arrayOf(
                                                0.0f to Color.Transparent,
                                                0.42f to Color.White.copy(alpha = 0.36f),
                                                0.55f to Color.White.copy(alpha = 0.10f),
                                                1.0f to Color.Transparent
                                            )
                                        )
                                    )
                            )

                            // Soft depth dimming on side cards without touching Surface alpha (prevents RenderNode shadow snap!)
                            if (inactiveDimAlpha > 0.005f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = inactiveDimAlpha))
                                )
                            }

                            // Soft atmospheric gradient veil (richer at bottom for legible typography)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            0.0f to Color.Black.copy(alpha = 0.06f),
                                            0.46f to Color.Black.copy(alpha = 0.16f),
                                            0.76f to Color.Black.copy(alpha = 0.62f),
                                            1.0f to Color.Black.copy(alpha = 0.88f)
                                        )
                                    )
                            )

                            // Layer 3: Floating foreground exhibition seal pill (positive foreground parallax)
                            if (item.kicker.isNotBlank()) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.42f),
                                    border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.28f)),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(14.dp)
                                        .graphicsLayer {
                                            translationX = -pageOffset * 44f
                                            alpha = 0.45f + 0.55f * focusFactor
                                        }
                                ) {
                                    Text(
                                        text = item.kicker,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = 0.3.sp
                                        ),
                                        color = Color.White.copy(alpha = 0.95f),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            // Layer 4: Dual-plane floating foreground typography (title floats closer than summary)
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 18.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontWeight = FontWeight.ExtraBold
                                    ),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.graphicsLayer {
                                        translationX = -pageOffset * 60f
                                        translationY = (1f - focusFactor) * 12f
                                        alpha = 0.30f + 0.70f * focusFactor
                                    }
                                )
                                if (item.summary.isNotBlank()) {
                                    Text(
                                        text = item.summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.88f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.graphicsLayer {
                                            translationX = -pageOffset * 34f
                                            translationY = (1f - focusFactor) * 18f
                                            alpha = 0.22f + 0.78f * focusFactor
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Tappable smooth indicator dots
                val reduceMotion = cc.thbwiki.reader.ui.theme.LocalThbReduceMotion.current
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items.forEachIndexed { idx, _ ->
                        val selected = idx == pagerState.currentPage
                        val dotW by animateDpAsState(
                            targetValue = if (selected) 24.dp else 7.dp,
                            animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
                            label = "deckDot"
                        )
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 3.dp)
                                .height(7.dp)
                                .width(safeNonNegativeDp(dotW))
                                .clip(CircleShape)
                                .background(
                                    if (selected) secondary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
                                )
                                .clickable {
                                    scope.launch {
                                        if (reduceMotion) pagerState.scrollToPage(idx)
                                        else pagerState.animateScrollToPage(idx)
                                    }
                                }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Borderless Material 3 Expressive Petal-framed Exhibition Card ("巡礼")
 * styled with tertiary/secondary tonal container.
 */
@Composable
fun PetalShowcaseCard(
    badgeLabel: String,
    title: String,
    subtitle: String,
    imageUrl: String?,
    onClick: () -> Unit,
    onShare: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val petalShape = MaterialShapes.Flower.toShape()
    val cardInteraction = remember { MutableInteractionSource() }
    val cardShape = RoundedCornerShape(32.dp)

    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.52f),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .expressivePressMotion(cardInteraction, pressedScale = 0.978f)
            .clip(cardShape)
            .clickable(
                interactionSource = cardInteraction,
                indication = ripple(),
                onClick = onClick
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(230.dp)
                        .clip(petalShape)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (!imageUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = imageUrl,
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        TouhouSparkleIcon(size = 42.dp, color = MaterialTheme.colorScheme.tertiary)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onShare != null) {
                    IconButton(onClick = onShare) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "分享",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                IconButton(onClick = onClick) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "阅读",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

/**
 * Large Google Arts & Culture style dark/rich tonal stream card (matching 11017.jpg)
 * with organic oval artwork window, high-weight white title, and minimalist footer actions.
 */
@Composable
fun LargeEditorialStreamCard(
    badge: String,
    title: String,
    subtitle: String,
    imageUrl: String?,
    toneIndex: Int,
    onClick: () -> Unit,
    onShare: (() -> Unit)? = null,
    horizontalPadding: androidx.compose.ui.unit.Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    val ovalShape = remember { OrganicOvalShape() }
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary

    // Rich deep museum-grade backdrop tinted by the active theme's primary/secondary/tertiary
    val cardColor = remember(toneIndex, primary, secondary, tertiary) {
        val base = when (toneIndex % 3) {
            0 -> primary
            1 -> secondary
            else -> tertiary
        }
        Color(
            red = base.red * 0.34f + 0.14f,
            green = base.green * 0.34f + 0.14f,
            blue = base.blue * 0.34f + 0.14f,
            alpha = 1f
        )
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(32.dp),
        color = cardColor,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Ambient blurred artwork backdrop so card hue naturally aligns with & subtly reveals the image
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .blur(34.dp)
                        .alpha(0.72f)
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = 0.36f),
                                0.50f to Color.Black.copy(alpha = 0.50f),
                                1.0f to Color.Black.copy(alpha = 0.72f)
                            )
                        )
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Top bar: translucent badge + minimalist geometric mark
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.16f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = badge.ifBlank { "精选" },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                color = Color.White
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Icon(
                        imageVector = Icons.Rounded.GridView,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Organic oval artwork window
                if (!imageUrl.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.38f)
                            .clip(ovalShape)
                            .background(Color.Black.copy(alpha = 0.22f))
                    ) {
                        AsyncImage(
                            model = imageUrl,
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.84f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onShare != null) {
                        IconButton(onClick = onShare) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "分享",
                                tint = Color.White.copy(alpha = 0.90f)
                            )
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    IconButton(onClick = onClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "打开",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}

/**
 * Native Material 3 Expressive statistical chart card for THBWiki `srf-jqplot` data
 * (e.g. 二次同人数据 — half-year trend line chart & top circles horizontal capsule bar chart).
 */
@Composable
fun ExpressiveStatChartCard(
    chart: WikiBlock.StatChart,
    modifier: Modifier = Modifier
) {
    if (chart.points.isEmpty()) return
    val isBar = chart.chartType.equals("bar", ignoreCase = true)
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val outlineVar = MaterialTheme.colorScheme.outlineVariant

    val peakIdx = remember(chart.points) {
        chart.points.indices.maxByOrNull { chart.points[it].value } ?: 0
    }
    var selectedIdx by remember(chart.chartId) { mutableIntStateOf(peakIdx) }
    val activePoint = chart.points.getOrElse(selectedIdx) { chart.points.first() }
    val unitSuffix = if (chart.yAxisLabel.contains("曲")) "曲" else ""

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header: bold chart title + tonal peak/total pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = chart.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (chart.totalValue > 0.0) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = "合计 ${formatChartNum(chart.totalValue)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Interactive readout pill showing currently selected/scrubbed datum
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(primary)
                        )
                        Text(
                            text = activePoint.label,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val shareText = if (isBar && chart.totalValue > 0.0) {
                        val pct = (activePoint.value / chart.totalValue * 100.0)
                        " · ${"%.1f".format(pct)}%"
                    } else ""
                    Text(
                        text = "${formatChartNum(activePoint.value)} $unitSuffix$shareText".trim(),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = primary
                    )
                }
            }

            if (isBar) {
                // Horizontal ranked MD3E capsule bar chart
                val maxV = chart.maxValue.coerceAtLeast(1.0)
                val barColors = listOf(primary, secondary, tertiary)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    chart.points.forEachIndexed { idx, pt ->
                        val isSelected = idx == selectedIdx
                        val fraction = (pt.value / maxV).toFloat().coerceIn(0.06f, 1f)
                        val barColor = barColors[idx % barColors.size]
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.surfaceContainerHigh
                                    else Color.Transparent
                                )
                                .clickable { selectedIdx = idx }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (idx < 3) barColor else MaterialTheme.colorScheme.surfaceContainerHighest,
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "${idx + 1}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (idx < 3) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Text(
                                    text = pt.label,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (isSelected || idx < 3) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = formatChartNum(pt.value),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                                    color = if (isSelected) barColor else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction)
                                        .height(10.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(barColor.copy(alpha = 0.78f), barColor)
                                            )
                                        )
                                )
                            }
                        }
                    }
                }
            } else {
                // Smooth native interactive line + area gradient chart
                val points = chart.points
                val maxV = (chart.maxValue.coerceAtLeast(1.0) * 1.12).coerceAtLeast(10.0)
                val yMid = (maxV / 2.0).roundToInt()
                val yTop = maxV.roundToInt()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Clean Y-axis ticks
                    Column(
                        modifier = Modifier
                            .height(176.dp)
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = "$yTop",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "$yMid",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "0",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .height(176.dp)
                            .pointerInput(points) {
                                detectTapGestures { offset ->
                                    if (points.size > 1 && size.width > 0) {
                                        val frac = (offset.x / size.width).coerceIn(0f, 1f)
                                        selectedIdx = (frac * (points.size - 1)).roundToInt()
                                            .coerceIn(0, points.lastIndex)
                                    }
                                }
                            }
                            .pointerInput(points) {
                                detectHorizontalDragGestures { change, _ ->
                                    change.consume()
                                    if (points.size > 1 && size.width > 0) {
                                        val frac = (change.position.x / size.width).coerceIn(0f, 1f)
                                        selectedIdx = (frac * (points.size - 1)).roundToInt()
                                            .coerceIn(0, points.lastIndex)
                                    }
                                }
                            }
                    ) {
                        val w = size.width
                        val h = size.height
                        val padY = 10.dp.toPx()
                        val plotH = (h - padY * 2f).coerceAtLeast(1f)

                        // Subtle horizontal dashed gridlines
                        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                        listOf(0f, 0.5f, 1f).forEach { frac ->
                            val gy = padY + plotH * frac
                            drawLine(
                                color = outlineVar.copy(alpha = 0.55f),
                                start = Offset(0f, gy),
                                end = Offset(w, gy),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = if (frac < 1f) dash else null
                            )
                        }

                        val coords = points.mapIndexed { idx, pt ->
                            val x = if (points.size == 1) w / 2f else (idx.toFloat() / (points.size - 1)) * w
                            val y = padY + plotH * (1f - (pt.value / maxV).toFloat().coerceIn(0f, 1f))
                            Offset(x, y)
                        }

                        if (coords.size >= 2) {
                            val linePath = Path().apply {
                                moveTo(coords.first().x, coords.first().y)
                                for (i in 0 until coords.lastIndex) {
                                    val p0 = coords[i]
                                    val p1 = coords[i + 1]
                                    val cx = (p0.x + p1.x) / 2f
                                    cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                                }
                            }
                            val fillPath = Path().apply {
                                addPath(linePath)
                                lineTo(coords.last().x, padY + plotH)
                                lineTo(coords.first().x, padY + plotH)
                                close()
                            }
                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(primary.copy(alpha = 0.28f), primary.copy(alpha = 0.02f)),
                                    startY = padY,
                                    endY = padY + plotH
                                )
                            )
                            drawPath(
                                path = linePath,
                                color = primary,
                                style = Stroke(
                                    width = 2.6.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }

                        // Active scrubbed point vertical guide + double-ring marker
                        val sel = coords.getOrNull(selectedIdx)
                        if (sel != null) {
                            drawLine(
                                color = secondary.copy(alpha = 0.55f),
                                start = Offset(sel.x, padY),
                                end = Offset(sel.x, padY + plotH),
                                strokeWidth = 1.5.dp.toPx(),
                                pathEffect = dash
                            )
                            drawCircle(
                                color = secondary.copy(alpha = 0.22f),
                                radius = 10.dp.toPx(),
                                center = sel
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 5.5.dp.toPx(),
                                center = sel
                            )
                            drawCircle(
                                color = secondary,
                                radius = 3.8.dp.toPx(),
                                center = sel
                            )
                        }
                    }
                }

                // Sparse non-overlapping X-axis tick labels
                val tickIndices = remember(points.size) {
                    when {
                        points.size <= 4 -> points.indices.toList()
                        else -> listOf(
                            0,
                            points.lastIndex / 3,
                            (points.lastIndex * 2) / 3,
                            points.lastIndex
                        ).distinct()
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 30.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    tickIndices.forEach { idx ->
                        Text(
                            text = points[idx].label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private fun formatChartNum(v: Double): String =
    if (v % 1.0 == 0.0) v.roundToInt().toString() else "%.1f".format(v)
