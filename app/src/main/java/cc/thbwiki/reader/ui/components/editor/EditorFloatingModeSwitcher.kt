package cc.thbwiki.reader.ui.components.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.components.safeNonNegativeDp
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion

/**
 * View modes supported by [cc.thbwiki.reader.ui.screens.ArticleEditorScreen].
 */
enum class EditorViewMode(
    val index: Int,
    val label: String,
    val icon: ImageVector
) {
    EDIT(0, "编辑", Icons.Rounded.Code),
    PREVIEW(1, "预览", Icons.Rounded.Preview),
    DIFF(2, "改动", Icons.AutoMirrored.Rounded.CompareArrows)
}

/**
 * Official Material 3 Expressive [FloatingActionButtonMenu] + [ToggleFloatingActionButton]
 * used in EDIT mode, docked at the bottom-end above the auxiliary Wikitext symbol bar so it
 * rides cleanly above the soft keyboard without obstructing typing.
 *
 * Selected mode uses high-contrast `primaryContainer` / `onPrimaryContainer` styling and
 * morphing spring physics from [MaterialTheme.motionScheme].
 */
@Composable
fun EditorFloatingModeFabMenu(
    visible: Boolean,
    activeMode: EditorViewMode,
    expanded: Boolean,
    hasUnsavedChanges: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelectMode: (EditorViewMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val spatialSpec = if (reduceMotion) snap<Float>() else MaterialTheme.motionScheme.fastSpatialSpec()
    val effectsSpec = if (reduceMotion) snap<Float>() else MaterialTheme.motionScheme.fastEffectsSpec()

    AnimatedVisibility(
        visible = visible,
        enter = scaleIn(
            animationSpec = spatialSpec,
            initialScale = 0.82f,
            transformOrigin = TransformOrigin(1f, 1f)
        ) + fadeIn(animationSpec = effectsSpec),
        exit = scaleOut(
            animationSpec = spatialSpec,
            targetScale = 0.82f,
            transformOrigin = TransformOrigin(1f, 1f)
        ) + fadeOut(animationSpec = effectsSpec),
        modifier = modifier
    ) {
        val colorScheme = MaterialTheme.colorScheme
        FloatingActionButtonMenu(
            expanded = expanded,
            horizontalAlignment = Alignment.End,
            button = {
                ToggleFloatingActionButton(
                    checked = expanded,
                    onCheckedChange = onExpandedChange,
                    containerColor = ToggleFloatingActionButtonDefaults.containerColor(
                        initialColor = colorScheme.primaryContainer,
                        finalColor = colorScheme.primary
                    ),
                    containerSize = ToggleFloatingActionButtonDefaults.containerSize(
                        initialSize = 52.dp,
                        finalSize = 52.dp
                    ),
                    containerCornerRadius = ToggleFloatingActionButtonDefaults.containerCornerRadius(
                        initialSize = 16.dp,
                        finalSize = 26.dp
                    )
                ) {
                    val iconVector by remember(activeMode) {
                        derivedStateOf {
                            if (checkedProgress > 0.5f) Icons.Rounded.Close else activeMode.icon
                        }
                    }
                    Icon(
                        painter = rememberVectorPainter(iconVector),
                        contentDescription = if (expanded) {
                            "收起视图切换"
                        } else {
                            "切换视图（当前：${activeMode.label}）"
                        },
                        modifier = Modifier.animateIcon(
                            checkedProgress = { checkedProgress },
                            color = ToggleFloatingActionButtonDefaults.iconColor(
                                initialColor = colorScheme.onPrimaryContainer,
                                finalColor = colorScheme.onPrimary
                            ),
                            size = ToggleFloatingActionButtonDefaults.iconSize(
                                initialSize = 22.dp,
                                finalSize = 22.dp
                            )
                        )
                    )
                }
            }
        ) {
            EditorViewMode.entries.forEach { mode ->
                val isSelected = mode == activeMode
                val showDiffDot = mode == EditorViewMode.DIFF && hasUnsavedChanges
                val itemContainer = if (isSelected) {
                    colorScheme.primaryContainer
                } else {
                    colorScheme.surfaceContainerHigh
                }
                val itemContent = if (isSelected) {
                    colorScheme.onPrimaryContainer
                } else {
                    colorScheme.onSurface
                }

                FloatingActionButtonMenuItem(
                    onClick = {
                        onExpandedChange(false)
                        onSelectMode(mode)
                    },
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                ),
                                maxLines = 1,
                                softWrap = false
                            )
                            if (showDiffDot) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected) colorScheme.onPrimaryContainer else colorScheme.primary
                                        )
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "当前模式",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    icon = {
                        Icon(
                            imageVector = mode.icon,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    containerColor = itemContainer,
                    contentColor = itemContent,
                    modifier = Modifier.semantics {
                        role = Role.RadioButton
                        selected = isSelected
                    }
                )
            }
        }
    }
}

/**
 * Official Material 3 Expressive [HorizontalFloatingToolbar] centered at the bottom thumb zone
 * in PREVIEW and DIFF modes for effortless single-tap switching across Edit / Preview / Diff.
 *
 * Selected segment morphs shape, padding, and high-contrast `primaryContainer` tint via
 * [MaterialTheme.motionScheme]'s `fastSpatialSpec` / `fastEffectsSpec`.
 */
@Composable
fun EditorFloatingModeToolbar(
    visible: Boolean,
    activeMode: EditorViewMode,
    hasUnsavedChanges: Boolean,
    onSelectMode: (EditorViewMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val spatialSpec = if (reduceMotion) snap<Float>() else MaterialTheme.motionScheme.fastSpatialSpec()
    val effectsSpec = if (reduceMotion) snap<Float>() else MaterialTheme.motionScheme.fastEffectsSpec()

    AnimatedVisibility(
        visible = visible,
        enter = scaleIn(
            animationSpec = spatialSpec,
            initialScale = 0.88f,
            transformOrigin = TransformOrigin(0.5f, 1f)
        ) + fadeIn(animationSpec = effectsSpec),
        exit = scaleOut(
            animationSpec = spatialSpec,
            targetScale = 0.88f,
            transformOrigin = TransformOrigin(0.5f, 1f)
        ) + fadeOut(animationSpec = effectsSpec),
        modifier = modifier
    ) {
        HorizontalFloatingToolbar(
            expanded = true,
            colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
                toolbarContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                toolbarContentColor = MaterialTheme.colorScheme.onSurface
            ),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
            shape = FloatingToolbarDefaults.ContainerShape,
            expandedShadowElevation = FloatingToolbarDefaults.ContainerExpandedElevation,
            collapsedShadowElevation = FloatingToolbarDefaults.ContainerCollapsedElevation
        ) {
            EditorViewMode.entries.forEachIndexed { index, mode ->
                if (index > 0) {
                    Spacer(Modifier.width(4.dp))
                }
                EditorFloatingModePill(
                    mode = mode,
                    isSelected = mode == activeMode,
                    showDiffDot = mode == EditorViewMode.DIFF && hasUnsavedChanges,
                    onClick = { onSelectMode(mode) }
                )
            }
        }
    }
}

@Composable
private fun EditorFloatingModePill(
    mode: EditorViewMode,
    isSelected: Boolean,
    showDiffDot: Boolean,
    onClick: () -> Unit
) {
    val reduceMotion = LocalThbReduceMotion.current
    val interactionSource = remember(mode) { MutableInteractionSource() }
    val cornerRadius by animateDpAsState(
        targetValue = if (isSelected) 24.dp else 14.dp,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "editorModePillRadius"
    )
    val horizontalPad by animateDpAsState(
        targetValue = if (isSelected) 16.dp else 13.dp,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "editorModePillPad"
    )
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            Color.Transparent
        },
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "editorModePillBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "editorModePillFg"
    )

    val pillShape = RoundedCornerShape(safeNonNegativeDp(cornerRadius))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(pillShape)
            .background(containerColor)
            .expressivePressMotion(interactionSource, pressedScale = 0.94f)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.RadioButton,
                onClick = onClick
            )
            .semantics { selected = isSelected }
            .padding(horizontal = safeNonNegativeDp(horizontalPad), vertical = 10.dp)
    ) {
        Icon(
            imageVector = mode.icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = mode.label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
            ),
            color = contentColor,
            maxLines = 1,
            softWrap = false
        )
        if (showDiffDot) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
            )
        }
    }
}
