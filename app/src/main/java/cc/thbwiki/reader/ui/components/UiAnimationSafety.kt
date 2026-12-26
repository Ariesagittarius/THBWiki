package cc.thbwiki.reader.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Guards floating-point animation/scroll fractions against [Float.NaN] and infinities.
 * Note that Kotlin's [Float.coerceIn] returns [Float.NaN] when the receiver is `NaN`,
 * which can crash Compose sizing or graphicsLayer transforms.
 */
internal fun safeNormalizedFraction(raw: Float, min: Float = 0f, max: Float = 1f): Float {
    val lo = if (min.isFinite()) min else 0f
    val hi = if (max.isFinite()) max.coerceAtLeast(lo) else lo
    return if (raw.isFinite()) raw.coerceIn(lo, hi) else lo
}

/**
 * Guards spring-animated [Dp] values (for example from underdamped Material 3 Expressive spatial
 * springs such as `fastSpatialSpec()`, which can overshoot below `0.dp`) before passing them to
 * `Modifier.padding`, sizing, elevation, or rounded corner shapes that forbid negative/non-finite
 * dimensions.
 */
internal fun safeNonNegativeDp(raw: Dp, min: Dp = 0.dp): Dp {
    val floor = if (min.value.isFinite() && min >= 0.dp) min else 0.dp
    return if (raw.value.isFinite()) raw.coerceAtLeast(floor) else floor
}
