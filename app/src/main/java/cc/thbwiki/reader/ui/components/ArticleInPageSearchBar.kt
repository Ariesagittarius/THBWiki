package cc.thbwiki.reader.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Full-width Material 3 Expressive floating in-page search capsule.
 *
 * - Takes over the entire top bar region when active, sitting atop a `surface -> Transparent`
 *   vertical gradient scrim that cleanly separates the search capsule from scrolled article prose.
 * - Single `56.dp` `CircleShape` capsule (`surfaceContainerHigh` + soft elevation) with an
 *   integrated leading `ArrowBack` exit button (eliminating any separate floating back button).
 * - Trailing match controls slide in via `AnimatedVisibility` + `fastSpatialSpec`:
 *   Monospace tonal match counter pill (`2/14`, or `0/0` in `errorContainer`), previous/next
 *   jump buttons, and one-tap clear (`Close`). IME `Search` jumps directly to the next match.
 */
@Composable
fun ArticleInPageSearchBar(
    visible: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    currentHitIndex: Int,
    totalHits: Int,
    onPreviousHit: () -> Unit,
    onNextHit: () -> Unit,
    onClearQuery: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val motionScheme = MaterialTheme.motionScheme
    val surfaceColor = MaterialTheme.colorScheme.surface
    val keyboardController = LocalSoftwareKeyboardController.current

    val enterTransition = if (reduceMotion) {
        fadeIn(snap())
    } else {
        fadeIn(motionScheme.fastEffectsSpec()) +
            expandVertically(
                animationSpec = motionScheme.fastSpatialSpec<IntSize>(),
                expandFrom = Alignment.Top
            ) +
            scaleIn(
                animationSpec = motionScheme.fastSpatialSpec<Float>(),
                initialScale = 0.94f
            )
    }

    val exitTransition = if (reduceMotion) {
        fadeOut(snap())
    } else {
        fadeOut(motionScheme.fastEffectsSpec()) +
            shrinkVertically(
                animationSpec = motionScheme.fastSpatialSpec<IntSize>(),
                shrinkTowards = Alignment.Top
            ) +
            scaleOut(
                animationSpec = motionScheme.fastSpatialSpec<Float>(),
                targetScale = 0.96f
            )
    }

    AnimatedVisibility(
        visible = visible,
        enter = enterTransition,
        exit = exitTransition,
        modifier = modifier.fillMaxWidth()
    ) {
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        }

        val hasRawQuery = query.isNotEmpty()
        val hasTrimmedQuery = query.trim().isNotEmpty()
        val hasMatches = totalHits > 0

        val counterContainer by animateColorAsState(
            targetValue = if (hasMatches) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            },
            animationSpec = if (reduceMotion) snap() else motionScheme.fastEffectsSpec(),
            label = "searchHitBadgeContainer"
        )
        val counterContent by animateColorAsState(
            targetValue = if (hasMatches) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onErrorContainer
            },
            animationSpec = if (reduceMotion) snap() else motionScheme.fastEffectsSpec(),
            label = "searchHitBadgeContent"
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0.0f to surfaceColor,
                        0.72f to surfaceColor.copy(alpha = 0.90f),
                        1.0f to Color.Transparent
                    )
                )
                .statusBarsPadding()
                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 14.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 6.dp,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 6.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    // Integrated leading ArrowBack exit button
                    IconButton(
                        onClick = {
                            keyboardController?.hide()
                            onClose()
                        },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "退出页内搜索",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Search text input field
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = "页内搜索…",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val searchFieldState = rememberTextFieldState(query)
                        val latestQuery by rememberUpdatedState(query)
                        val latestOnQueryChange by rememberUpdatedState(onQueryChange)
                        LaunchedEffect(query) {
                            if (searchFieldState.text.toString() != query) {
                                searchFieldState.setTextAndPlaceCursorAtEnd(query)
                            }
                        }
                        LaunchedEffect(searchFieldState) {
                            snapshotFlow { searchFieldState.text.toString() }.collect { next ->
                                if (next != latestQuery) {
                                    latestOnQueryChange(next)
                                }
                            }
                        }
                        BasicTextField(
                            state = searchFieldState,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            onKeyboardAction = {
                                if (totalHits > 0) {
                                    onNextHit()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                        )
                    }

                    // Right match counter + up/down navigation + clear (spring slide-in)
                    AnimatedVisibility(
                        visible = hasRawQuery,
                        enter = if (reduceMotion) {
                            fadeIn(snap())
                        } else {
                            fadeIn(motionScheme.fastEffectsSpec()) +
                                slideInHorizontally(
                                    animationSpec = motionScheme.fastSpatialSpec<IntOffset>()
                                ) { it / 2 } +
                                expandHorizontally(
                                    animationSpec = motionScheme.fastSpatialSpec<IntSize>(),
                                    expandFrom = Alignment.End
                                )
                        },
                        exit = if (reduceMotion) {
                            fadeOut(snap())
                        } else {
                            fadeOut(motionScheme.fastEffectsSpec()) +
                                slideOutHorizontally(
                                    animationSpec = motionScheme.fastSpatialSpec<IntOffset>()
                                ) { it / 2 } +
                                shrinkHorizontally(
                                    animationSpec = motionScheme.fastSpatialSpec<IntSize>(),
                                    shrinkTowards = Alignment.End
                                )
                        }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (hasTrimmedQuery) {
                                val countText = if (hasMatches) {
                                    "${currentHitIndex + 1}/$totalHits"
                                } else {
                                    "0/0"
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = counterContainer,
                                    modifier = Modifier
                                        .padding(end = 2.dp)
                                        .semantics {
                                            liveRegion = LiveRegionMode.Polite
                                        }
                                ) {
                                    Text(
                                        text = countText,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = ThbCodeFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = counterContent,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }

                                IconButton(
                                    onClick = onPreviousHit,
                                    enabled = hasMatches,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowUp,
                                        contentDescription = "上一处匹配",
                                        tint = if (hasMatches) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                IconButton(
                                    onClick = onNextHit,
                                    enabled = hasMatches,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "下一处匹配",
                                        tint = if (hasMatches) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    onClearQuery()
                                    runCatching { focusRequester.requestFocus() }
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "清空搜索词",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
