package cc.thbwiki.reader.ui.screens.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.HomeBannerSlide
import cc.thbwiki.reader.data.model.HomeDoujinItem
import cc.thbwiki.reader.data.model.HomeNewsItem
import cc.thbwiki.reader.data.model.HomeOfficialUpdate
import cc.thbwiki.reader.data.model.HomeOfficialWork
import cc.thbwiki.reader.data.model.RecentChangeItem
import cc.thbwiki.reader.ui.components.DualOppositeMarquee
import cc.thbwiki.reader.ui.components.ExpressiveSpringCard
import cc.thbwiki.reader.ui.components.TouhouSparkleIcon
import cc.thbwiki.reader.ui.components.WikiConnectedModeGroup
import cc.thbwiki.reader.ui.components.claritySafeHazeBackdrop
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.components.rememberSmoothBottomSheetNestedScroll
import cc.thbwiki.reader.ui.components.safeNonNegativeDp
import cc.thbwiki.reader.ui.components.wikiDirectionalContentTransform
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThbAdaptiveMetrics
import cc.thbwiki.reader.ui.components.RatedImageGate
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

@Immutable
data class ExhibitionWorkCardItem(
    val badge: String,
    val work: HomeOfficialWork
)

/**
 * Compact atmospheric brand + search header trimmed so the MD3E guided navigation grid sits
 * immediately above the fold on the first viewport. Preserves shared-bounds search transition
 * and gracefully disables continuous Ken Burns / halo drift under [LocalThbReduceMotion].
 */
@Composable
fun HomeHeroHeader(
    backdropUrl: String?,
    tipText: String,
    tipTargetPage: String?,
    diceSpinCount: Int,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onRollRandom: () -> Unit,
    onOpenArticle: (String) -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val reduceMotion = LocalThbReduceMotion.current
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer

    val diceRotation by animateFloatAsState(
        targetValue = if (reduceMotion) 0f else diceSpinCount * 360f,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "homeDiceSpin"
    )

    val kenBurnsScale: Float
    val orbDrift: Float
    if (reduceMotion) {
        kenBurnsScale = 1.04f
        orbDrift = 0.5f
    } else {
        val infinite = rememberInfiniteTransition(label = "heroMotion")
        kenBurnsScale = infinite.animateFloat(
            initialValue = 1.05f,
            targetValue = 1.15f,
            animationSpec = infiniteRepeatable(
                animation = tween(18000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "kenBurnsScale"
        ).value
        orbDrift = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(12000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "orbDrift"
        ).value
    }

    val heroHazeState = rememberHazeState()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.94f),
                        secondary.copy(alpha = 0.88f),
                        tertiary.copy(alpha = 0.84f)
                    )
                )
            )
    ) {
        Crossfade(
            targetState = backdropUrl,
            animationSpec = if (reduceMotion) snap() else tween(durationMillis = 620, easing = FastOutSlowInEasing),
            label = "heroBackdropCrossfade",
            modifier = Modifier
                .matchParentSize()
                .hazeSource(state = heroHazeState)
        ) { activeUrl ->
            if (!activeUrl.isNullOrBlank()) {
                val ctx = LocalContext.current
                Box(modifier = Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = ImageRequest.Builder(ctx)
                            .data(activeUrl)
                            .crossfade(if (reduceMotion) 0 else 420)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = kenBurnsScale
                                scaleY = kenBurnsScale
                                translationX = (orbDrift - 0.5f) * 22f
                            }
                            .alpha(0.92f)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.40f),
                                    0.45f to Color.Black.copy(alpha = 0.30f),
                                    1.0f to Color.Black.copy(alpha = 0.56f)
                                )
                            )
                    )
                }
            }
        }

        Canvas(modifier = Modifier.matchParentSize()) {
            val c1 = Offset(size.width * (0.14f + orbDrift * 0.14f), size.height * 0.22f)
            val c2 = Offset(size.width * (0.86f - orbDrift * 0.12f), size.height * 0.84f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.24f), Color.Transparent),
                    center = c1,
                    radius = size.width * 0.62f
                ),
                radius = size.width * 0.62f,
                center = c1
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primaryContainer.copy(alpha = 0.32f), Color.Transparent),
                    center = c2,
                    radius = size.width * 0.56f
                ),
                radius = size.width * 0.56f,
                center = c2
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 10.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Brand Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "设置",
                        tint = Color.White
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TouhouSparkleIcon(size = 15.dp, color = Color.White.copy(alpha = 0.94f))
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = "THBWiki",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.2).sp
                            ),
                            color = Color.White
                        )
                    }
                    Text(
                        text = "东方Project 维基百科",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.86f)
                    )
                }

                IconButton(onClick = onRollRandom) {
                    Icon(
                        imageVector = Icons.Rounded.Casino,
                        contentDescription = "刷新主页随机推荐",
                        tint = Color.White,
                        modifier = Modifier.graphicsLayer { rotationZ = diceRotation }
                    )
                }
            }

            // Frosted Glass Search Pill with preserved sharedBounds transition
            val searchGlassStyle = remember {
                HazeStyle(
                    backgroundColor = Color(0xFF1A1A1E),
                    tint = HazeTint(Color.White.copy(alpha = 0.22f)),
                    blurRadius = 18.dp,
                    noiseFactor = 0.015f
                )
            }
            val searchInteraction = remember { MutableInteractionSource() }
            val sharedSearchMod = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                with(sharedTransitionScope) {
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = "home_search_bar"),
                        animatedVisibilityScope = animatedVisibilityScope,
                        boundsTransform = { _, _ ->
                            spring(dampingRatio = 0.86f, stiffness = 360f)
                        },
                        clipInOverlayDuringTransition = OverlayClip(CircleShape)
                    )
                }
            } else {
                Modifier
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Transparent,
                    border = BorderStroke(
                        width = 1.1.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.68f),
                                primaryContainer.copy(alpha = 0.72f),
                                Color.White.copy(alpha = 0.52f)
                            )
                        )
                    ),
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .expressivePressMotion(searchInteraction, pressedScale = 0.985f)
                        .then(sharedSearchMod)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = searchInteraction,
                            indication = ripple(),
                            onClick = onOpenSearch
                        )
                ) {
                    Box {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clip(CircleShape)
                                .claritySafeHazeBackdrop(
                                    state = heroHazeState,
                                    style = searchGlassStyle,
                                    fallbackScrim = Color(0xFF1A1A1E).copy(alpha = 0.44f)
                                )
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.95f),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "搜索角色、作品、原曲、歌词…",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = Color.White.copy(alpha = 0.92f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Ambient live tip line (tappable when linked to a live hot topic)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .then(
                            if (!tipTargetPage.isNullOrBlank()) {
                                Modifier.clickable { onOpenArticle(tipTargetPage) }
                            } else {
                                Modifier
                            }
                        )
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = tipText,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.90f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!tipTargetPage.isNullOrBlank()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "查看热点词条",
                            tint = Color.White.copy(alpha = 0.80f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Event & Campaign Banner Carousel (`首页/轮播` / `.swiper-slide`) powered by official
 * [HorizontalMultiBrowseCarousel] when multiple slides are active.
 */
@Composable
fun HomeEventBannerSection(
    banners: List<HomeBannerSlide>,
    adaptive: ThbAdaptiveMetrics,
    onBannerClick: (HomeBannerSlide) -> Unit,
    modifier: Modifier = Modifier
) {
    if (banners.isEmpty()) return

    val bannerHeight = if (adaptive.isMediumOrWider) 152.dp else 134.dp
    if (banners.size == 1) {
        val banner = banners.first()
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = adaptive.browseHorizontalPadding),
            contentAlignment = Alignment.Center
        ) {
            ExpressiveSpringCard(
                onClick = { onBannerClick(banner) },
                shape = RoundedCornerShape(24.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                borderColor = Color.Transparent,
                modifier = Modifier
                    .widthIn(max = adaptive.browseMaxWidth)
                    .fillMaxWidth()
                    .height(bannerHeight)
            ) {
                HomeEventBannerContent(banner = banner)
            }
        }
        return
    }

    val bannerKey = remember(banners) { banners.joinToString("|") { it.imageUrl } }
    key(bannerKey) {
        val carouselState = rememberCarouselState { banners.size }
        HorizontalMultiBrowseCarousel(
            state = carouselState,
            preferredItemWidth = if (adaptive.isMediumOrWider) 348.dp else 296.dp,
            itemSpacing = 12.dp,
            contentPadding = PaddingValues(horizontal = adaptive.browseHorizontalPadding),
            modifier = modifier
                .fillMaxWidth()
                .height(bannerHeight)
        ) { index ->
            val banner = banners.getOrNull(index) ?: return@HorizontalMultiBrowseCarousel
            val interactionSource = remember(banner.imageUrl) { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .expressivePressMotion(interactionSource, pressedScale = 0.98f)
                    .maskClip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = ripple(),
                        onClick = { onBannerClick(banner) }
                    )
            ) {
                HomeEventBannerContent(banner = banner)
            }
        }
    }
}

@Composable
private fun HomeEventBannerContent(banner: HomeBannerSlide) {
    val isExternal = banner.targetPage.isNullOrBlank() && !banner.externalUrl.isNullOrBlank()
    Box(modifier = Modifier.fillMaxSize()) {
        AsyncImage(
            model = banner.imageUrl,
            contentDescription = banner.title.ifBlank { "站内活动横幅" },
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        if (banner.title.isNotBlank() || isExternal) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.52f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.74f)
                        )
                    )
            )
        }
        if (isExternal) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.44f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = "外部链接",
                    tint = Color.White,
                    modifier = Modifier
                        .padding(6.dp)
                        .size(14.dp)
                )
            }
        }
        if (banner.title.isNotBlank()) {
            Text(
                text = banner.title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

/**
 * Unified works spotlight section pairing THBWiki's `首页/官方作品` and `首页/二次同人`
 * behind an official connected [WikiConnectedModeGroup] toggle and [HorizontalMultiBrowseCarousel].
 */
@Composable
fun HomeWorksShowcaseSection(
    officialWorks: List<ExhibitionWorkCardItem>,
    doujinReleases: List<HomeDoujinItem>,
    adaptive: ThbAdaptiveMetrics,
    onOpenArticle: (String) -> Unit,
    onOpenExploreTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (officialWorks.isEmpty() && doujinReleases.isEmpty()) return

    val hasBoth = officialWorks.isNotEmpty() && doujinReleases.isNotEmpty()
    var selectedTab by rememberSaveable { mutableIntStateOf(if (officialWorks.isNotEmpty()) 0 else 1) }
    val activeTab = when {
        hasBoth -> selectedTab.coerceIn(0, 1)
        officialWorks.isNotEmpty() -> 0
        else -> 1
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Section header with official connected TonalToggleButton group
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = adaptive.browseMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = adaptive.browseHorizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Surface(
                        shape = MaterialShapes.Cookie6Sided.toShape(),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (activeTab == 0) Icons.Rounded.SportsEsports else Icons.Rounded.Album,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        text = if (hasBoth) "作品聚焦" else if (activeTab == 0) "官方作品" else "二次同人",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                if (hasBoth) {
                    WikiConnectedModeGroup(
                        options = listOf("官方作品", "二次同人"),
                        selectedIndex = activeTab,
                        onSelect = { selectedTab = it },
                        compact = true
                    )
                } else {
                    TextButton(onClick = { onOpenExploreTab(if (activeTab == 0) 1 else 7) }) {
                        Text("全部")
                    }
                }
            }
        }

        val forwardTransform = wikiDirectionalContentTransform(forward = true, slideDistance = 20.dp)
        val backwardTransform = wikiDirectionalContentTransform(forward = false, slideDistance = 20.dp)
        AnimatedContent(
            targetState = activeTab,
            transitionSpec = {
                if (targetState > initialState) forwardTransform else backwardTransform
            },
            label = "homeWorksModeSwitch"
        ) { mode ->
            if (mode == 0) {
                OfficialWorksCarouselBody(
                    items = officialWorks,
                    adaptive = adaptive,
                    onOpenArticle = onOpenArticle,
                    onOpenExploreTab = onOpenExploreTab
                )
            } else {
                DoujinWorksCarouselBody(
                    items = doujinReleases,
                    adaptive = adaptive,
                    onOpenArticle = onOpenArticle,
                    onOpenExploreTab = onOpenExploreTab
                )
            }
        }
    }
}

@Composable
private fun OfficialWorksCarouselBody(
    items: List<ExhibitionWorkCardItem>,
    adaptive: ThbAdaptiveMetrics,
    onOpenArticle: (String) -> Unit,
    onOpenExploreTab: (Int) -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val listKey = remember(items) { items.joinToString("|") { it.work.targetPage } }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        key(listKey) {
            val carouselState = rememberCarouselState { items.size }
            HorizontalMultiBrowseCarousel(
                state = carouselState,
                preferredItemWidth = if (adaptive.isMediumOrWider) 348.dp else 312.dp,
                itemSpacing = 12.dp,
                contentPadding = PaddingValues(horizontal = adaptive.browseHorizontalPadding),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (adaptive.isMediumOrWider) 340.dp else 320.dp)
            ) { index ->
                val entry = items.getOrNull(index) ?: return@HorizontalMultiBrowseCarousel
                val work = entry.work
                val interactionSource = remember(work.targetPage) { MutableInteractionSource() }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .expressivePressMotion(interactionSource, pressedScale = 0.978f)
                        .maskClip(RoundedCornerShape(28.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = ripple(),
                            onClick = { onOpenArticle(work.targetPage) }
                        )
                ) {
                    if (!work.coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = work.coverUrl,
                            contentDescription = work.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        listOf(primary.copy(alpha = 0.78f), tertiary.copy(alpha = 0.72f))
                                    )
                                )
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.10f),
                                    0.44f to Color.Transparent,
                                    0.72f to Color.Black.copy(alpha = 0.62f),
                                    1.0f to Color.Black.copy(alpha = 0.88f)
                                )
                            )
                    )

                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.42f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(14.dp)
                    ) {
                        Text(
                            text = entry.badge,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = work.title,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (work.summary.isNotBlank()) {
                            Text(
                                text = work.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.88f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = adaptive.browseMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = adaptive.browseHorizontalPadding),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { onOpenArticle("官方作品") }) {
                    Text("官方作品总览")
                }
                Spacer(Modifier.width(4.dp))
                FilledTonalButton(
                    onClick = { onOpenExploreTab(1) },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "进入作品图鉴",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DoujinWorksCarouselBody(
    items: List<HomeDoujinItem>,
    adaptive: ThbAdaptiveMetrics,
    onOpenArticle: (String) -> Unit,
    onOpenExploreTab: (Int) -> Unit
) {
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val listKey = remember(items) { items.joinToString("|") { it.targetPage } }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        key(listKey) {
            val carouselState = rememberCarouselState { items.size }
            HorizontalMultiBrowseCarousel(
                state = carouselState,
                preferredItemWidth = if (adaptive.isMediumOrWider) 288.dp else 256.dp,
                itemSpacing = 12.dp,
                contentPadding = PaddingValues(horizontal = adaptive.browseHorizontalPadding),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (adaptive.isMediumOrWider) 286.dp else 264.dp)
            ) { index ->
                val item = items.getOrNull(index) ?: return@HorizontalMultiBrowseCarousel
                val interactionSource = remember(item.targetPage) { MutableInteractionSource() }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .expressivePressMotion(interactionSource, pressedScale = 0.978f)
                        .maskClip(RoundedCornerShape(26.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = ripple(),
                            onClick = { onOpenArticle(item.targetPage) }
                        )
                ) {
                    if (!item.coverUrl.isNullOrBlank()) {
                        RatedImageGate(
                            imageKey = item.coverUrl,
                            rating = item.contentRating,
                            shape = RoundedCornerShape(26.dp),
                            minHeight = 0.dp,
                            compact = true,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            AsyncImage(
                                model = item.coverUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        listOf(secondary.copy(alpha = 0.72f), tertiary.copy(alpha = 0.78f))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = MaterialShapes.Clover4Leaf.toShape(),
                                color = Color.White.copy(alpha = 0.18f),
                                modifier = Modifier.size(64.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Album,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.10f),
                                    0.45f to Color.Transparent,
                                    0.72f to Color.Black.copy(alpha = 0.64f),
                                    1.0f to Color.Black.copy(alpha = 0.90f)
                                )
                            )
                    )

                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.42f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                    ) {
                        Text(
                            text = "二次同人",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.circle.isNotBlank()) {
                            Text(
                                text = item.circle,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.86f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = adaptive.browseMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = adaptive.browseHorizontalPadding),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { onOpenArticle("二次创作") }) {
                    Text("二次创作导航")
                }
                Spacer(Modifier.width(4.dp))
                FilledTonalButton(
                    onClick = { onOpenExploreTab(7) },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "同人专辑图鉴",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

/**
 * Unified activity section pairing THBWiki's `近期热点` counter-scrolling marquee,
 * `最近更新官方词条` ([SegmentedListItem] stack), and a restrained 2-column community strip
 * surfacing 「最近更改」 and 「全站讨论板」 (`讨论:讨论板`) without crowding navigation bars.
 */
@Composable
fun HomeActivitySection(
    hotNews: List<HomeNewsItem>,
    officialUpdates: List<HomeOfficialUpdate>,
    adaptive: ThbAdaptiveMetrics,
    onOpenArticle: (String) -> Unit,
    onShowAllSheet: (initialTab: Int) -> Unit,
    latestRecentChange: RecentChangeItem? = null,
    onOpenRecentChanges: (() -> Unit)? = null,
    onOpenDiscussionBoard: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val hasFeedContent = hotNews.isNotEmpty() || officialUpdates.isNotEmpty()
    val hasCommunityEntries = onOpenRecentChanges != null || onOpenDiscussionBoard != null
    if (!hasFeedContent && !hasCommunityEntries) return

    val hasBoth = hotNews.isNotEmpty() && officialUpdates.isNotEmpty()
    var selectedTab by rememberSaveable { mutableIntStateOf(if (hotNews.isNotEmpty()) 0 else 1) }
    val activeTab = when {
        hasBoth -> selectedTab.coerceIn(0, 1)
        hotNews.isNotEmpty() -> 0
        else -> 1
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = adaptive.browseMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = adaptive.browseHorizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = MaterialShapes.Burst.toShape(),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (activeTab == 0) Icons.AutoMirrored.Rounded.TrendingUp else Icons.Rounded.NewReleases,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Text(
                    text = if (hasBoth || !hasFeedContent) "近期动态" else if (activeTab == 0) "近期热点" else "官方更新",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )

                if (hasBoth) {
                    WikiConnectedModeGroup(
                        options = listOf("热点", "更新"),
                        selectedIndex = activeTab,
                        onSelect = { selectedTab = it },
                        compact = true
                    )
                }

                if (hasFeedContent) {
                    TextButton(
                        onClick = { onShowAllSheet(activeTab) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text("全部")
                    }
                }
            }
        }

        if (hasFeedContent) {
            val forwardTransform = wikiDirectionalContentTransform(forward = true, slideDistance = 18.dp)
            val backwardTransform = wikiDirectionalContentTransform(forward = false, slideDistance = 18.dp)
            AnimatedContent(
                targetState = activeTab,
                transitionSpec = {
                    if (targetState > initialState) forwardTransform else backwardTransform
                },
                label = "homeActivityModeSwitch"
            ) { mode ->
                if (mode == 0) {
                    DualOppositeMarquee(
                        items = hotNews,
                        onItemClick = { item -> item.targetPage?.let(onOpenArticle) }
                    )
                } else {
                    val previewUpdates = remember(officialUpdates) { officialUpdates.take(5) }
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = adaptive.browseMaxWidth)
                                .fillMaxWidth()
                                .padding(horizontal = adaptive.browseHorizontalPadding),
                            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                        ) {
                            previewUpdates.forEachIndexed { index, upd ->
                                OfficialUpdateSegmentedRow(
                                    update = upd,
                                    index = index,
                                    count = previewUpdates.size,
                                    onClick = { onOpenArticle(upd.targetPage) }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (hasCommunityEntries) {
            val recentSubtitle = remember(latestRecentChange) {
                val rc = latestRecentChange
                if (rc != null && rc.title.isNotBlank()) {
                    val delta = when {
                        rc.diffBytes > 0 -> "+${rc.diffBytes}"
                        rc.diffBytes < 0 -> "${rc.diffBytes}"
                        else -> "0"
                    }
                    "最新：${rc.title} ($delta)"
                } else {
                    "全站实时编辑与 Diff"
                }
            }
            val density = LocalDensity.current
            var communityRowHeightPx by remember(density.fontScale, adaptive.isMediumOrWider) { mutableIntStateOf(0) }
            val communityRowMinHeight = with(density) { communityRowHeightPx.toDp() }
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = adaptive.browseMaxWidth)
                        .fillMaxWidth()
                        .padding(horizontal = adaptive.browseHorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (onOpenRecentChanges != null) {
                        CommunityActivityPortalTile(
                            title = "最近更改",
                            subtitle = recentSubtitle,
                            icon = Icons.Rounded.History,
                            badgeShape = MaterialShapes.Cookie6Sided.toShape(),
                            badgeContainer = MaterialTheme.colorScheme.primaryContainer,
                            badgeContent = MaterialTheme.colorScheme.onPrimaryContainer,
                            onClick = onOpenRecentChanges,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = communityRowMinHeight)
                                .onSizeChanged { if (it.height > communityRowHeightPx) communityRowHeightPx = it.height }
                        )
                    }
                    if (onOpenDiscussionBoard != null) {
                        CommunityActivityPortalTile(
                            title = "全站讨论板",
                            subtitle = "站务与百科交流",
                            icon = Icons.Rounded.Forum,
                            badgeShape = MaterialShapes.SoftBurst.toShape(),
                            badgeContainer = MaterialTheme.colorScheme.tertiaryContainer,
                            badgeContent = MaterialTheme.colorScheme.onTertiaryContainer,
                            onClick = onOpenDiscussionBoard,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = communityRowMinHeight)
                                .onSizeChanged { if (it.height > communityRowHeightPx) communityRowHeightPx = it.height }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CommunityActivityPortalTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badgeShape: Shape,
    badgeContainer: Color,
    badgeContent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val cornerRadius by animateDpAsState(
        targetValue = if (pressed && !reduceMotion) 16.dp else 22.dp,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "communityPortalCornerMorph"
    )
    val tileShape = RoundedCornerShape(safeNonNegativeDp(cornerRadius))

    Surface(
        shape = tileShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier
            .heightIn(min = 72.dp)
            .expressivePressMotion(interactionSource, pressedScale = 0.974f)
            .clip(tileShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.Button,
                onClick = onClick
            )
            .semantics { role = Role.Button }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Surface(
                shape = badgeShape,
                color = badgeContainer,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = badgeContent,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun OfficialUpdateSegmentedRow(
    update: HomeOfficialUpdate,
    index: Int,
    count: Int,
    onClick: () -> Unit
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = ListItemDefaults.segmentedColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = update.tag.ifBlank { "更新" }.take(6),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        },
        supportingContent = update.note.takeIf { it.isNotBlank() }?.let { note ->
            {
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        trailingContent = {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        },
        content = {
            Text(
                text = update.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    )
}

/**
 * Clean editorial header marking the start of the lazy-loaded infinite discovery feed.
 */
@Composable
fun HomeDiscoverySectionHeader(
    loadedCount: Int,
    adaptive: ThbAdaptiveMetrics,
    onRollRandom: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = adaptive.browseMaxWidth)
                .fillMaxWidth()
                .padding(horizontal = adaptive.browseHorizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Surface(
                    shape = MaterialShapes.Pill.toShape(),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(width = 28.dp, height = 22.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = "探索幻想乡",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "随机策展词条与同人精选 · 已加载 $loadedCount 篇",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            TextButton(onClick = onRollRandom) {
                Icon(
                    imageVector = Icons.Rounded.Casino,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("换一批")
            }
        }
    }
}

/**
 * ModalBottomSheet displaying full hot news and recent official updates with official
 * [WikiConnectedModeGroup] switching and [SegmentedListItem] rows.
 */
@Composable
fun HomeAllNewsBottomSheet(
    hotNews: List<HomeNewsItem>,
    officialUpdates: List<HomeOfficialUpdate>,
    initialTab: Int,
    onDismiss: () -> Unit,
    onOpenArticle: (String) -> Unit
) {
    val hasBoth = hotNews.isNotEmpty() && officialUpdates.isNotEmpty()
    var activeTab by remember(initialTab, hasBoth) {
        mutableIntStateOf(
            when {
                hasBoth -> initialTab.coerceIn(0, 1)
                hotNews.isNotEmpty() -> 0
                else -> 1
            }
        )
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (activeTab == 0) "全部热点（${hotNews.size}）" else "官方词条更新（${officialUpdates.size}）",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (hasBoth) {
                    WikiConnectedModeGroup(
                        options = listOf("热点", "更新"),
                        selectedIndex = activeTab,
                        onSelect = { activeTab = it },
                        compact = true
                    )
                }
            }

            val forwardTransform = wikiDirectionalContentTransform(forward = true, slideDistance = 16.dp)
            val backwardTransform = wikiDirectionalContentTransform(forward = false, slideDistance = 16.dp)
            AnimatedContent(
                targetState = activeTab,
                transitionSpec = {
                    if (targetState > initialState) forwardTransform else backwardTransform
                },
                label = "homeNewsSheetSwitch"
            ) { tab ->
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(400.dp)
                        .nestedScroll(rememberSmoothBottomSheetNestedScroll()),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    if (tab == 0) {
                        itemsIndexed(hotNews, key = { idx, item -> "news_${idx}_${item.text}" }) { idx, item ->
                            SegmentedListItem(
                                onClick = {
                                    onDismiss()
                                    item.targetPage?.let(onOpenArticle)
                                },
                                enabled = !item.targetPage.isNullOrBlank(),
                                shapes = ListItemDefaults.segmentedShapes(index = idx, count = hotNews.size),
                                colors = ListItemDefaults.segmentedColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                ),
                                leadingContent = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.TrendingUp,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                trailingContent = if (!item.targetPage.isNullOrBlank()) {
                                    {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else null,
                                content = {
                                    Text(
                                        text = item.text,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            )
                        }
                    } else {
                        itemsIndexed(officialUpdates, key = { idx, item -> "upd_${idx}_${item.targetPage}" }) { idx, upd ->
                            OfficialUpdateSegmentedRow(
                                update = upd,
                                index = idx,
                                count = officialUpdates.size,
                                onClick = {
                                    onDismiss()
                                    onOpenArticle(upd.targetPage)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
