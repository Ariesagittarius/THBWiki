package cc.thbwiki.reader.ui.theme

import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass

/**
 * Single-source-of-truth Material 3 Adaptive window metrics derived strictly from
 * Jetpack's official [currentWindowAdaptiveInfoV2] & [WindowSizeClass] breakpoints
 * (Compact < 600dp, Medium 600..839dp, Expanded 840..1199dp, Large >= 1200dp).
 *
 * Automatically reacts to tablet orientation changes, foldable posture changes,
 * multi-window split-screen, and Android 16 freeform desktop resizing.
 */
@Immutable
data class ThbAdaptiveMetrics(
    val isMediumOrWider: Boolean,
    val isExpandedOrWider: Boolean,
    val isLargeOrWider: Boolean,
    val useNavigationRail: Boolean,
    val showArticleSupportingPane: Boolean,
    val browseHorizontalPadding: Dp,
    val browseMaxWidth: Dp,
    val articleMaxReadingWidth: Dp,
    val bottomChromeClearance: Dp
)

@Composable
fun rememberThbAdaptiveMetrics(
    adaptiveInfo: WindowAdaptiveInfo = currentWindowAdaptiveInfoV2()
): ThbAdaptiveMetrics {
    val sizeClass = adaptiveInfo.windowSizeClass
    val isMedium = sizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    val isExpanded = sizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
    val isLarge = sizeClass.isWidthAtLeastBreakpoint(1200)
    return remember(isMedium, isExpanded, isLarge) {
        ThbAdaptiveMetrics(
            isMediumOrWider = isMedium,
            isExpandedOrWider = isExpanded,
            isLargeOrWider = isLarge,
            useNavigationRail = isMedium,
            showArticleSupportingPane = isExpanded,
            browseHorizontalPadding = when {
                isExpanded -> 28.dp
                isMedium -> 24.dp
                else -> 18.dp
            },
            browseMaxWidth = when {
                isLarge -> 1240.dp
                isExpanded -> 1120.dp
                else -> 960.dp
            },
            articleMaxReadingWidth = if (isLarge) 820.dp else 760.dp,
            // When NavigationRail is on the left, screens don't need 108dp bottom pill clearance
            bottomChromeClearance = if (isMedium) 36.dp else 108.dp
        )
    }
}
