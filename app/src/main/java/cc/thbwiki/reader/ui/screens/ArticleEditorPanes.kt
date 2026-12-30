package cc.thbwiki.reader.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.editor.ActiveParserFunctionContext
import cc.thbwiki.reader.data.editor.ArticleEditRequest
import cc.thbwiki.reader.data.editor.CategorySuggestion
import cc.thbwiki.reader.data.editor.CursorSectionMatch
import cc.thbwiki.reader.data.editor.EditorCompletionItem
import cc.thbwiki.reader.data.editor.EditorPreviewResult
import cc.thbwiki.reader.data.editor.ParserFunctionDocStatus
import cc.thbwiki.reader.data.editor.TemplateCallSemanticSummary
import cc.thbwiki.reader.data.editor.TemplateCompletionCandidate
import cc.thbwiki.reader.data.editor.ThbActiveFormAssist
import cc.thbwiki.reader.data.editor.ThbResolvedSuggestion
import cc.thbwiki.reader.data.editor.WikiLinkSuggestion
import cc.thbwiki.reader.data.editor.WikitextCursorContext
import cc.thbwiki.reader.data.editor.findPreviewBlockIndexForSection
import cc.thbwiki.reader.data.parser.WikiDslParsers
import cc.thbwiki.reader.ui.components.DialogueReaderContent
import cc.thbwiki.reader.ui.components.LyricsReaderContent
import cc.thbwiki.reader.ui.components.OmakeReaderContent
import cc.thbwiki.reader.ui.components.WikiBlockView
import cc.thbwiki.reader.ui.components.editor.EditorAccessoryMode
import cc.thbwiki.reader.ui.components.editor.EditorCompletionStrip
import cc.thbwiki.reader.ui.components.editor.EditorDockedModeSwitcher
import cc.thbwiki.reader.ui.components.editor.EditorHexColorInlineChip
import cc.thbwiki.reader.ui.components.editor.EditorParserFunctionInlineChip
import cc.thbwiki.reader.ui.components.editor.EditorTemplateInlineChip
import cc.thbwiki.reader.ui.components.editor.EditorViewMode
import cc.thbwiki.reader.ui.components.editor.PreviewDiagnosticsCard
import cc.thbwiki.reader.ui.components.editor.WikitextEditorController
import cc.thbwiki.reader.ui.components.editor.resolveEditorAccessoryMode
import cc.thbwiki.reader.ui.components.editor.shouldShowTemplateSemanticChip
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import java.util.Locale
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

private data class QuickWikitextSnippet(
    val label: String,
    val description: String,
    val prefix: String,
    val suffix: String = ""
)

private val QuickWikitextSnippets = listOf(
    QuickWikitextSnippet("[[ ]]", "插入内部链接", "[[", "]]"),
    QuickWikitextSnippet("{{ }}", "插入模板调用", "{{", "}}"),
    QuickWikitextSnippet("|", "插入参数分隔符", "|"),
    QuickWikitextSnippet("=", "插入等号", "="),
    QuickWikitextSnippet("'''", "粗体强调", "'''", "'''"),
    QuickWikitextSnippet("''", "斜体", "''", "''"),
    QuickWikitextSnippet("<s>", "删除线", "<s>", "</s>"),
    QuickWikitextSnippet("<ref>", "插入参考注释", "<ref>", "</ref>"),
    QuickWikitextSnippet("<!-- -->", "插入隐藏注释", "<!-- ", " -->")
)

/**
 * Single fixed-height bottom docked accessory bar (Zero Layout Shift across all cursor states).
 *
 * Designed with crisp code-editor restraint:
 * 1. Compact single-line auto-completion chips (long-press WikiLink/File/Category to jump directly).
 * 2. Quick template enum value chips when cursor sits inside an analyzed parameter value.
 * 3. High-frequency monospace Wikitext keys, Undo/Redo, optional verified template-param semantic
 *    chip (never shown for selections or non-existent templates), hex color swatch, and power tools.
 * 4. Pinned trailing [EditorDockedModeSwitcher] (Preview / Diff) so mode switching never obscures text.
 */
@Composable
internal fun EditorDockedAccessoryBar(
    controller: WikitextEditorController,
    enabled: Boolean,
    hasUnsavedChanges: Boolean,
    activeFoldCount: Int,
    isTextSelected: Boolean,
    isComposingIme: Boolean,
    activeCursorContext: WikitextCursorContext?,
    completionItems: List<EditorCompletionItem>,
    isLoadingCompletions: Boolean,
    activeTemplateSummary: TemplateCallSemanticSummary?,
    activeFormAssist: ThbActiveFormAssist? = null,
    activeParserFunctionContext: ActiveParserFunctionContext? = null,
    parserFunctionDocStatus: ParserFunctionDocStatus = ParserFunctionDocStatus(),
    hexColorAtCursor: Triple<Int, Int, String>?,
    userForcedSymbols: Boolean,
    onToggleForceSymbols: (Boolean) -> Unit,
    onSelectCompletion: (WikitextCursorContext, EditorCompletionItem) -> Unit,
    onLongClickTemplateCompletion: (TemplateCompletionCandidate) -> Unit,
    onLongClickLinkCompletion: (WikiLinkSuggestion) -> Unit,
    onLongClickCategoryCompletion: (CategorySuggestion) -> Unit,
    onLongClickParserFunctionCompletion: (EditorCompletionItem.ParserFunctionItem) -> Unit = {},
    onInsertEnumValue: (String) -> Unit,
    onSelectFormSuggestion: (ThbResolvedSuggestion) -> Unit = {},
    onOpenEditHintDialog: () -> Unit = {},
    onOpenBoilerplateSheet: () -> Unit = {},
    onOpenTemplateSemanticSheet: () -> Unit,
    onOpenParserFunctionDocSheet: () -> Unit = {},
    onSelectMode: (EditorViewMode) -> Unit,
    onFoldAllRefs: () -> Unit,
    onUnfoldAll: () -> Unit,
    onOpenOutlineAndFold: () -> Unit,
    onOpenColorPicker: (Triple<Int, Int, String>?) -> Unit,
    onOpenEditTools: () -> Unit,
    onOpenExpandTemplates: () -> Unit,
    onOpenSmwDebug: () -> Unit,
    onLaunchImageUpload: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val fontScaleFactor = LocalDensity.current.fontScale.coerceIn(1f, 1.35f)
    val dockRowHeight = 42.dp * fontScaleFactor

    val hasActiveCompletion = activeCursorContext != null && (isLoadingCompletions || completionItems.isNotEmpty())
    val showTemplateChip = shouldShowTemplateSemanticChip(
        summary = activeTemplateSummary,
        isTextSelected = isTextSelected,
        isEditingTemplateParam = activeCursorContext is WikitextCursorContext.TemplateParam
    )
    val activeEnumValues = remember(activeTemplateSummary, isTextSelected) {
        val summary = activeTemplateSummary
        if (!isTextSelected && summary != null && summary.report != null && summary.context.cursorInValue) {
            summary.activeParamMeta?.enumValues.orEmpty()
        } else {
            emptyList()
        }
    }
    val formValueSuggestions = remember(activeFormAssist, isTextSelected) {
        if (!isTextSelected && activeFormAssist != null) {
            activeFormAssist.valueSuggestions
        } else {
            emptyList()
        }
    }
    val hasActiveTemplateEnums = activeEnumValues.isNotEmpty() || formValueSuggestions.isNotEmpty()
    val hasActiveParamHint = !isTextSelected && activeFormAssist?.activeParamHint != null
    val accessoryMode = resolveEditorAccessoryMode(
        hasActiveCompletion = hasActiveCompletion,
        hasActiveTemplateEnums = hasActiveTemplateEnums,
        userForcedSymbols = userForcedSymbols
    )
    val fadeSpec = if (reduceMotion) snap<Float>() else tween<Float>(durationMillis = 80)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(
                thickness = 0.6.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(dockRowHeight)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedContent(
                    targetState = accessoryMode,
                    transitionSpec = {
                        fadeIn(animationSpec = fadeSpec) togetherWith fadeOut(animationSpec = fadeSpec)
                    },
                    label = "editorDockedAccessoryContent",
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) { mode ->
                    when (mode) {
                        EditorAccessoryMode.COMPLETION -> {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                QuickActionIconPill(
                                    icon = Icons.Rounded.Keyboard,
                                    contentDescription = "切换至快捷符号与撤销",
                                    enabled = enabled,
                                    onClick = { onToggleForceSymbols(true) }
                                )
                                EditorCompletionStrip(
                                    context = activeCursorContext,
                                    items = completionItems,
                                    isLoading = isLoadingCompletions,
                                    enabled = enabled && !isComposingIme,
                                    onSelectItem = onSelectCompletion,
                                    onLongClickTemplate = onLongClickTemplateCompletion,
                                    onLongClickParam = if (showTemplateChip) {
                                        onOpenTemplateSemanticSheet
                                    } else {
                                        null
                                    },
                                    onLongClickLink = onLongClickLinkCompletion,
                                    onLongClickCategory = onLongClickCategoryCompletion,
                                    onLongClickParserFunction = onLongClickParserFunctionCompletion,
                                    leadingHeader = when {
                                        showTemplateChip && activeTemplateSummary != null -> {
                                            {
                                                EditorTemplateInlineChip(
                                                    summary = activeTemplateSummary,
                                                    enabled = enabled,
                                                    compactLabelOnly = true,
                                                    onClick = onOpenTemplateSemanticSheet
                                                )
                                            }
                                        }
                                        !isTextSelected && activeParserFunctionContext != null -> {
                                            {
                                                EditorParserFunctionInlineChip(
                                                    context = activeParserFunctionContext,
                                                    docStatus = parserFunctionDocStatus,
                                                    enabled = enabled,
                                                    compactLabelOnly = true,
                                                    onClick = onOpenParserFunctionDocSheet
                                                )
                                            }
                                        }
                                        else -> null
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        EditorAccessoryMode.TEMPLATE_ENUMS -> {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                QuickActionIconPill(
                                    icon = Icons.Rounded.Keyboard,
                                    contentDescription = "切换至快捷符号与撤销",
                                    enabled = enabled,
                                    onClick = { onToggleForceSymbols(true) }
                                )
                                LazyRow(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    contentPadding = PaddingValues(horizontal = 5.dp),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (showTemplateChip && activeTemplateSummary != null) {
                                        item(key = "enum_tpl_badge") {
                                            EditorTemplateInlineChip(
                                                summary = activeTemplateSummary,
                                                enabled = enabled,
                                                compactLabelOnly = false,
                                                onClick = onOpenTemplateSemanticSheet
                                            )
                                        }
                                    }
                                    if (hasActiveParamHint) {
                                        item(key = "enum_edit_hint_badge") {
                                            Surface(
                                                onClick = onOpenEditHintDialog,
                                                enabled = enabled,
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                modifier = Modifier.heightIn(min = 30.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Info,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Text(
                                                        text = "提示",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    items(
                                        items = formValueSuggestions.take(14),
                                        key = { "form_sug_${it.displayLabel}_${it.insertText}" }
                                    ) { suggestion ->
                                        Surface(
                                            onClick = { onSelectFormSuggestion(suggestion) },
                                            enabled = enabled && !isComposingIme,
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                            border = BorderStroke(
                                                0.6.dp,
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                            ),
                                            modifier = Modifier.heightIn(min = 30.dp)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Text(
                                                    text = suggestion.displayLabel,
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontFamily = ThbCodeFontFamily,
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                    val formInsertedSet = formValueSuggestions.mapTo(HashSet()) { it.insertText }
                                    items(
                                        items = activeEnumValues.filterNot { it in formInsertedSet }.take(12),
                                        key = { "enum_$it" }
                                    ) { enumVal ->
                                        Surface(
                                            onClick = { onInsertEnumValue(enumVal) },
                                            enabled = enabled && !isComposingIme,
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                            border = BorderStroke(
                                                0.6.dp,
                                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)
                                            ),
                                            modifier = Modifier.heightIn(min = 30.dp)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Text(
                                                    text = enumVal,
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontFamily = ThbCodeFontFamily,
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        EditorAccessoryMode.SYMBOLS -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                QuickActionIconPill(
                                    icon = Icons.AutoMirrored.Rounded.Undo,
                                    contentDescription = "撤销",
                                    enabled = enabled && controller.canUndo,
                                    onClick = { controller.undo() }
                                )
                                QuickActionIconPill(
                                    icon = Icons.AutoMirrored.Rounded.Redo,
                                    contentDescription = "重做",
                                    enabled = enabled && controller.canRedo,
                                    onClick = { controller.redo() }
                                )
                                VerticalDivider(
                                    thickness = 0.7.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                                    modifier = Modifier
                                        .height(18.dp)
                                        .padding(horizontal = 1.dp)
                                )

                                // Return to completion/enum chips if user toggled to symbols mid-context
                                if (hasActiveCompletion || hasActiveTemplateEnums) {
                                    Surface(
                                        onClick = { onToggleForceSymbols(false) },
                                        enabled = enabled,
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.heightIn(min = 30.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.AutoAwesome,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = if (hasActiveCompletion) {
                                                    if (completionItems.isNotEmpty()) "补全(${completionItems.size})" else "补全"
                                                } else {
                                                    "可选值"
                                                },
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }

                                // Verified template parameter semantic chip ONLY (never on selection or non-existent templates)
                                if (showTemplateChip && activeTemplateSummary != null) {
                                    EditorTemplateInlineChip(
                                        summary = activeTemplateSummary,
                                        enabled = enabled,
                                        compactLabelOnly = false,
                                        onClick = onOpenTemplateSemanticSheet
                                    )
                                }

                                // Active parser function usage chip (shows active param slot + opens local doc sheet)
                                if (!isTextSelected && activeParserFunctionContext != null) {
                                    EditorParserFunctionInlineChip(
                                        context = activeParserFunctionContext,
                                        docStatus = parserFunctionDocStatus,
                                        enabled = enabled,
                                        compactLabelOnly = false,
                                        onClick = onOpenParserFunctionDocSheet
                                    )
                                }

                                // Official THBWiki Form Edit Extension parameter hint pill
                                if (hasActiveParamHint) {
                                    QuickPowerToolPill(
                                        icon = Icons.Rounded.Info,
                                        label = "提示",
                                        enabled = enabled,
                                        onClick = onOpenEditHintDialog
                                    )
                                }

                                // Inline hex color swatch trigger
                                if (hexColorAtCursor != null && !isTextSelected) {
                                    EditorHexColorInlineChip(
                                        hexColor = hexColorAtCursor,
                                        enabled = enabled,
                                        onClick = { onOpenColorPicker(hexColorAtCursor) }
                                    )
                                }

                                QuickWikitextSnippets.forEach { snippet ->
                                    Surface(
                                        onClick = { controller.insertOrWrap(snippet.prefix, snippet.suffix) },
                                        enabled = enabled,
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(
                                            0.6.dp,
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                        ),
                                        modifier = Modifier.heightIn(min = 30.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = snippet.label,
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontFamily = ThbCodeFontFamily,
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }

                                // Heading level formatting keys (`H2` / `H3`)
                                listOf(2 to "H2", 3 to "H3").forEach { (level, label) ->
                                    Surface(
                                        onClick = { controller.toggleHeadingLevelAtCursor(level) },
                                        enabled = enabled,
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(
                                            0.6.dp,
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                        ),
                                        modifier = Modifier.heightIn(min = 30.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontFamily = ThbCodeFontFamily,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }

                                VerticalDivider(
                                    thickness = 0.7.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                                    modifier = Modifier
                                        .height(18.dp)
                                        .padding(horizontal = 1.dp)
                                )
                                QuickPowerToolPill(
                                    icon = if (activeFoldCount > 0) Icons.Rounded.UnfoldMore else Icons.Rounded.UnfoldLess,
                                    label = if (activeFoldCount > 0) "展开($activeFoldCount)" else "折<ref>",
                                    enabled = enabled,
                                    onClick = if (activeFoldCount > 0) onUnfoldAll else onFoldAllRefs
                                )
                                QuickPowerToolPill(
                                    icon = Icons.Rounded.Description,
                                    label = "样板",
                                    enabled = enabled,
                                    onClick = onOpenBoilerplateSheet
                                )
                                QuickPowerToolPill(
                                    icon = Icons.AutoMirrored.Rounded.FormatListBulleted,
                                    label = "大纲",
                                    enabled = enabled,
                                    onClick = onOpenOutlineAndFold
                                )
                                QuickPowerToolPill(
                                    icon = Icons.Rounded.Palette,
                                    label = "色值",
                                    enabled = enabled,
                                    onClick = { onOpenColorPicker(hexColorAtCursor) }
                                )
                                QuickPowerToolPill(
                                    icon = Icons.Rounded.MoreHoriz,
                                    label = "更多",
                                    enabled = enabled,
                                    onClick = onOpenEditTools
                                )
                                QuickPowerToolPill(
                                    icon = Icons.Rounded.AddPhotoAlternate,
                                    label = "传图",
                                    enabled = enabled,
                                    onClick = onLaunchImageUpload
                                )
                                QuickPowerToolPill(
                                    icon = Icons.Rounded.AutoFixHigh,
                                    label = "展开模板",
                                    enabled = enabled,
                                    onClick = onOpenExpandTemplates
                                )
                                QuickPowerToolPill(
                                    icon = Icons.Rounded.DataObject,
                                    label = "SMW",
                                    enabled = enabled,
                                    onClick = onOpenSmwDebug
                                )
                            }
                        }
                    }
                }

                // Pinned right mode switcher (Preview / Diff) — never scrolls away, never covers code
                EditorDockedModeSwitcher(
                    enabled = enabled,
                    hasUnsavedChanges = hasUnsavedChanges,
                    onSelectMode = onSelectMode,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun QuickPowerToolPill(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.heightIn(min = 30.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun QuickActionIconPill(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(6.dp),
        color = if (enabled) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f)
        },
        border = BorderStroke(
            0.6.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (enabled) 0.55f else 0.25f)
        ),
        modifier = Modifier.size(30.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.34f)
                },
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
internal fun EditorNativePreviewPane(
    title: String,
    wikitext: String,
    previewResult: EditorPreviewResult?,
    isLoading: Boolean,
    errorMessage: String?,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    isFullPageEditing: Boolean,
    singleSectionPreviewOnly: Boolean,
    singleSectionScopeLabel: String?,
    cursorSectionMatch: CursorSectionMatch?,
    previewScrollToken: Int,
    onToggleSingleSectionPreview: (Boolean) -> Unit,
    onToggleHeimu: (String) -> Unit,
    onRefreshPreview: () -> Unit,
    onFootnoteClick: (String) -> Unit,
    onLinkNotice: (String) -> Unit
) {
    val reduceMotion = LocalThbReduceMotion.current
    val listState = rememberLazyListState()
    val dslDialogue = remember(title, wikitext, singleSectionPreviewOnly) {
        if (!singleSectionPreviewOnly && WikiDslParsers.isDialogueDslPage(title, wikitext)) {
            WikiDslParsers.parseDialogue(title, wikitext)
        } else null
    }
    val dslLyrics = remember(title, wikitext, singleSectionPreviewOnly) {
        if (!singleSectionPreviewOnly && dslDialogue == null && WikiDslParsers.isLyricsDslPage(title, wikitext)) {
            WikiDslParsers.parseLyrics(title, wikitext)
        } else null
    }
    val dslOmake = remember(title, wikitext, singleSectionPreviewOnly) {
        if (!singleSectionPreviewOnly && dslDialogue == null && dslLyrics == null && WikiDslParsers.isOmakeDslPage(title, wikitext)) {
            WikiDslParsers.parseOmake(title, wikitext)
        } else null
    }

    val hasDiagnosticsCard = previewResult?.diagnostics?.hasDiagnostics == true
    val hasErrorCard = !errorMessage.isNullOrBlank()

    // Auto-scroll to the heading enclosing the editor cursor when switching to Preview
    LaunchedEffect(previewResult, cursorSectionMatch, previewScrollToken, singleSectionPreviewOnly) {
        if (singleSectionPreviewOnly) return@LaunchedEffect
        val match = cursorSectionMatch ?: return@LaunchedEffect
        val blocks = previewResult?.blocks ?: return@LaunchedEffect
        val blockIdx = findPreviewBlockIndexForSection(blocks, match) ?: return@LaunchedEffect
        val headerItemCount = 1 + (if (hasDiagnosticsCard) 1 else 0) + (if (hasErrorCard) 1 else 0)
        val targetItemIndex = headerItemCount + blockIdx
        if (reduceMotion) {
            listState.scrollToItem(targetItemIndex)
        } else {
            listState.animateScrollToItem(targetItemIndex)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "preview_toolbar") {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 10.dp, top = 4.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Preview,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (singleSectionPreviewOnly && !singleSectionScopeLabel.isNullOrBlank()) {
                                "单节 · $singleSectionScopeLabel"
                            } else {
                                "预览"
                            },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        AssistChip(
                            onClick = onRefreshPreview,
                            enabled = !isLoading,
                            label = { Text("刷新") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                    if (isFullPageEditing) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = singleSectionPreviewOnly,
                                onClick = { onToggleSingleSectionPreview(!singleSectionPreviewOnly) },
                                label = {
                                    Text(
                                        text = "当前章节",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.height(30.dp)
                            )
                            if (!singleSectionPreviewOnly && cursorSectionMatch != null) {
                                Text(
                                    text = cursorSectionMatch.headingText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (hasDiagnosticsCard) {
            val diag = previewResult!!.diagnostics
            item(key = "preview_diagnostics") {
                PreviewDiagnosticsCard(
                    diagnostics = diag,
                    onRedLinkClick = { target -> onLinkNotice("红链词条：$target") },
                    onCategoryClick = { cat -> onLinkNotice("生效分类：$cat") }
                )
            }
        }

        if (hasErrorCard) {
            item(key = "preview_error") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "实时预览请求失败",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        FilledTonalButton(
                            onClick = onRefreshPreview,
                            shape = CircleShape
                        ) {
                            Text("重试预览")
                        }
                    }
                }
            }
        }

        when {
            dslDialogue != null -> {
                item(key = "preview_dsl_dialogue") {
                    DialogueReaderContent(doc = dslDialogue, fontScale = fontScale)
                }
            }

            dslLyrics != null -> {
                item(key = "preview_dsl_lyrics") {
                    LyricsReaderContent(doc = dslLyrics, fontScale = fontScale)
                }
            }

            dslOmake != null -> {
                item(key = "preview_dsl_omake") {
                    OmakeReaderContent(doc = dslOmake, fontScale = fontScale)
                }
            }

            previewResult != null && previewResult.blocks.isNotEmpty() -> {
                itemsIndexed(
                    items = previewResult.blocks,
                    key = { idx, _ -> "preview_blk_$idx" },
                    contentType = { _, blk -> blk::class }
                ) { _, block ->
                    WikiBlockView(
                        block = block,
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onLinkNotice,
                        onRedLinkClick = { target -> onLinkNotice("待创建词条：$target") },
                        onExternalLinkClick = onLinkNotice,
                        onFootnoteClick = onFootnoteClick,
                        onImageClick = { img -> onLinkNotice("图片预览：${img.caption.ifBlank { img.fullUrl }}") }
                    )
                }
            }

            !isLoading && errorMessage.isNullOrBlank() -> {
                item(key = "preview_empty") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (wikitext.isBlank()) "暂无内容" else "暂无可预览内容",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun EditorSlimStatusBar(
    charCount: Int,
    lineCount: Int,
    utf8Bytes: Int,
    cursorLine: Int,
    cursorColumn: Int,
    diagnosticCount: Int = 0,
    errorDiagnosticCount: Int = 0,
    editSummary: String,
    draftSaved: Boolean,
    searchActive: Boolean = false,
    enabled: Boolean,
    onClickStatsAndDiagnostics: () -> Unit,
    onClickSearch: () -> Unit = {},
    onClickSummary: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.5f))
            .padding(horizontal = 14.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Calm document telemetry (never color-washed with error orange/red)
        Text(
            text = "${charCount}字 · ${lineCount}行 · ${formatEditorByteSize(utf8Bytes)} · $cursorLine:$cursorColumn",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontFamily = ThbCodeFontFamily
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .clip(CircleShape)
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = "查看文档统计与诊断",
                    onClick = onClickStatsAndDiagnostics
                )
                .padding(horizontal = 4.dp, vertical = 2.dp)
        )

        // Quiet semantic dot badge only for diagnostics (tappable to inspect & jump)
        if (diagnosticCount > 0) {
            val hasErrors = errorDiagnosticCount > 0
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClickLabel = "查看 $diagnosticCount 项编辑器提示",
                        onClick = onClickStatsAndDiagnostics
                    )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (hasErrors) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.tertiary
                            )
                    )
                    Text(
                        text = if (hasErrors) "${errorDiagnosticCount}错/${diagnosticCount}" else "${diagnosticCount}提示",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp,
                            fontFamily = ThbCodeFontFamily,
                            fontWeight = FontWeight.Medium
                        ),
                        color = if (hasErrors) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Compact find icon button
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(
                    if (searchActive) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f)
                )
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = "查找",
                    onClick = onClickSearch
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "查找",
                tint = if (searchActive) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(14.dp)
            )
        }

        // Restrained summary entry pill
        val summaryLabel = when {
            editSummary.isNotBlank() -> "摘要：$editSummary"
            else -> "摘要"
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .widthIn(max = 136.dp)
                .clip(CircleShape)
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = "填写编辑摘要",
                    onClick = onClickSummary
                )
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            if (draftSaved) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
            Text(
                text = summaryLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = if (editSummary.isNotBlank()) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (editSummary.isNotBlank()) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal fun compactScopeBadgeLabel(request: ArticleEditRequest): String = when {
    request.isCreateNewPage -> "新建页面"
    request.isFullPage -> "整页编辑"
    request.section == "0" -> "导语（第 0 节）"
    !request.sectionTitle.isNullOrBlank() -> "§${request.section} ${request.sectionTitle}"
    else -> "第 ${request.section} 节"
}

@Composable
internal fun EditorLoadErrorView(
    errorText: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(MaterialShapes.SoftBurst.toShape())
                    .background(MaterialTheme.colorScheme.errorContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                color = MaterialTheme.colorScheme.onSurface
            )
            FilledTonalButton(
                onClick = onRetry,
                shape = CircleShape
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("重新加载源码")
            }
        }
    }
}

internal fun formatEditorByteSize(bytes: Int): String = when {
    bytes < 1024 -> "${bytes} B"
    bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
    else -> String.format(Locale.US, "%.2f MB", bytes / (1024f * 1024f))
}

internal fun copyEditorTextToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
