package cc.thbwiki.reader.ui.components.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.editor.EditorDocumentMode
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
 * Restrained Material 3 Expressive mode switcher pinned to the trailing slot of the fixed-height
 * bottom docked accessory bar during EDIT mode.
 *
 * Keeps Preview and Diff one tap away while completely eliminating the floating FAB that
 * previously obscured end-of-line code text above the soft keyboard.
 */
@Composable
fun EditorDockedModeSwitcher(
    enabled: Boolean,
    hasUnsavedChanges: Boolean,
    onSelectMode: (EditorViewMode) -> Unit,
    modifier: Modifier = Modifier,
    isLuaMode: Boolean = false,
    documentMode: EditorDocumentMode = if (isLuaMode) EditorDocumentMode.SCRIBUNTO_LUA else EditorDocumentMode.WIKITEXT
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxHeight()
    ) {
        VerticalDivider(
            thickness = 0.7.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
            modifier = Modifier.height(20.dp)
        )
        Spacer(Modifier.width(4.dp))
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier.height(30.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 2.dp)
            ) {
                EditorDockedModeActionIcon(
                    icon = when (documentMode) {
                        EditorDocumentMode.SCRIBUNTO_LUA -> Icons.Rounded.Terminal
                        EditorDocumentMode.JSON -> Icons.Rounded.AccountTree
                        EditorDocumentMode.WIKITEXT -> Icons.Rounded.Preview
                    },
                    label = when (documentMode) {
                        EditorDocumentMode.SCRIBUNTO_LUA -> "调试台"
                        EditorDocumentMode.JSON -> "可视化"
                        EditorDocumentMode.WIKITEXT -> "预览"
                    },
                    showDot = false,
                    enabled = enabled,
                    onClick = { onSelectMode(EditorViewMode.PREVIEW) }
                )
                EditorDockedModeActionIcon(
                    icon = Icons.AutoMirrored.Rounded.CompareArrows,
                    label = if (hasUnsavedChanges) "改动（未保存）" else "改动",
                    showDot = hasUnsavedChanges,
                    enabled = enabled,
                    onClick = { onSelectMode(EditorViewMode.DIFF) }
                )
            }
        }
    }
}

@Composable
private fun EditorDockedModeActionIcon(
    icon: ImageVector,
    label: String,
    showDot: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember(label) { MutableInteractionSource() }
    val tint = if (enabled) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxHeight()
            .widthIn(min = 32.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = label }
            .padding(horizontal = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(17.dp)
        )
        if (showDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 1.dp)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}

/**
 * Restrained horizontal floating toolbar centered at the bottom thumb zone in PREVIEW and DIFF
 * modes for crisp single-tap switching across Edit / Preview / Diff without bouncy springs.
 */
@Composable
fun EditorFloatingModeToolbar(
    visible: Boolean,
    activeMode: EditorViewMode,
    hasUnsavedChanges: Boolean,
    onSelectMode: (EditorViewMode) -> Unit,
    modifier: Modifier = Modifier,
    isLuaMode: Boolean = false,
    documentMode: EditorDocumentMode = if (isLuaMode) EditorDocumentMode.SCRIBUNTO_LUA else EditorDocumentMode.WIKITEXT
) {
    val reduceMotion = LocalThbReduceMotion.current
    val fadeSpec = if (reduceMotion) snap<Float>() else tween<Float>(durationMillis = 100)

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = fadeSpec),
        exit = fadeOut(animationSpec = fadeSpec),
        modifier = modifier
    ) {
        HorizontalFloatingToolbar(
            expanded = true,
            colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
                toolbarContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                toolbarContentColor = MaterialTheme.colorScheme.onSurface
            ),
            contentPadding = PaddingValues(horizontal = 5.dp, vertical = 5.dp),
            shape = RoundedCornerShape(14.dp),
            expandedShadowElevation = 3.dp,
            collapsedShadowElevation = 2.dp
        ) {
            EditorViewMode.entries.forEachIndexed { index, mode ->
                if (index > 0) {
                    Spacer(Modifier.width(4.dp))
                }
                EditorFloatingModePill(
                    mode = mode,
                    isSelected = mode == activeMode,
                    showDiffDot = mode == EditorViewMode.DIFF && hasUnsavedChanges,
                    documentMode = documentMode,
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
    documentMode: EditorDocumentMode = EditorDocumentMode.WIKITEXT,
    onClick: () -> Unit
) {
    val reduceMotion = LocalThbReduceMotion.current
    val interactionSource = remember(mode) { MutableInteractionSource() }
    val cornerRadius by animateDpAsState(
        targetValue = if (isSelected) 10.dp else 8.dp,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 100),
        label = "editorModePillRadius"
    )
    val horizontalPad by animateDpAsState(
        targetValue = if (isSelected) 14.dp else 12.dp,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 100),
        label = "editorModePillPad"
    )
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            Color.Transparent
        },
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 100),
        label = "editorModePillBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 100),
        label = "editorModePillFg"
    )

    val pillShape = RoundedCornerShape(safeNonNegativeDp(cornerRadius))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .heightIn(min = 42.dp)
            .clip(pillShape)
            .background(containerColor)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.RadioButton,
                onClick = onClick
            )
            .semantics { selected = isSelected }
            .padding(horizontal = safeNonNegativeDp(horizontalPad), vertical = 8.dp)
    ) {
        val resolvedIcon = when {
            documentMode == EditorDocumentMode.SCRIBUNTO_LUA && mode == EditorViewMode.PREVIEW -> Icons.Rounded.Terminal
            documentMode == EditorDocumentMode.JSON && mode == EditorViewMode.PREVIEW -> Icons.Rounded.AccountTree
            else -> mode.icon
        }
        val resolvedLabel = when {
            documentMode == EditorDocumentMode.SCRIBUNTO_LUA && mode == EditorViewMode.PREVIEW -> "调试台"
            documentMode == EditorDocumentMode.JSON && mode == EditorViewMode.EDIT -> "源码"
            documentMode == EditorDocumentMode.JSON && mode == EditorViewMode.PREVIEW -> "可视化"
            else -> mode.label
        }
        Icon(
            imageVector = resolvedIcon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = resolvedLabel,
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
