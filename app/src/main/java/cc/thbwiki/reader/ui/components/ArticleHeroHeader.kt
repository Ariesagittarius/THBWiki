package cc.thbwiki.reader.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Festival
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TonalToggleButton
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiNamespace
import cc.thbwiki.reader.data.model.WikiNamespaceMapper
import cc.thbwiki.reader.data.model.WikiTalkPair
import cc.thbwiki.reader.data.repository.LoadedArticle
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class HeroCategoryKind {
    MUSIC_ALBUM,
    MUSIC_TRACK,
    CHARACTER,
    GAME_WORK,
    CIRCLE_EVENT,
    PUBLICATION,
    CATEGORY_INDEX,
    MEDIA_FILE,
    GENERAL_LORE
}

@Immutable
private data class HeroCategorySpec(
    val kind: HeroCategoryKind,
    val label: String,
    val icon: ImageVector,
    val useArchWatermark: Boolean
)

@Immutable
private data class HeroTitleModel(
    val parentTarget: String?,
    val parentLabel: String?,
    val mainTitle: String
)

private data class HeroActionItem(
    val id: String,
    val label: String,
    val contentDesc: String,
    val icon: ImageVector,
    val isToggle: Boolean = false,
    val checked: Boolean = false,
    val onClick: () -> Unit
)

/**
 * Pure-native Material 3 Expressive (MD3E) editorial article hero header.
 *
 * Mirrors the project's `UserProfileScreen` geometry & tonal hierarchy:
 * - Dual-form adaptive layout:
 *   1. With artwork: cover-tinted tonal atmosphere wash, parallax-converging framed cover window,
 *      and a restrained micro-breathing `MaterialShapes` category medallion.
 *   2. Without artwork: oversized low-opacity `MaterialShapes.SoftBurst`/`Arch` geometric watermark,
 *      concentric orbital arcs, and prominent organic category medallion.
 * - Automatic subpage path decomposition (`东方刚欲异闻/Music` -> `< 东方刚欲异闻` pill + bold `Music`),
 *   removing duplicate trailing subtitle lines.
 * - Official MD3E connected `ButtonGroup` + `TonalToggleButton` action bar with spring width
 *   expansion (`fastSpatialSpec`) and saturated `primaryContainer` favorite state morphing.
 * - Staggered spring entrance & smooth scroll parallax convergence, honoring `LocalThbReduceMotion`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArticleHeroHeader(
    data: LoadedArticle,
    isFavorite: Boolean,
    heroSeedColor: Color?,
    animateEntrance: Boolean,
    scrollProgressProvider: () -> Float,
    onParentClick: (String) -> Unit,
    onToggleFavorite: () -> Unit,
    isWatched: Boolean = false,
    isWatchUpdating: Boolean = false,
    onToggleWatch: (() -> Unit)? = null,
    onShareClick: () -> Unit,
    onEditClick: (() -> Unit)? = null,
    onPropertiesClick: (() -> Unit)? = null,
    talkPair: WikiTalkPair? = null,
    isSiteDiscussionBoard: Boolean = false,
    isHistoricalSnapshot: Boolean = false,
    onSwitchTalkPeer: ((String) -> Unit)? = null,
    onHistoryClick: (() -> Unit)? = null,
    onDownloadFile: (String, String) -> Unit,
    onImageClick: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier
) {
    val summary = data.summary
    val reduceMotion = LocalThbReduceMotion.current
    val isDark = LocalThbDarkTheme.current
    val motionScheme = MaterialTheme.motionScheme

    val isFilePage = data.namespace == WikiNamespace.FILE ||
        summary.title.startsWith("文件:") ||
        summary.title.startsWith("File:", ignoreCase = true)
    val fileDownloadUrl = if (isFilePage) {
        summary.originalImageUrl ?: summary.thumbnailUrl
    } else null
    val isAudio = isHeroAudioFilePath(summary.title) || isHeroAudioFilePath(fileDownloadUrl)
    val showArtwork = !summary.thumbnailUrl.isNullOrBlank() &&
        !isAudio &&
        !isHeroAudioFilePath(summary.thumbnailUrl)
    val isArtworkMasked = showArtwork && shouldMaskRatedImage(
        imageKey = summary.thumbnailUrl.orEmpty(),
        rating = summary.thumbnailContentRating
    )
    val showUnmaskedArtworkWash = showArtwork && !isArtworkMasked
    val cleanFileName = remember(summary.title) {
        summary.title.removePrefix("文件:").removePrefix("File:").trim()
    }

    val titleModel = remember(summary.title, summary.displayTitle, data.namespace, summary.namespace, isSiteDiscussionBoard) {
        resolveHeroTitleModel(
            rawTitle = summary.title,
            displayTitle = summary.displayTitle,
            namespace = data.namespace,
            namespaceId = summary.namespace,
            isSiteDiscussionBoard = isSiteDiscussionBoard
        )
    }
    val categorySpec = remember(data.namespace, summary.title, summary.displayTitle, summary.categories, data.smwProperties, isAudio) {
        classifyArticleCategory(data, isAudio)
    }

    val shortTagBadge = remember(summary.description, titleModel.mainTitle, categorySpec.label) {
        val desc = summary.description.trim()
        val isShortTag = desc.isNotBlank() &&
            desc.length <= 14 &&
            !desc.any { it in "。！？，.!?,;；|" } &&
            !desc.equals(titleModel.mainTitle, ignoreCase = true) &&
            !desc.equals(categorySpec.label, ignoreCase = true) &&
            !desc.equals(summary.title, ignoreCase = true)
        if (isShortTag) desc else null
    }

    val badgeShape = categoryShapeFor(categorySpec.kind)
    val haloShape = MaterialShapes.SoftBurst.toShape()
    val watermarkShape = if (categorySpec.useArchWatermark) {
        MaterialShapes.Arch.toShape()
    } else {
        MaterialShapes.SoftBurst.toShape()
    }
    val (badgeContainer, badgeContent) = categoryColorsFor(categorySpec.kind)

    // Harmonized cover tint blended softly with M3 semantic surface roles (safe across dark/light/Dynamic Color)
    val basePrimaryContainer = MaterialTheme.colorScheme.primaryContainer
    val baseSurfaceContainerLow = MaterialTheme.colorScheme.surfaceContainerLow
    val rawAtmosphereColor = remember(heroSeedColor, showArtwork, isDark, basePrimaryContainer) {
        if (showArtwork && heroSeedColor != null) {
            lerp(
                start = basePrimaryContainer,
                stop = heroSeedColor,
                fraction = if (isDark) 0.42f else 0.32f
            )
        } else {
            basePrimaryContainer
        }
    }
    val animatedAtmosphere by animateColorAsState(
        targetValue = rawAtmosphereColor,
        animationSpec = if (reduceMotion) snap() else motionScheme.defaultEffectsSpec(),
        label = "articleHeroAtmosphere"
    )
    val heroStageBaseColor = remember(heroSeedColor, showArtwork, isDark, baseSurfaceContainerLow) {
        if (showArtwork && heroSeedColor != null) {
            lerp(baseSurfaceContainerLow, heroSeedColor, if (isDark) 0.11f else 0.065f)
        } else {
            baseSurfaceContainerLow
        }
    }
    val animatedStageBase by animateColorAsState(
        targetValue = heroStageBaseColor,
        animationSpec = if (reduceMotion) snap() else motionScheme.defaultEffectsSpec(),
        label = "articleHeroStageBase"
    )

    // Staggered MD3E spring entrance (instant when cached or under LocalThbReduceMotion)
    val shouldRunEntrance = animateEntrance && !reduceMotion
    val stageReveal = remember(summary.title) { Animatable(if (shouldRunEntrance) 0f else 1f) }
    val titleReveal = remember(summary.title) { Animatable(if (shouldRunEntrance) 0f else 1f) }
    val actionsReveal = remember(summary.title) { Animatable(if (shouldRunEntrance) 0f else 1f) }

    LaunchedEffect(summary.title, shouldRunEntrance) {
        if (!shouldRunEntrance) {
            stageReveal.snapTo(1f)
            titleReveal.snapTo(1f)
            actionsReveal.snapTo(1f)
            return@LaunchedEffect
        }
        val spatialSpec = motionScheme.defaultSpatialSpec<Float>()
        val fastSpatial = motionScheme.fastSpatialSpec<Float>()
        launch {
            stageReveal.animateTo(1f, animationSpec = spatialSpec)
        }
        launch {
            delay(50)
            titleReveal.animateTo(1f, animationSpec = spatialSpec)
        }
        launch {
            delay(100)
            actionsReveal.animateTo(1f, animationSpec = fastSpatial)
        }
    }

    // Ultra-restrained micro-breathing for the category badge (frozen under LocalThbReduceMotion)
    val badgeBreathScale: Float
    val badgeHaloRotation: Float
    if (reduceMotion) {
        badgeBreathScale = 1f
        badgeHaloRotation = 0f
    } else {
        val infinite = rememberInfiniteTransition(label = "articleHeroCategoryBreath")
        badgeBreathScale = infinite.animateFloat(
            initialValue = 0.978f,
            targetValue = 1.024f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "articleHeroBadgeScale"
        ).value
        badgeHaloRotation = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 56_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "articleHeroHaloDrift"
        ).value
    }

    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val tertiaryContainer = MaterialTheme.colorScheme.tertiaryContainer
    val bg = MaterialTheme.colorScheme.background
    val artworkInteraction = remember { MutableInteractionSource() }
    val parentPillInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to animatedAtmosphere.copy(alpha = if (isDark) 0.44f else 0.56f),
                    0.56f to tertiaryContainer.copy(alpha = if (isDark) 0.14f else 0.22f),
                    1.0f to bg
                )
            )
    ) {
        // Soft edge-to-edge ambient artwork wash behind the stage (downsampled to prevent RenderEffect OOM)
        val ambientContext = LocalContext.current
        val ambientWashRequest = remember(ambientContext, summary.thumbnailUrl) {
            ImageRequest.Builder(ambientContext)
                .data(summary.thumbnailUrl)
                .size(128, 128)
                .crossfade(false)
                .build()
        }
        if (showUnmaskedArtworkWash) {
            AsyncImage(
                model = ambientWashRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .blur(48.dp)
                    .alpha(if (isDark) 0.14f else 0.09f)
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.62f to bg.copy(alpha = if (isDark) 0.72f else 0.68f),
                            1.0f to bg
                        )
                    )
            )
        }

        // Borderless Editorial Monograph Hero Stage (aligned with UserProfileHeroAtelier)
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = animatedStageBase,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 56.dp, bottom = 8.dp)
                .graphicsLayer {
                    val p = stageReveal.value.coerceIn(0f, 1.05f)
                    alpha = p.coerceIn(0f, 1f)
                    translationY = (1f - p) * 26.dp.toPx()
                    val s = 0.972f + 0.028f * p
                    scaleX = s
                    scaleY = s
                }
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (showUnmaskedArtworkWash) {
                    // Subtle blurred inner cover wash for unified chromatic depth
                    AsyncImage(
                        model = ambientWashRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .matchParentSize()
                            .blur(56.dp)
                            .alpha(if (isDark) 0.18f else 0.11f)
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to animatedStageBase.copy(alpha = if (isDark) 0.68f else 0.74f),
                                    0.58f to animatedStageBase.copy(alpha = if (isDark) 0.88f else 0.90f),
                                    1.0f to animatedStageBase.copy(alpha = 0.97f)
                                )
                            )
                    )
                } else {
                    // No-artwork form: quiet concentric orbital geometry + oversized MaterialShapes watermark
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val orbitCenter = Offset(size.width * 0.90f, size.height * 0.16f)
                        val arcPrimary = primary.copy(alpha = if (isDark) 0.12f else 0.08f)
                        val arcTertiary = tertiary.copy(alpha = if (isDark) 0.09f else 0.065f)
                        listOf(52.dp.toPx(), 90.dp.toPx(), 132.dp.toPx()).forEachIndexed { idx, radius ->
                            drawCircle(
                                color = if (idx == 1) arcTertiary else arcPrimary,
                                radius = radius,
                                center = orbitCenter,
                                style = Stroke(width = 1.15.dp.toPx())
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 34.dp, y = (-26).dp)
                            .size(168.dp)
                            .graphicsLayer {
                                val scrollP = if (reduceMotion) 0f else scrollProgressProvider().coerceIn(0f, 1f)
                                translationY = scrollP * 18.dp.toPx()
                                rotationZ = if (reduceMotion) 0f else scrollP * 9f
                                val s = 1f - 0.06f * scrollP
                                scaleX = s
                                scaleY = s
                            }
                            .clip(watermarkShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        badgeContainer.copy(alpha = if (isDark) 0.34f else 0.42f),
                                        primary.copy(alpha = if (isDark) 0.09f else 0.06f)
                                    )
                                )
                            )
                            .alpha(if (isDark) 0.42f else 0.38f)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Form A: Parallax-converging artwork container + corner MaterialShapes category medallion
                    if (showArtwork && !summary.thumbnailUrl.isNullOrBlank()) {
                        val fullUrl = summary.originalImageUrl ?: summary.thumbnailUrl
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(206.dp)
                                .graphicsLayer {
                                    val scrollP = if (reduceMotion) 0f else scrollProgressProvider().coerceIn(0f, 1f)
                                    val scale = (1f - 0.048f * scrollP).coerceIn(0.94f, 1f)
                                    scaleX = scale
                                    scaleY = scale
                                    alpha = (1f - 0.14f * scrollP).coerceIn(0.84f, 1f)
                                }
                        ) {
                            RatedImageGate(
                                imageKey = summary.thumbnailUrl,
                                rating = summary.thumbnailContentRating,
                                shape = RoundedCornerShape(24.dp),
                                minHeight = 206.dp,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(24.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .expressivePressMotion(artworkInteraction, pressedScale = 0.975f)
                                        .clip(RoundedCornerShape(24.dp))
                                        .clickable(
                                            interactionSource = artworkInteraction,
                                            indication = ripple(bounded = true),
                                            role = Role.Button,
                                            onClickLabel = "查看大图封面",
                                            onClick = {
                                                onImageClick(
                                                    GalleryImage(
                                                        thumbnailUrl = summary.thumbnailUrl,
                                                        fullUrl = fullUrl,
                                                        caption = titleModel.mainTitle,
                                                        contentRating = summary.thumbnailContentRating
                                                    )
                                                )
                                            }
                                        )
                                        .semantics {
                                            contentDescription = "${titleModel.mainTitle} 的词条封面，点按查看大图"
                                        }
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        AsyncImage(
                                            model = summary.thumbnailUrl,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    val scrollP = if (reduceMotion) 0f else scrollProgressProvider().coerceIn(0f, 1f)
                                                    translationY = scrollP * 24.dp.toPx()
                                                    val imgScale = 1.04f - 0.04f * scrollP
                                                    scaleX = imgScale
                                                    scaleY = imgScale
                                                }
                                        )
                                        // Gentle bottom corner scrim to guarantee corner badge separation on bright art
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(72.dp)
                                                .align(Alignment.BottomCenter)
                                                .background(
                                                    Brush.verticalGradient(
                                                        0.0f to Color.Transparent,
                                                        1.0f to Color.Black.copy(alpha = 0.24f)
                                                    )
                                                )
                                        )
                                    }
                                }
                            }

                            // Corner organic MaterialShapes category medallion with subtle breathing halo
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(10.dp)
                                    .size(48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            rotationZ = badgeHaloRotation
                                            scaleX = badgeBreathScale
                                            scaleY = badgeBreathScale
                                        }
                                        .clip(haloShape)
                                        .background(badgeContainer.copy(alpha = 0.62f))
                                )
                                Surface(
                                    shape = badgeShape,
                                    color = badgeContainer,
                                    border = BorderStroke(2.dp, animatedStageBase),
                                    modifier = Modifier
                                        .size(38.dp)
                                        .graphicsLayer {
                                            scaleX = badgeBreathScale
                                            scaleY = badgeBreathScale
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = categorySpec.icon,
                                            contentDescription = categorySpec.label,
                                            tint = badgeContent,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Editorial Metadata + De-duplicated Subpage Breadcrumb + Bold Title
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val p = titleReveal.value.coerceIn(0f, 1.05f)
                                alpha = p.coerceIn(0f, 1f)
                                translationY = (1f - p) * 18.dp.toPx()
                            },
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!showArtwork) {
                            // No-artwork form pairs a crisp organic category medallion beside the top metadata
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier.size(58.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                rotationZ = badgeHaloRotation
                                                scaleX = badgeBreathScale
                                                scaleY = badgeBreathScale
                                            }
                                            .clip(haloShape)
                                            .background(badgeContainer.copy(alpha = 0.54f))
                                    )
                                    Surface(
                                        shape = badgeShape,
                                        color = badgeContainer,
                                        modifier = Modifier
                                            .size(46.dp)
                                            .graphicsLayer {
                                                scaleX = badgeBreathScale
                                                scaleY = badgeBreathScale
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = categorySpec.icon,
                                                contentDescription = categorySpec.label,
                                                tint = badgeContent,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    HeroMetaPillRow(
                                        parentTarget = titleModel.parentTarget,
                                        parentLabel = titleModel.parentLabel,
                                        namespaceId = summary.namespace,
                                        categorySpec = categorySpec,
                                        badgeShape = badgeShape,
                                        badgeContainer = badgeContainer,
                                        badgeContent = badgeContent,
                                        shortTagBadge = shortTagBadge,
                                        parentPillInteraction = parentPillInteraction,
                                        onParentClick = onParentClick
                                    )
                                    Text(
                                        text = titleModel.mainTitle,
                                        style = MaterialTheme.typography.headlineMedium.copy(
                                            fontWeight = FontWeight.Black,
                                            lineHeight = 33.sp,
                                            letterSpacing = (-0.35).sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        } else {
                            HeroMetaPillRow(
                                parentTarget = titleModel.parentTarget,
                                parentLabel = titleModel.parentLabel,
                                namespaceId = summary.namespace,
                                categorySpec = categorySpec,
                                badgeShape = badgeShape,
                                badgeContainer = badgeContainer,
                                badgeContent = badgeContent,
                                shortTagBadge = shortTagBadge,
                                parentPillInteraction = parentPillInteraction,
                                onParentClick = onParentClick
                            )

                            Text(
                                text = titleModel.mainTitle,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontWeight = FontWeight.Black,
                                    lineHeight = 34.sp,
                                    letterSpacing = (-0.35).sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (!summary.redirectedFrom.isNullOrBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                TouhouSparkleIcon(
                                    size = 11.dp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                )
                                Text(
                                    text = "重定向自 ${summary.redirectedFrom}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Editorial Wiki Context Bar (Subject <-> Talk segmented toggle + compact History pill)
                    // & Official MD3E Connected ButtonGroup Action Bar (Favorite / Share / Edit / Properties)
                    val showTalkSwitch = talkPair != null &&
                        onSwitchTalkPeer != null &&
                        !isSiteDiscussionBoard
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val p = actionsReveal.value.coerceIn(0f, 1.05f)
                                alpha = p.coerceIn(0f, 1f)
                                translationY = (1f - p) * 14.dp.toPx()
                            },
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (showTalkSwitch || onHistoryClick != null) {
                            ArticleHeroContextBar(
                                talkPair = if (showTalkSwitch) talkPair else null,
                                isHistoricalSnapshot = isHistoricalSnapshot,
                                onSwitchTalkPeer = onSwitchTalkPeer,
                                onHistoryClick = onHistoryClick
                            )
                        }

                        ArticleHeroActionButtonGroup(
                            isFavorite = isFavorite,
                            onToggleFavorite = onToggleFavorite,
                            isWatched = isWatched,
                            isWatchUpdating = isWatchUpdating,
                            onToggleWatch = if (isHistoricalSnapshot || data.isEmptyTalkPage) null else onToggleWatch,
                            onShareClick = onShareClick,
                            onEditClick = if (isHistoricalSnapshot || data.isEmptyTalkPage) null else onEditClick,
                            onPropertiesClick = if (data.isEmptyTalkPage || isSiteDiscussionBoard) null else onPropertiesClick
                        )

                        // Dedicated primary action button for File: pages
                        if (!fileDownloadUrl.isNullOrBlank()) {
                            Button(
                                onClick = { onDownloadFile(fileDownloadUrl, cleanFileName) },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = "下载文件",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }

                        // Inline native audio player for audio File: pages
                        if (isAudio && !fileDownloadUrl.isNullOrBlank()) {
                            InlineAudioPlayerBar(
                                track = WikiBlock.AudioTrack(
                                    title = cleanFileName,
                                    subtitle = "",
                                    fileName = cleanFileName,
                                    audioUrl = fileDownloadUrl
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroMetaPillRow(
    parentTarget: String?,
    parentLabel: String?,
    namespaceId: Int,
    categorySpec: HeroCategorySpec,
    badgeShape: Shape,
    badgeContainer: Color,
    badgeContent: Color,
    shortTagBadge: String?,
    parentPillInteraction: MutableInteractionSource,
    onParentClick: (String) -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        // Compact Tonal Subpage Parent Breadcrumb Pill (`< 东方刚欲异闻`)
        if (!parentTarget.isNullOrBlank() && !parentLabel.isNullOrBlank()) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                modifier = Modifier
                    .expressivePressMotion(parentPillInteraction, pressedScale = 0.95f)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = parentPillInteraction,
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClickLabel = "返回上级词条 $parentLabel",
                        onClick = { onParentClick(parentTarget) }
                    )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(start = 6.dp, end = 11.dp, top = 5.dp, bottom = 5.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = parentLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (namespaceId != 0) {
            NamespacePill(namespaceId)
        }

        // Category badge seal
        Surface(
            shape = CircleShape,
            color = badgeContainer.copy(alpha = 0.86f)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(start = 5.dp, end = 10.dp, top = 4.dp, bottom = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(badgeShape)
                        .background(badgeContent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = categorySpec.icon,
                        contentDescription = null,
                        tint = badgeContent,
                        modifier = Modifier.size(11.dp)
                    )
                }
                Text(
                    text = categorySpec.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = badgeContent,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        if (!shortTagBadge.isNullOrBlank()) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Text(
                    text = shortTagBadge,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

/**
 * Clean, single-row wiki context switcher separating MediaWiki namespace navigation
 * (`词条 / 分类 / 模板` <-> `讨论` connected toggle) from the trailing compact `历史` pill,
 * keeping the primary 4-button action bar spacious and uncrowded.
 */
@Composable
private fun ArticleHeroContextBar(
    talkPair: WikiTalkPair?,
    isHistoricalSnapshot: Boolean,
    onSwitchTalkPeer: ((String) -> Unit)?,
    onHistoryClick: (() -> Unit)?
) {
    val leadingShapes = ButtonGroupDefaults.connectedLeadingButtonShapes()
    val trailingShapes = ButtonGroupDefaults.connectedTrailingButtonShapes()
    val switchColors = ToggleButtonDefaults.tonalToggleButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (talkPair != null && onSwitchTalkPeer != null) {
            val subjectShortLabel = remember(talkPair.subjectLabel) {
                if (talkPair.subjectLabel.length <= 4) talkPair.subjectLabel else "页面"
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TonalToggleButton(
                    checked = !talkPair.isCurrentlyTalk,
                    onCheckedChange = {
                        if (talkPair.isCurrentlyTalk) {
                            onSwitchTalkPeer(talkPair.subjectTitle)
                        }
                    },
                    shapes = leadingShapes,
                    colors = switchColors,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .semantics {
                            role = Role.RadioButton
                            contentDescription = "查看$subjectShortLabel"
                        }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = subjectShortLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (!talkPair.isCurrentlyTalk) FontWeight.Bold else FontWeight.Medium
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                }

                TonalToggleButton(
                    checked = talkPair.isCurrentlyTalk,
                    onCheckedChange = {
                        if (!talkPair.isCurrentlyTalk) {
                            onSwitchTalkPeer(talkPair.talkTitle)
                        }
                    },
                    shapes = trailingShapes,
                    colors = switchColors,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .semantics {
                            role = Role.RadioButton
                            contentDescription = "查看讨论页"
                        }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Forum,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "讨论",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (talkPair.isCurrentlyTalk) FontWeight.Bold else FontWeight.Medium
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        } else {
            Spacer(Modifier.width(1.dp))
        }

        if (onHistoryClick != null) {
            val historyInteraction = remember { MutableInteractionSource() }
            val container = if (isHistoricalSnapshot) {
                MaterialTheme.colorScheme.tertiaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            }
            val content = if (isHistoricalSnapshot) {
                MaterialTheme.colorScheme.onTertiaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            }
            Surface(
                shape = CircleShape,
                color = container,
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .clip(CircleShape)
                    .expressivePressMotion(historyInteraction, pressedScale = 0.96f)
                    .clickable(
                        interactionSource = historyInteraction,
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClickLabel = "查看词条编辑历史",
                        onClick = onHistoryClick
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = content,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isHistoricalSnapshot) "切换版本" else "历史",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = content,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * Official MD3E Connected `ButtonGroup` + `TonalToggleButton` action bar replacing the legacy
 * row of isolated outlined ellipses. Pressing any item triggers connected neighbor width spring
 * deformation (`fastSpatialSpec`), and the Favorite state morphs into a saturated `primaryContainer`
 * pill in real time.
 */
@Composable
private fun ArticleHeroActionButtonGroup(
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    isWatched: Boolean,
    isWatchUpdating: Boolean,
    onToggleWatch: (() -> Unit)?,
    onShareClick: () -> Unit,
    onEditClick: (() -> Unit)?,
    onPropertiesClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val actions = buildList {
        add(
            HeroActionItem(
                id = "favorite",
                label = if (isFavorite) "已收藏" else "收藏",
                contentDesc = if (isFavorite) "取消收藏词条" else "收藏词条",
                icon = if (isFavorite) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                isToggle = true,
                checked = isFavorite,
                onClick = onToggleFavorite
            )
        )
        if (onToggleWatch != null) {
            add(
                HeroActionItem(
                    id = "watch",
                    label = when {
                        isWatchUpdating -> "同步中"
                        isWatched -> "已监视"
                        else -> "监视"
                    },
                    contentDesc = if (isWatched) "取消监视词条" else "监视词条",
                    icon = if (isWatched) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    isToggle = true,
                    checked = isWatched,
                    onClick = { if (!isWatchUpdating) onToggleWatch() }
                )
            )
        }
        add(
            HeroActionItem(
                id = "share",
                label = "分享",
                contentDesc = "分享词条",
                icon = Icons.Rounded.Share,
                onClick = onShareClick
            )
        )
        if (onEditClick != null) {
            add(
                HeroActionItem(
                    id = "edit",
                    label = "编辑",
                    contentDesc = "编辑词条",
                    icon = Icons.Rounded.EditNote,
                    onClick = onEditClick
                )
            )
        }
        if (onPropertiesClick != null) {
            add(
                HeroActionItem(
                    id = "properties",
                    label = "属性",
                    contentDesc = "词条属性",
                    icon = Icons.Rounded.Tune,
                    onClick = onPropertiesClick
                )
            )
        }
    }

    val interactions = remember(actions.size) { List(actions.size) { MutableInteractionSource() } }

    // Hoist @Composable MD3E connected shapes & color sets outside ButtonGroupScope DSL builder
    val singleShapes = ToggleButtonDefaults.shapes()
    val leadingShapes = ButtonGroupDefaults.connectedLeadingButtonShapes()
    val middleShapes = ButtonGroupDefaults.connectedMiddleButtonShapes()
    val trailingShapes = ButtonGroupDefaults.connectedTrailingButtonShapes()

    val favoriteColors = ToggleButtonDefaults.tonalToggleButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
    )
    val actionColors = ToggleButtonDefaults.tonalToggleButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer
    )
    val fastSpatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val fastEffects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    ButtonGroup(
        overflowIndicator = { menuState ->
            ButtonGroupDefaults.OverflowIndicator(menuState = menuState)
        },
        modifier = modifier.fillMaxWidth(),
        expandedRatio = if (reduceMotion) 0f else ButtonGroupDefaults.ExpandedRatio,
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically
    ) {
        actions.forEachIndexed { idx, action ->
            val shapes = when {
                actions.size == 1 -> singleShapes
                idx == 0 -> leadingShapes
                idx == actions.lastIndex -> trailingShapes
                else -> middleShapes
            }
            val interactionSource = interactions[idx]
            customItem(
                buttonGroupContent = {
                    TonalToggleButton(
                        checked = action.checked,
                        onCheckedChange = { action.onClick() },
                        shapes = shapes,
                        interactionSource = interactionSource,
                        colors = if (action.isToggle) favoriteColors else actionColors,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .then(if (reduceMotion) Modifier else Modifier.animateWidth(interactionSource))
                            .semantics {
                                contentDescription = action.contentDesc
                                if (!action.isToggle) {
                                    role = Role.Button
                                }
                            }
                    ) {
                        if (action.isToggle) {
                            AnimatedContent(
                                targetState = Triple(action.checked, action.icon, action.label),
                                transitionSpec = {
                                    if (reduceMotion) {
                                        fadeIn(snap()) togetherWith fadeOut(snap())
                                    } else {
                                        (fadeIn(fastEffects) + scaleIn(fastSpatial, initialScale = 0.78f))
                                            .togetherWith(fadeOut(fastEffects) + scaleOut(fastSpatial, targetScale = 0.78f))
                                    }
                                },
                                label = "heroToggleContent_${action.id}"
                            ) { (checkedState, iconVec, labelText) ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = iconVec,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Text(
                                        text = labelText,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 12.sp,
                                            fontWeight = if (checkedState) FontWeight.Bold else FontWeight.SemiBold
                                        ),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        } else {
                            Icon(
                                imageVector = action.icon,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = action.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                menuContent = { menuState ->
                    DropdownMenuItem(
                        text = { Text(action.label) },
                        leadingIcon = { Icon(action.icon, contentDescription = null) },
                        onClick = {
                            menuState.dismiss()
                            action.onClick()
                        }
                    )
                }
            )
        }
    }
}

@Composable
private fun categoryShapeFor(kind: HeroCategoryKind): Shape = when (kind) {
    HeroCategoryKind.MUSIC_ALBUM -> MaterialShapes.Cookie9Sided.toShape()
    HeroCategoryKind.MUSIC_TRACK -> MaterialShapes.Sunny.toShape()
    HeroCategoryKind.CHARACTER -> MaterialShapes.Flower.toShape()
    HeroCategoryKind.GAME_WORK -> MaterialShapes.Clover4Leaf.toShape()
    HeroCategoryKind.CIRCLE_EVENT -> MaterialShapes.Gem.toShape()
    HeroCategoryKind.PUBLICATION -> MaterialShapes.Arch.toShape()
    HeroCategoryKind.CATEGORY_INDEX -> MaterialShapes.Cookie6Sided.toShape()
    HeroCategoryKind.MEDIA_FILE -> MaterialShapes.Cookie9Sided.toShape()
    HeroCategoryKind.GENERAL_LORE -> MaterialShapes.SoftBurst.toShape()
}

@Composable
private fun categoryColorsFor(kind: HeroCategoryKind): Pair<Color, Color> = when (kind) {
    HeroCategoryKind.MUSIC_ALBUM,
    HeroCategoryKind.MUSIC_TRACK,
    HeroCategoryKind.CIRCLE_EVENT -> MaterialTheme.colorScheme.secondaryContainer to
        MaterialTheme.colorScheme.onSecondaryContainer

    HeroCategoryKind.GAME_WORK,
    HeroCategoryKind.PUBLICATION -> MaterialTheme.colorScheme.tertiaryContainer to
        MaterialTheme.colorScheme.onTertiaryContainer

    HeroCategoryKind.CHARACTER,
    HeroCategoryKind.CATEGORY_INDEX,
    HeroCategoryKind.MEDIA_FILE,
    HeroCategoryKind.GENERAL_LORE -> MaterialTheme.colorScheme.primaryContainer to
        MaterialTheme.colorScheme.onPrimaryContainer
}

private fun resolveHeroTitleModel(
    rawTitle: String,
    displayTitle: String,
    namespace: WikiNamespace,
    namespaceId: Int = namespace.id,
    isSiteDiscussionBoard: Boolean = false
): HeroTitleModel {
    val cleanRaw = rawTitle.trim()
    val cleanDisplay = displayTitle.trim().ifBlank { cleanRaw }

    if (isSiteDiscussionBoard) {
        return HeroTitleModel(
            parentTarget = null,
            parentLabel = null,
            mainTitle = "全站讨论板"
        )
    }

    if (cleanRaw.contains("/")) {
        val rawParent = cleanRaw.substringBeforeLast("/").trim()
        val rawLeaf = cleanRaw.substringAfterLast("/").trim()
        val displayLeaf = when {
            cleanDisplay.startsWith("$rawParent/") -> cleanDisplay.removePrefix("$rawParent/").trim()
            cleanDisplay.contains("/") -> cleanDisplay.substringAfterLast("/").trim()
            else -> cleanDisplay
        }.ifBlank { rawLeaf.ifBlank { cleanDisplay } }

        val prettyParentLabel = if (namespaceId != 0 && rawParent.contains(":")) {
            WikiNamespaceMapper.stripNamespacePrefix(rawParent).ifBlank { rawParent }
        } else {
            rawParent
        }
        return HeroTitleModel(
            parentTarget = rawParent.takeIf { it.isNotBlank() },
            parentLabel = prettyParentLabel.takeIf { it.isNotBlank() },
            mainTitle = displayLeaf
        )
    }

    val strippedDisplay = when {
        WikiNamespaceMapper.isTalkNamespace(namespaceId) || WikiNamespaceMapper.isTalkTitle(cleanDisplay) ->
            WikiNamespaceMapper.stripNamespacePrefix(cleanDisplay)
        namespace == WikiNamespace.FILE -> cleanDisplay.removePrefix("文件:").removePrefix("File:").trim()
        namespace == WikiNamespace.CATEGORY -> cleanDisplay.removePrefix("分类:").removePrefix("Category:").trim()
        else -> cleanDisplay
    }.ifBlank { cleanDisplay }

    return HeroTitleModel(
        parentTarget = null,
        parentLabel = null,
        mainTitle = strippedDisplay
    )
}

private fun classifyArticleCategory(data: LoadedArticle, isAudio: Boolean): HeroCategorySpec {
    val summary = data.summary
    val catsJoined = summary.categories.joinToString(" ")
    val propsJoined = data.smwProperties.joinToString(" ") { it.key }
    val titleLower = "${summary.title} ${summary.displayTitle}".lowercase()

    if (data.namespace == WikiNamespace.CATEGORY) {
        return HeroCategorySpec(
            kind = HeroCategoryKind.CATEGORY_INDEX,
            label = "分类索引",
            icon = Icons.Rounded.Category,
            useArchWatermark = true
        )
    }
    if (data.namespace == WikiNamespace.FILE) {
        return if (isAudio) {
            HeroCategorySpec(
                kind = HeroCategoryKind.MUSIC_TRACK,
                label = "音频文件",
                icon = Icons.Rounded.MusicNote,
                useArchWatermark = false
            )
        } else {
            HeroCategorySpec(
                kind = HeroCategoryKind.MEDIA_FILE,
                label = "媒体文件",
                icon = Icons.Rounded.Image,
                useArchWatermark = true
            )
        }
    }
    if (data.namespace == WikiNamespace.LYRICS || data.lyricsDoc != null) {
        return HeroCategorySpec(
            kind = HeroCategoryKind.MUSIC_TRACK,
            label = "歌词曲目",
            icon = Icons.Rounded.MusicNote,
            useArchWatermark = false
        )
    }
    if (data.namespace == WikiNamespace.DIALOGUE || data.dialogueDoc != null) {
        return HeroCategorySpec(
            kind = HeroCategoryKind.GAME_WORK,
            label = "游戏对话",
            icon = Icons.Rounded.SportsEsports,
            useArchWatermark = false
        )
    }
    if (data.namespace == WikiNamespace.OMAKETXT || data.omakeDoc != null) {
        return HeroCategorySpec(
            kind = HeroCategoryKind.PUBLICATION,
            label = "附带文档",
            icon = Icons.AutoMirrored.Rounded.MenuBook,
            useArchWatermark = true
        )
    }
    if (WikiNamespaceMapper.isSiteDiscussionBoard(summary.title)) {
        return HeroCategorySpec(
            kind = HeroCategoryKind.CIRCLE_EVENT,
            label = "全站社区",
            icon = Icons.Rounded.Forum,
            useArchWatermark = true
        )
    }
    if (summary.title.startsWith("Topic:", ignoreCase = true) ||
        summary.title.startsWith("话题:", ignoreCase = true) ||
        data.leadBlocks.any { it is WikiBlock.FlowDiscussion } ||
        data.parsedSections.any { sec -> sec.blocks.any { it is WikiBlock.FlowDiscussion } }
    ) {
        return HeroCategorySpec(
            kind = HeroCategoryKind.GENERAL_LORE,
            label = "实时讨论",
            icon = Icons.Rounded.Forum,
            useArchWatermark = true
        )
    }
    if (data.isEmptyTalkPage ||
        WikiNamespaceMapper.isTalkNamespace(summary.namespace) ||
        WikiNamespaceMapper.isTalkTitle(summary.title)
    ) {
        return HeroCategorySpec(
            kind = HeroCategoryKind.GENERAL_LORE,
            label = if (data.isFlowDefaultTalkNamespace) "实时讨论" else "页面讨论",
            icon = Icons.Rounded.Forum,
            useArchWatermark = true
        )
    }

    // Music / Albums / Tracks
    val isAlbum = propsJoined.contains("专辑名称") ||
        propsJoined.contains("专辑音轨") ||
        catsJoined.contains("专辑") ||
        catsJoined.contains("音乐CD") ||
        catsJoined.contains("同人音乐")
    if (isAlbum) {
        return HeroCategorySpec(
            kind = HeroCategoryKind.MUSIC_ALBUM,
            label = "音乐专辑",
            icon = Icons.Rounded.Album,
            useArchWatermark = false
        )
    }
    val isMusicTrack = titleLower.endsWith("/music") ||
        titleLower.contains("/音乐") ||
        propsJoined.contains("原曲名称") ||
        propsJoined.contains("曲目原曲") ||
        catsJoined.contains("官方音乐") ||
        catsJoined.contains("原曲") ||
        catsJoined.contains("曲目") ||
        catsJoined.contains("音乐")
    if (isMusicTrack) {
        return HeroCategorySpec(
            kind = HeroCategoryKind.MUSIC_TRACK,
            label = "音乐",
            icon = Icons.Rounded.MusicNote,
            useArchWatermark = false
        )
    }

    // Characters
    val isCharacter = propsJoined.contains("角色中文名") ||
        propsJoined.contains("角色初登场") ||
        catsJoined.contains("官方角色") ||
        catsJoined.contains("登场人物") ||
        catsJoined.contains("角色")
    if (isCharacter) {
        return HeroCategorySpec(
            kind = HeroCategoryKind.CHARACTER,
            label = "角色",
            icon = Icons.Rounded.Face,
            useArchWatermark = false
        )
    }

    // Games / Works
    val isGame = propsJoined.contains("官方游戏编号") ||
        propsJoined.contains("游戏类型") ||
        propsJoined.contains("运行平台") ||
        catsJoined.contains("官方游戏") ||
        catsJoined.contains("同人游戏") ||
        catsJoined.contains("弹幕") ||
        catsJoined.contains("游戏")
    if (isGame) {
        return HeroCategorySpec(
            kind = HeroCategoryKind.GAME_WORK,
            label = "游戏作品",
            icon = Icons.Rounded.SportsEsports,
            useArchWatermark = false
        )
    }

    // Circles & Events
    val isEvent = propsJoined.contains("展会名称") ||
        catsJoined.contains("展会") ||
        catsJoined.contains("活动") ||
        catsJoined.contains("LIVE")
    if (isEvent) {
        return HeroCategorySpec(
            kind = HeroCategoryKind.CIRCLE_EVENT,
            label = "展会活动",
            icon = Icons.Rounded.Festival,
            useArchWatermark = false
        )
    }
    val isCircle = propsJoined.contains("社团名称") ||
        catsJoined.contains("同人社团") ||
        catsJoined.contains("社团")
    if (isCircle) {
        return HeroCategorySpec(
            kind = HeroCategoryKind.CIRCLE_EVENT,
            label = "社团",
            icon = Icons.Rounded.Groups,
            useArchWatermark = false
        )
    }

    // Publications / Books / Manga / Print
    val isPublication = propsJoined.contains("同人志名称") ||
        catsJoined.contains("官方出版物") ||
        catsJoined.contains("漫画") ||
        catsJoined.contains("小说") ||
        catsJoined.contains("书籍") ||
        catsJoined.contains("同人志")
    if (isPublication) {
        return HeroCategorySpec(
            kind = HeroCategoryKind.PUBLICATION,
            label = "出版资料",
            icon = Icons.AutoMirrored.Rounded.MenuBook,
            useArchWatermark = true
        )
    }

    return HeroCategorySpec(
        kind = HeroCategoryKind.GENERAL_LORE,
        label = "百科词条",
        icon = Icons.Rounded.AutoAwesome,
        useArchWatermark = true
    )
}

private fun isHeroAudioFilePath(text: String?): Boolean {
    if (text.isNullOrBlank()) return false
    val lower = text.substringBefore("?").lowercase()
    return lower.endsWith(".mp3") ||
        lower.endsWith(".ogg") ||
        lower.endsWith(".wav") ||
        lower.endsWith(".m4a") ||
        lower.endsWith(".flac") ||
        lower.endsWith(".aac") ||
        lower.endsWith(".opus") ||
        lower.endsWith(".mid") ||
        lower.endsWith(".midi")
}
