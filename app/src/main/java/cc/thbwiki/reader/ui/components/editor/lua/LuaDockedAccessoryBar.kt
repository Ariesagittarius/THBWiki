package cc.thbwiki.reader.ui.components.editor.lua

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.lua.analysis.LuaModuleAnalysisReport
import cc.thbwiki.reader.ui.components.editor.EditorDockedModeSwitcher
import cc.thbwiki.reader.ui.components.editor.EditorViewMode
import cc.thbwiki.reader.ui.components.editor.WikitextEditorController
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Dedicated fixed-height docked bottom bar for Scribunto Lua module editing.
 * Switches smoothly between live Scribunto/AST symbol completion chips and Lua quick-insert symbols.
 */
@Composable
fun LuaDockedAccessoryBar(
    controller: WikitextEditorController,
    astReport: LuaModuleAnalysisReport?,
    enabled: Boolean,
    hasUnsavedChanges: Boolean,
    onSelectMode: (EditorViewMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val snap = controller.cursorSnapshot
    val (replaceStart, suggestions) = remember(snap.text, snap.cursorOffset, astReport) {
        if (snap.isComposingIme) {
            snap.cursorOffset to emptyList()
        } else {
            ScribuntoApiCatalog.suggestForCursor(
                source = snap.text,
                cursorOffset = snap.cursorOffset,
                localSymbols = astReport?.localSymbols.orEmpty(),
                exportedFunctions = astReport?.exportedFunctions?.map { it.name }.orEmpty(),
                exportTableName = astReport?.exportedTableName
            )
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
    ) {
        androidx.compose.foundation.layout.Column(modifier = Modifier.fillMaxWidth()) {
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
                    if (suggestions.isNotEmpty()) {
                        suggestions.forEach { entry ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                border = BorderStroke(
                                    0.6.dp,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = enabled) {
                                        val insert = entry.insertText
                                        val cursorInInsert = when {
                                            insert.endsWith("()") -> insert.length - 1
                                            insert.endsWith("''") -> insert.length - 1
                                            insert.endsWith("('')") -> insert.length - 2
                                            insert.endsWith("['']") -> insert.length - 2
                                            else -> insert.length
                                        }
                                        controller.applyCompletionReplacement(
                                            replaceStart = replaceStart,
                                            replaceEnd = snap.cursorOffset,
                                            insertion = insert,
                                            cursorOffsetInInsertion = cursorInInsert
                                        )
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = entry.symbol,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = ThbCodeFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 11.5.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = entry.summary,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    } else {
                        val quickSnippets = listOf(
                            "local" to ("local " to ""),
                            "fn" to ("function " to "()\n    \nend"),
                            "if" to ("if " to " then\n    \nend"),
                            "args" to ("frame.args['" to "']"),
                            "mw.log" to ("mw.log(" to ")"),
                            "--" to ("-- " to ""),
                            "Tab" to ("    " to ""),
                            "{}" to ("{" to "}"),
                            "[]" to ("[" to "]"),
                            "()" to ("(" to ")")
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
                }

                EditorDockedModeSwitcher(
                    enabled = enabled,
                    hasUnsavedChanges = hasUnsavedChanges,
                    onSelectMode = onSelectMode,
                    isLuaMode = true
                )
            }
        }
    }
}
