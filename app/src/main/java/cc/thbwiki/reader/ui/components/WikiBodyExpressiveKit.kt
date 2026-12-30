package cc.thbwiki.reader.ui.components

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilledTonalToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion

/**
 * Shared Material 3 Expressive tactile press scale modifier for interactive article-body
 * media, cards, and navigation targets. Uses [MaterialTheme.motionScheme]'s fast spatial spring
 * and gracefully disables scale bounce when [LocalThbReduceMotion] is enabled.
 */
fun Modifier.expressivePressMotion(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.975f
): Modifier = composed {
    val reduceMotion = LocalThbReduceMotion.current
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) pressedScale else 1f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "wikiExpressivePressScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Standard Material 3 Expressive vertical reveal transition for article-body disclosures
 * (Infobox extra rows, Disambig hatnotes, audio seekbars, table row groups, tooltips).
 */
@Composable
fun wikiExpandTransition(): EnterTransition {
    val reduceMotion = LocalThbReduceMotion.current
    if (reduceMotion) return fadeIn(snap())
    return expandVertically(
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>(),
        expandFrom = Alignment.Top
    ) + fadeIn(
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()
    )
}

/**
 * Standard Material 3 Expressive vertical collapse transition paired with [wikiExpandTransition].
 */
@Composable
fun wikiCollapseTransition(): ExitTransition {
    val reduceMotion = LocalThbReduceMotion.current
    if (reduceMotion) return fadeOut(snap())
    return shrinkVertically(
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>(),
        shrinkTowards = Alignment.Top
    ) + fadeOut(
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()
    )
}

/**
 * Horizontal reveal/collapse transitions for inline metadata columns (e.g. lyrics timestamps).
 */
@Composable
fun wikiExpandHorizontallyTransition(): EnterTransition {
    val reduceMotion = LocalThbReduceMotion.current
    if (reduceMotion) return fadeIn(snap())
    return expandHorizontally(
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec<IntSize>(),
        expandFrom = Alignment.Start
    ) + fadeIn(
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()
    )
}

@Composable
fun wikiCollapseHorizontallyTransition(): ExitTransition {
    val reduceMotion = LocalThbReduceMotion.current
    if (reduceMotion) return fadeOut(snap())
    return shrinkHorizontally(
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec<IntSize>(),
        shrinkTowards = Alignment.Start
    ) + fadeOut(
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()
    )
}

/**
 * Subtle directional content transition for tabbed/paged wiki blocks (`Tabber`, `VolumeInfo`).
 * Applies a restrained 18dp horizontal nudge backed by [MaterialTheme.motionScheme] so switching
 * tabs feels grounded without jarring long-article reading rhythm.
 */
@Composable
fun wikiDirectionalContentTransform(
    forward: Boolean,
    slideDistance: Dp = 18.dp
): ContentTransform {
    val reduceMotion = LocalThbReduceMotion.current
    if (reduceMotion) {
        return fadeIn(snap()) togetherWith fadeOut(snap())
    }
    val offsetPx = with(LocalDensity.current) { slideDistance.roundToPx() }
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val sizeSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()

    val enter = slideInHorizontally(animationSpec = spatial) {
        if (forward) offsetPx else -offsetPx
    } + fadeIn(animationSpec = effects)

    val exit = slideOutHorizontally(animationSpec = spatial) {
        if (forward) -offsetPx / 2 else offsetPx / 2
    } + fadeOut(animationSpec = effects)

    return ContentTransform(
        targetContentEnter = enter,
        initialContentExit = exit,
        sizeTransform = SizeTransform(clip = false) { _, _ -> sizeSpec }
    )
}

/**
 * Official Material 3 Expressive Connected Button Group (`TonalToggleButton` +
 * `ButtonGroupDefaults.connectedLeading/Middle/TrailingButtonShapes()`) used across
 * article-body mode selectors (Bilingual, Lyrics, Translation Table, Music Room, Sort).
 *
 * Checked items dynamically morph inner corners into a full pill using M3E spring physics.
 */
@Composable
fun WikiConnectedModeGroup(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    fillWidth: Boolean = false
) {
    if (options.isEmpty()) return
    val contentPad = if (compact) {
        PaddingValues(horizontal = 10.dp, vertical = 5.dp)
    } else {
        PaddingValues(horizontal = 12.dp, vertical = 6.dp)
    }
    val minHeight = if (compact) 34.dp else 38.dp

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { index, label ->
            val checked = index == selectedIndex
            val shapes = when {
                options.size == 1 -> FilledTonalToggleButtonDefaults.shapesFor(minHeight)
                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            FilledTonalToggleButton(
                checked = checked,
                onCheckedChange = { if (!checked) onSelect(index) },
                shapes = shapes,
                colors = FilledTonalToggleButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ),
                contentPadding = contentPad,
                modifier = Modifier
                    .heightIn(min = minHeight)
                    .then(if (fillWidth) Modifier.weight(1f) else Modifier)
                    .semantics { role = Role.RadioButton }
            ) {
                Text(
                    text = label,
                    style = if (compact) {
                        MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium
                        )
                    } else {
                        MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Non-interactive MD3E Segmented List item container matching [ListItemDefaults.segmentedShapes]
 * geometry (`2.dp` segmented gap, outer large corners, `4.dp` inner corners) without adding a
 * misleading whole-row press ripple when the row contains inline rich-text links (`StaffList`,
 * `StoreLinks`, `SystemReq`, `AlbumTracklist`).
 */
@Composable
fun WikiSegmentedItemContainer(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    border: BorderStroke? = null,
    content: @Composable () -> Unit
) {
    val itemShape = ListItemDefaults.segmentedShapes(index = index, count = count).shape
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = itemShape,
        color = containerColor,
        border = border
    ) {
        content()
    }
}
