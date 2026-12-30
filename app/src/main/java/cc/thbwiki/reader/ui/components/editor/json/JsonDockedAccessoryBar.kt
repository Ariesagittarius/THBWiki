package cc.thbwiki.reader.ui.components.editor.json

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.editor.EditorDocumentMode
import cc.thbwiki.reader.ui.components.editor.EditorDockedModeSwitcher
import cc.thbwiki.reader.ui.components.editor.EditorViewMode
import cc.thbwiki.reader.ui.components.editor.WikitextEditorController
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Fixed-height MD3E docked bottom accessory bar for JSON source editing.
 */
@Composable
fun JsonDockedAccessoryBar(
    controller: WikitextEditorController,
    enabled: Boolean,
    hasUnsavedChanges: Boolean,
    onFormatJson: () -> Unit,
    onSelectMode: (EditorViewMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(
                thickness = 0.6.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .padding(horizontal = 6.dp)
            ) {
                IconButton(
                    onClick = { controller.undo() },
                    enabled = enabled && controller.canUndo,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = "撤销",
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { controller.redo() },
                    enabled = enabled && controller.canRedo,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Redo,
                        contentDescription = "重做",
                        modifier = Modifier.size(18.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f),
                        border = BorderStroke(
                            0.5.dp,
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .clickable(enabled = enabled, onClick = onFormatJson)
                    ) {
                        Text(
                            text = "格式化",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp
                            ),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }

                    val quickSnippets = listOf(
                        "\"\"" to ("\"" to "\""),
                        "\"k\": \"\"" to ("\"" to "\": \"\""),
                        "{}" to ("{" to "}"),
                        "[]" to ("[" to "]"),
                        ":" to (": " to ""),
                        "," to ("," to ""),
                        "true" to ("true" to ""),
                        "false" to ("false" to ""),
                        "null" to ("null" to ""),
                        "Tab" to ("\t" to "")
                    )
                    quickSnippets.forEach { (label, pair) ->
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                0.5.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .clickable(enabled = enabled) {
                                    controller.insertOrWrap(pair.first, pair.second)
                                }
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = ThbCodeFontFamily,
                                    fontSize = 12.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                EditorDockedModeSwitcher(
                    enabled = enabled,
                    hasUnsavedChanges = hasUnsavedChanges,
                    onSelectMode = onSelectMode,
                    documentMode = EditorDocumentMode.JSON
                )
            }
        }
    }
}
