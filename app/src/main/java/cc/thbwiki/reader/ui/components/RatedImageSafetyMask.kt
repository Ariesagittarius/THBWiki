package cc.thbwiki.reader.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.settings.ContentRatingLevel
import cc.thbwiki.reader.data.settings.ContentRatingPolicy
import cc.thbwiki.reader.data.settings.shouldMask
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * Ambient content rating visibility policy populated from `UserSettingsCoordinator.contentRatingPolicy`.
 * Defaults to hiding all restricted ratings (R-15 / R-18 / R-18G).
 */
val LocalContentRatingPolicy = compositionLocalOf { ContentRatingPolicy() }

/**
 * Session-local controller tracking which restricted image URLs the reader temporarily tapped
 * to inspect without altering their persisted THBWiki account preference.
 */
@Stable
class RatedImageRevealController {
    var revealedKeys by mutableStateOf<Set<String>>(emptySet())
        private set

    fun isRevealed(key: String): Boolean = key.isNotBlank() && key in revealedKeys

    fun reveal(key: String) {
        if (key.isNotBlank()) {
            revealedKeys = revealedKeys + key
        }
    }

    fun hide(key: String) {
        if (key.isNotBlank()) {
            revealedKeys = revealedKeys - key
        }
    }

    fun clear() {
        revealedKeys = emptySet()
    }
}

val LocalRatedImageRevealController = compositionLocalOf<RatedImageRevealController?> { null }

/**
 * Pure helper evaluating whether an image should currently display a safety placeholder.
 */
@Composable
fun shouldMaskRatedImage(
    imageKey: String,
    rating: ContentRatingLevel
): Boolean {
    if (!rating.isRestricted) return false
    val policy = LocalContentRatingPolicy.current
    if (!policy.shouldMask(rating)) return false
    val controller = LocalRatedImageRevealController.current
    return controller == null || !controller.isRevealed(imageKey)
}

/**
 * Pure-native MD3E frosted safety gate wrapping any rated article/hero/gallery/infobox/card image.
 *
 * - When [rating] is allowed by [LocalContentRatingPolicy], renders [content] directly with zero overhead.
 * - When restricted by policy, applies real GPU Gaussian blur (`Modifier.blur` on Android 12+ / API 31+,
 *   soft frosted veil fallback on older APIs) with MD3E spatial/effects spring transitions for blur
 *   radius and subtle focus-pull scale.
 * - Uses a genuine frosted-glass corner chip backed by `Haze` live backdrop Gaussian blur
 *   ([claritySafeHazeBackdrop]) so the chip itself blends organically over the underlying artwork.
 * - All spring-animated `Dp` values are clamped via [safeNonNegativeDp] to prevent overshoot crashes.
 */
@Composable
fun RatedImageGate(
    imageKey: String,
    rating: ContentRatingLevel,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    minHeight: Dp = 148.dp,
    compact: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val policy = LocalContentRatingPolicy.current
    val revealController = LocalRatedImageRevealController.current
    var localFallbackRevealed by remember(imageKey) { mutableStateOf(false) }

    val policyRequiresMask = rating.isRestricted && policy.shouldMask(rating)
    if (!policyRequiresMask) {
        Box(modifier = modifier) {
            content()
        }
        return
    }

    val isTemporarilyRevealed = if (revealController != null) {
        revealController.isRevealed(imageKey)
    } else {
        localFallbackRevealed
    }
    val masked = !isTemporarilyRevealed
    val reduceMotion = LocalThbReduceMotion.current
    val supportsNativeBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val spatialSpecDp = if (reduceMotion) snap() else MaterialTheme.motionScheme.slowSpatialSpec<Dp>()
    val spatialSpecFloat = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effectsSpecFloat = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val fastSpatialFloat = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val fastEffectsFloat = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    val targetBlur = if (masked) (if (compact) 18.dp else 26.dp) else 0.dp
    val animatedBlurRaw by animateDpAsState(
        targetValue = targetBlur,
        animationSpec = spatialSpecDp,
        label = "ratedImageGaussianBlur"
    )
    val safeBlur = safeNonNegativeDp(animatedBlurRaw)

    val animatedScale by animateFloatAsState(
        targetValue = if (masked) 1.06f else 1.0f,
        animationSpec = spatialSpecFloat,
        label = "ratedImageFocusScale"
    )
    val animatedScrimAlpha by animateFloatAsState(
        targetValue = if (masked) (if (supportsNativeBlur) 0.20f else 0.86f) else 0f,
        animationSpec = effectsSpecFloat,
        label = "ratedImageScrimAlpha"
    )

    val interaction = remember(imageKey) { MutableInteractionSource() }
    val chipHazeState = rememberHazeState()
    val cs = MaterialTheme.colorScheme
    val ratingAccent = when (rating) {
        ContentRatingLevel.R18G -> cs.error
        ContentRatingLevel.R18 -> cs.tertiary
        ContentRatingLevel.R15 -> cs.secondary
        ContentRatingLevel.NONE -> cs.onSurfaceVariant
    }

    val setRevealed: (Boolean) -> Unit = { reveal ->
        if (revealController != null) {
            if (reveal) revealController.reveal(imageKey) else revealController.hide(imageKey)
        } else {
            localFallbackRevealed = reveal
        }
    }

    val effectiveMinHeight = if (compact) 0.dp else minHeight

    Box(
        modifier = modifier
            .then(if (masked && effectiveMinHeight > 0.dp) Modifier.heightIn(min = effectiveMinHeight) else Modifier)
            .clip(shape)
    ) {
        // Layer 1: Underlying real artwork with GPU Gaussian blur + subtle focus-pull scale (also Haze source)
        Box(
            modifier = Modifier
                .hazeSource(state = chipHazeState)
                .graphicsLayer {
                    scaleX = animatedScale
                    scaleY = animatedScale
                }
                .then(
                    if (supportsNativeBlur && safeBlur > 0.dp) {
                        Modifier.blur(
                            radius = safeBlur,
                            edgeTreatment = BlurredEdgeTreatment.Rectangle
                        )
                    } else {
                        Modifier
                    }
                )
        ) {
            content()
        }

        // Layer 2: Soft translucent tonal veil (full-surface tap-to-reveal while masked)
        if (animatedScrimAlpha > 0.005f || masked) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                cs.surfaceContainerHigh.copy(alpha = (animatedScrimAlpha * 0.85f).coerceIn(0f, 1f)),
                                cs.surfaceContainerHighest.copy(alpha = animatedScrimAlpha.coerceIn(0f, 1f)),
                                ratingAccent.copy(alpha = (animatedScrimAlpha * 0.22f).coerceIn(0f, 1f))
                            )
                        )
                    )
                    .then(
                        if (masked) {
                            Modifier
                                .clickable(
                                    interactionSource = interaction,
                                    indication = ripple(bounded = true),
                                    role = Role.Button,
                                    onClickLabel = "点击临时查看 ${rating.badgeLabel} 分级图片",
                                    onClick = { setRevealed(true) }
                                )
                                .semantics {
                                    contentDescription = "${rating.badgeLabel} 分级图片已模糊隐藏，点按可临时查看"
                                }
                        } else {
                            Modifier
                        }
                    )
            )
        }

        // Layer 3: Translucent frosted-glass corner chip with live Haze Gaussian backdrop blur
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(if (compact) 5.dp else 9.dp)
        ) {
            AnimatedContent(
                targetState = masked,
                transitionSpec = {
                    (fadeIn(fastEffectsFloat) + scaleIn(fastSpatialFloat, initialScale = 0.88f))
                        .togetherWith(fadeOut(fastEffectsFloat) + scaleOut(fastSpatialFloat, targetScale = 0.88f))
                },
                label = "ratedImageCornerChip"
            ) { isMaskedNow ->
                val glassTint = if (isMaskedNow) {
                    Color.Black.copy(alpha = 0.30f)
                } else {
                    Color.Black.copy(alpha = 0.26f)
                }
                val fallbackGlass = if (isMaskedNow) {
                    Color.Black.copy(alpha = 0.56f)
                } else {
                    Color.Black.copy(alpha = 0.48f)
                }
                val glassBorder = Color.White.copy(alpha = if (isMaskedNow) 0.34f else 0.24f)
                val chipFg = Color.White.copy(alpha = 0.95f)
                val chipLabel = when {
                    isMaskedNow && compact -> rating.badgeLabel
                    isMaskedNow -> "${rating.badgeLabel} · 查看"
                    compact -> "隐藏"
                    else -> "${rating.badgeLabel} · 隐藏"
                }

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .border(width = 0.7.dp, color = glassBorder, shape = CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = if (isMaskedNow) {
                                "临时查看 ${rating.badgeLabel} 分级图片"
                            } else {
                                "重新隐藏 ${rating.badgeLabel} 分级图片"
                            }
                        ) {
                            setRevealed(isMaskedNow)
                        }
                ) {
                    // Dedicated frosted-glass backdrop layer (Clarity-safe hardware-accelerated Gaussian blur)
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .claritySafeHazeBackdrop(
                                state = chipHazeState,
                                style = HazeStyle(
                                    backgroundColor = Color.Transparent,
                                    tint = HazeTint(glassTint),
                                    blurRadius = if (compact) 14.dp else 18.dp,
                                    noiseFactor = 0.02f
                                ),
                                fallbackScrim = fallbackGlass
                            )
                    )
                    Row(
                        modifier = Modifier.padding(
                            horizontal = if (compact) 6.dp else 10.dp,
                            vertical = if (compact) 3.dp else 5.dp
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 4.dp)
                    ) {
                        Icon(
                            imageVector = if (isMaskedNow) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                            contentDescription = null,
                            tint = chipFg,
                            modifier = Modifier.size(if (compact) 11.dp else 13.dp)
                        )
                        Text(
                            text = chipLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = if (compact) 10.sp else 11.sp,
                                lineHeight = if (compact) 12.sp else 14.sp
                            ),
                            color = chipFg,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}
