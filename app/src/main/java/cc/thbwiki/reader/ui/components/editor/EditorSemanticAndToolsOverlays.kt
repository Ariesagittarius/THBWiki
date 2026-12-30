package cc.thbwiki.reader.ui.components.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.editor.FoldedRegionEntry
import cc.thbwiki.reader.data.editor.LocalEditorPreferences
import cc.thbwiki.reader.data.editor.TemplateCallSemanticSummary
import cc.thbwiki.reader.data.editor.WikitextBlockKind
import cc.thbwiki.reader.data.editor.WikitextFoldableBlock
import cc.thbwiki.reader.data.editor.WikitextJumpKind
import cc.thbwiki.reader.data.editor.WikitextJumpTarget
import cc.thbwiki.reader.data.template.InspectedTemplateParam
import cc.thbwiki.reader.data.template.TemplateInferenceConfidence
import cc.thbwiki.reader.data.template.TemplateParamNecessity
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticRegion
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Lightweight translucent floating sticky-scope capsule overlaid on top of the editor canvas
 * (occupies zero layout height, eliminating viewport layout shift during scrolling).
 * Tapping a scope jumps smoothly to its header line.
 */
@Composable
fun EditorStickyScopeBar(
    scopes: List<WikitextFoldableBlock>,
    onJumpToLine: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (scopes.isEmpty()) return
    val displayScopes = scopes.takeLast(2)
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier.heightIn(min = 24.dp)
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 9.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.PushPin,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(12.dp)
            )
            displayScopes.forEachIndexed { idx, scope ->
                if (idx > 0) {
                    Text(
                        text = "›",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = when (scope.kind) {
                        WikitextBlockKind.SECTION -> "§ ${scope.title}"
                        WikitextBlockKind.TEMPLATE -> "{{${scope.title}}}"
                        WikitextBlockKind.TABLE -> "{| 表格"
                        WikitextBlockKind.REF -> "<ref>"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = ThbCodeFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 148.dp)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "跳转到 ${scope.title}"
                        ) { onJumpToLine(scope.startLine) }
                        .padding(horizontal = 3.dp, vertical = 1.dp)
                )
            }
        }
    }
}

/**
 * Lightweight translucent floating fold pill overlaid on the editor canvas whenever one or more
 * regions are folded (zero layout shift), offering 1-tap expansion of the fold under cursor or all.
 */
@Composable
fun EditorActiveFoldStrip(
    activeFoldCount: Int,
    foldAtCursor: FoldedRegionEntry?,
    onUnfoldSingle: (Int) -> Unit,
    onUnfoldAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (activeFoldCount <= 0) return
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier.heightIn(min = 24.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.UnfoldLess,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = "已折 $activeFoldCount",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp
                ),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                softWrap = false
            )
            if (foldAtCursor != null) {
                Text(
                    text = "展开当前",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { onUnfoldSingle(foldAtCursor.id) }
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
            Text(
                text = "展开全部",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                ),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { onUnfoldAll() }
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            )
        }
    }
}

/**
 * Determines whether the compact template semantic chip should appear inside the docked bar.
 *
 * Guards against the real-device mismatch issues:
 * - Never shows when text is selected (e.g., selecting prose inside `{{fact|...}}`).
 * - Never shows for templates whose page/report does not exist on the wiki (`report == null`).
 * - Only shows for templates with real analyzed parameters or warnings when actually editing
 *   template parameters (not body prose inside positional wrappers).
 */
internal fun shouldShowTemplateSemanticChip(
    summary: TemplateCallSemanticSummary?,
    isTextSelected: Boolean,
    isEditingTemplateParam: Boolean
): Boolean {
    if (isTextSelected || summary == null) return false
    val report = summary.report ?: return false
    if (report.params.isEmpty() && !summary.hasWarnings) return false
    val activeParam = summary.context.activeParam
    return isEditingTemplateParam ||
        summary.hasWarnings ||
        (activeParam != null && !activeParam.isPositional)
}

/**
 * Compact single-line inline pill hosted inside the fixed-height docked accessory bar when the
 * cursor is actively editing parameters of an existing analyzed `{{模板}}` call.
 */
@Composable
fun EditorTemplateInlineChip(
    summary: TemplateCallSemanticSummary,
    enabled: Boolean,
    compactLabelOnly: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasError = summary.missingRequired.isNotEmpty() || summary.duplicateKeys.isNotEmpty()
    val hasWarning = summary.deprecatedUsed.isNotEmpty()
    val container = when {
        hasError -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val content = when {
        hasError -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val labelText = remember(summary, compactLabelOnly) {
        buildCompactTemplateInlineLabel(summary, compactLabelOnly)
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(6.dp),
        color = container,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = modifier.heightIn(min = 30.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            if (summary.isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    strokeWidth = 1.5.dp,
                    color = content
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = if (hasError) content else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = ThbCodeFontFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = if (compactLabelOnly) 116.dp else 180.dp)
            )
            if (hasError || hasWarning) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(
                            if (hasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
                        )
                )
            }
        }
    }
}

internal fun buildCompactTemplateInlineLabel(
    summary: TemplateCallSemanticSummary,
    compactLabelOnly: Boolean
): String {
    val tpl = "{{${summary.context.templateName}}}"
    if (compactLabelOnly) return tpl
    val alertSuffix = when {
        summary.missingRequired.isNotEmpty() -> "缺${summary.missingRequired.size}必填"
        summary.duplicateKeys.isNotEmpty() -> "重复参数"
        summary.deprecatedUsed.isNotEmpty() -> "含废弃"
        else -> null
    }
    if (alertSuffix != null) return "$tpl · $alertSuffix"
    val activeMeta = summary.activeParamMeta
    if (activeMeta != null) {
        val typeHint = activeMeta.primaryTypeHint?.label
        return if (!typeHint.isNullOrBlank()) {
            "$tpl · ${activeMeta.name}:$typeHint"
        } else {
            "$tpl · ${activeMeta.name}"
        }
    }
    return tpl
}

/**
 * Compact floating overlay pill shown ONLY when the user explicitly long-presses or selects a
 * `[[...]]` internal link (including MediaWiki relative subpages `/子页` and `../兄弟页`) in the
 * editor canvas. Occupies zero layout height and never interferes with native text selection.
 */
@Composable
fun EditorLinkLongPressPill(
    jumpTarget: WikitextJumpTarget,
    enabled: Boolean,
    onJump: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
        shadowElevation = 2.dp,
        modifier = modifier.heightIn(min = 32.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClickLabel = "跳转到 ${jumpTarget.displayLabel}",
                        onClick = onJump
                    )
                    .padding(horizontal = 2.dp, vertical = 2.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = jumpTarget.displayLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = ThbCodeFontFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 200.dp)
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "关闭跳转提示",
                        onClick = onDismiss
                    )
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

/**
 * Compact single-line `#RRGGBB` swatch pill hosted inside the fixed-height docked accessory bar.
 */
@Composable
fun EditorHexColorInlineChip(
    hexColor: Triple<Int, Int, String>,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val argb = WikitextColorUtils.parseHexColorArgb(hexColor.third) ?: return
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = modifier.heightIn(min = 30.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(11.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(argb))
                    .border(0.6.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(3.dp))
            )
            Text(
                text = hexColor.third,
                style = MaterialTheme.typography.labelSmall.copy(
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

/**
 * Full on-demand MD3E [ModalBottomSheet] displaying live template static analysis (`signatureHelp`
 * / `hover` / `inlayHints`), missing required & suggested parameters, enum options, and inspector
 * jump actions without pushing the Sora Editor viewport during typing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorTemplateSemanticSheet(
    summary: TemplateCallSemanticSummary,
    enabled: Boolean,
    onInsertMissingParam: (InspectedTemplateParam) -> Unit,
    onInsertEnumValue: (String) -> Unit,
    onOpenTemplateInspector: (String) -> Unit,
    onOpenTemplatePage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header row: template name + inspector/page actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "{{${summary.context.templateName}}}",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = ThbCodeFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (summary.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                }
            }

            // Only expose template page / inspector buttons when the template exists on the wiki
            if (summary.report != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            onOpenTemplateInspector(summary.context.templateName)
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("模板参数分析", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenTemplatePage("Template:${summary.context.templateName}")
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("模板页", maxLines = 1, softWrap = false)
                    }
                }
            }

            // Missing required / duplicate / deprecated alerts
            if (summary.missingRequired.isNotEmpty() || summary.duplicateKeys.isNotEmpty() || summary.deprecatedUsed.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (summary.missingRequired.isNotEmpty()) {
                        Text(
                            text = "缺少必填参数（点击插入）",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.error
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            summary.missingRequired.forEach { req ->
                                Surface(
                                    onClick = {
                                        onInsertMissingParam(req)
                                        onDismiss()
                                    },
                                    enabled = enabled,
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Text(
                                        text = "+ ${req.name}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = ThbCodeFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (summary.duplicateKeys.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "重复参数：${summary.duplicateKeys.joinToString("、")}",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    if (summary.deprecatedUsed.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "使用了已废弃参数：${summary.deprecatedUsed.joinToString("、") { it.provided.rawKey }}",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // Active parameter detailed card
            summary.activeParamMeta?.let { meta ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = meta.name,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = ThbCodeFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${meta.necessity.label}·${meta.necessityConfidence.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (meta.necessity == TemplateParamNecessity.REQUIRED) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                            meta.primaryTypeHint?.let { hint ->
                                Text(
                                    text = "· ${hint.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (meta.description.isNotBlank()) {
                            Text(
                                text = meta.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val detailMeta = buildList {
                            meta.defaultValue?.let {
                                val conf = if (meta.defaultValueConfidence == TemplateInferenceConfidence.CONFIRMED) "" else "(${meta.defaultValueConfidence.label})"
                                add("默认: \"$it\"$conf")
                            }
                            if (meta.isList && !meta.listDelimiter.isNullOrEmpty()) {
                                add("分隔符: \"${meta.listDelimiter}\"(${meta.delimiterConfidence.label})")
                            }
                            if (meta.aliases.isNotEmpty()) {
                                add("别名: ${meta.aliases.joinToString("/")}")
                            }
                            if (meta.smwProperties.isNotEmpty()) {
                                add("SMW: ${meta.smwProperties.take(3).joinToString("、")}")
                            }
                        }
                        if (detailMeta.isNotEmpty()) {
                            Text(
                                text = detailMeta.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        if (meta.enumValues.isNotEmpty()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "可选枚举值（点击填入）",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                meta.enumValues.take(16).forEach { enumVal ->
                                    Surface(
                                        onClick = {
                                            onInsertEnumValue(enumVal)
                                            onDismiss()
                                        },
                                        enabled = enabled,
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.8f)
                                    ) {
                                        Text(
                                            text = enumVal,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = ThbCodeFontFamily,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } ?: summary.context.activeParam?.rawKey?.takeIf { it.isNotBlank() }?.let { rawKey ->
                Text(
                    text = "当前参数：$rawKey（未匹配到静态文档说明）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Filled vs Missing summary + suggested quick inserts
            summary.report?.let { report ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "已填 ${summary.filledSemantics.size} / 共识别 ${report.params.size} 项",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (report.unknownParserFunctions.isNotEmpty()) {
                        Text(
                            text = "含解析函数: ${report.unknownParserFunctions.take(2).joinToString(",")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }

                if (summary.missingSuggested.isNotEmpty()) {
                    Text(
                        text = "推荐补充参数",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        summary.missingSuggested.take(12).forEach { sug ->
                            Surface(
                                onClick = {
                                    onInsertMissingParam(sug)
                                    onDismiss()
                                },
                                enabled = enabled,
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Text(
                                    text = "+ ${sug.name}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

/**
 * Calm MD3E [ModalBottomSheet] consolidating document metrics (character/line/byte counts, cursor
 * position, draft status, summary trigger) and all active multi-channel diagnostics (red links,
 * missing files, offline WikiLint, and template analysis) with 1-tap jump and quickfix actions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorDiagnosticsAndStatsSheet(
    documentText: String,
    charCount: Int,
    lineCount: Int,
    byteSizeLabel: String,
    cursorLine: Int,
    cursorColumn: Int,
    draftStatusLabel: String?,
    editSummary: String,
    diagnostics: List<MergedEditorDiagnostic>,
    onJumpToOffset: (Int) -> Unit,
    onApplyQuickfix: (MergedEditorDiagnostic) -> Unit,
    onOpenSummary: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    var selectedChannel by remember { mutableStateOf<DiagnosticChannel?>(null) }
    val filteredDiagnostics = remember(diagnostics, selectedChannel) {
        if (selectedChannel == null) diagnostics else diagnostics.filter { it.channel == selectedChannel }
    }
    val errorCount = remember(diagnostics) { EditorDiagnosticsMerger.countErrors(diagnostics) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "统计与诊断",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    onClick = {
                        onDismiss()
                        onOpenSummary()
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (editSummary.isBlank()) "编辑摘要" else "修改摘要",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Quiet document telemetry summary strip
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${charCount} 字 · ${lineCount} 行 · $byteSizeLabel · 光标第 $cursorLine 行第 $cursorColumn 列",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = ThbCodeFontFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!draftStatusLabel.isNullOrBlank() || editSummary.isNotBlank()) {
                        val extra = buildList {
                            if (!draftStatusLabel.isNullOrBlank()) add(draftStatusLabel)
                            if (editSummary.isNotBlank()) add("摘要：$editSummary")
                        }.joinToString(" · ")
                        Text(
                            text = extra,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (diagnostics.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = selectedChannel == null,
                        onClick = { selectedChannel = null },
                        label = {
                            Text(
                                if (errorCount > 0) "全部 (${diagnostics.size} · ${errorCount}错)"
                                else "全部 (${diagnostics.size})"
                            )
                        }
                    )
                    listOf(
                        DiagnosticChannel.LINKS to "链接/文件",
                        DiagnosticChannel.LOCAL_LINT to "语法",
                        DiagnosticChannel.TEMPLATE_ANALYSIS to "模板"
                    ).forEach { (channel, label) ->
                        val cnt = diagnostics.count { it.channel == channel }
                        if (cnt > 0) {
                            FilterChip(
                                selected = selectedChannel == channel,
                                onClick = { selectedChannel = channel },
                                label = { Text("$label ($cnt)") }
                            )
                        }
                    }
                }
            }

            if (filteredDiagnostics.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "无诊断告警",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 360.dp),
                    contentPadding = PaddingValues(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(
                        items = filteredDiagnostics,
                        key = { idx, d -> "${d.channel.name}_${d.startOffset}_${d.endOffset}_$idx" }
                    ) { _, diag ->
                        val lineNum = remember(documentText, diag.startOffset) {
                            EditorDiagnosticsMerger.resolveLineOneBased(documentText, diag.startOffset)
                        }
                        val isError = diag.severity == DiagnosticRegion.SEVERITY_ERROR
                        val isWarning = diag.severity == DiagnosticRegion.SEVERITY_WARNING
                        val icon = when {
                            isError -> Icons.Rounded.ErrorOutline
                            isWarning -> Icons.Rounded.WarningAmber
                            else -> Icons.Rounded.Info
                        }
                        val tint = when {
                            isError -> MaterialTheme.colorScheme.error
                            isWarning -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.secondary
                        }
                        val channelTag = when (diag.channel) {
                            DiagnosticChannel.LINKS -> "链接"
                            DiagnosticChannel.LOCAL_LINT -> "语法"
                            DiagnosticChannel.TEMPLATE_ANALYSIS -> "模板"
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.Button) {
                                    onJumpToOffset(diag.startOffset)
                                    onDismiss()
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = tint,
                                    modifier = Modifier.size(17.dp)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "L$lineNum · $channelTag",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = ThbCodeFontFamily,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = tint
                                        )
                                        Text(
                                            text = diag.briefMessage,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (diag.detailedMessage.isNotBlank() && diag.detailedMessage != diag.briefMessage) {
                                        Text(
                                            text = diag.detailedMessage,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (!diag.quickfixTitle.isNullOrBlank() && diag.quickfixReplacement != null) {
                                    AssistChip(
                                        onClick = {
                                            onApplyQuickfix(diag)
                                            onDismiss()
                                        },
                                        label = { Text("修复") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.AutoFixHigh,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * MD3E Outline & Code Folding bottom sheet listing Sections, Templates, Tables, and `<ref>` tags
 * with 1-tap navigation, single-block folding, 1-click "Fold all `<ref>`", and "Expand all".
 */
@Composable
fun EditorOutlineAndFoldSheet(
    blocks: List<WikitextFoldableBlock>,
    activeFolds: List<FoldedRegionEntry>,
    onJumpToLine: (Int) -> Unit,
    onFoldBlock: (WikitextFoldableBlock) -> Unit,
    onFoldAllRefs: () -> Unit,
    onUnfoldSingle: (Int) -> Unit,
    onUnfoldAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    var selectedFilter by remember { mutableStateOf<WikitextBlockKind?>(null) }
    val filteredBlocks = remember(blocks, selectedFilter) {
        if (selectedFilter == null) blocks else blocks.filter { it.kind == selectedFilter }
    }
    val refCount = remember(blocks) { blocks.count { it.kind == WikitextBlockKind.REF } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.FormatListBulleted,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "大纲与折叠",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        onFoldAllRefs()
                        onDismiss()
                    },
                    enabled = refCount > 0,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.UnfoldLess, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("折叠 <ref> ($refCount)", maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = {
                        onUnfoldAll()
                        onDismiss()
                    },
                    enabled = activeFolds.isNotEmpty(),
                    shape = CircleShape
                ) {
                    Icon(Icons.Rounded.UnfoldMore, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("全部展开 (${activeFolds.size})", maxLines = 1, softWrap = false)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedFilter == null,
                    onClick = { selectedFilter = null },
                    label = { Text("全部 (${blocks.size})") }
                )
                WikitextBlockKind.entries.forEach { kind ->
                    val count = blocks.count { it.kind == kind }
                    FilterChip(
                        selected = selectedFilter == kind,
                        onClick = { selectedFilter = kind },
                        label = { Text("${kind.label} ($count)") }
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 380.dp),
                contentPadding = PaddingValues(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (activeFolds.isNotEmpty()) {
                    item(key = "active_folds_header") {
                        Text(
                            text = "当前已折叠 (${activeFolds.size})",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    items(activeFolds, key = { "folded_${it.id}" }) { fold ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = fold.placeholder,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = ThbCodeFontFamily),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { onUnfoldSingle(fold.id) }) {
                                    Text("展开", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                if (filteredBlocks.isEmpty()) {
                    item(key = "empty_blocks") {
                        Text(
                            text = "无匹配结构块",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    }
                } else {
                    items(
                        items = filteredBlocks,
                        key = { "${it.kind.name}_${it.startOffset}_${it.endOffset}" }
                    ) { block ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onJumpToLine(block.startLine)
                                    onDismiss()
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                                ) {
                                    Text(
                                        text = block.kind.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = block.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "第 ${block.startLine + 1}–${block.endLine + 1} 行 · 共 ${block.lineSpan} 行",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                AssistChip(
                                    onClick = {
                                        onFoldBlock(block)
                                        onDismiss()
                                    },
                                    label = { Text("折叠") }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Pure-native MD3E `#RRGGBB` color preview & picker sheet for editing wiki table/style colors.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorHexColorPickerSheet(
    initialHex: String?,
    isReplacingSelection: Boolean,
    onConfirmHex: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val initialArgb = remember(initialHex) {
        initialHex?.let { WikitextColorUtils.parseHexColorArgb(it) } ?: 0xFFB3261E.toInt()
    }
    var red by remember(initialArgb) { mutableIntStateOf((initialArgb ushr 16) and 0xFF) }
    var green by remember(initialArgb) { mutableIntStateOf((initialArgb ushr 8) and 0xFF) }
    var blue by remember(initialArgb) { mutableIntStateOf(initialArgb and 0xFF) }
    var hexInput by remember(initialArgb) { mutableStateOf(WikitextColorUtils.formatHexRgb(initialArgb)) }

    val currentArgb = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
    val currentHex = WikitextColorUtils.formatHexRgb(currentArgb)
    val fgArgb = WikitextColorUtils.contrastingForegroundArgb(currentArgb)

    val presets = remember {
        listOf(
            "#C62828", "#AD1457", "#6A1B9A", "#283593",
            "#1565C0", "#00838F", "#2E7D32", "#EF6C00",
            "#F9A825", "#4E342E", "#455A64", "#212121",
            "#FFCDD2", "#E1BEE7", "#BBDEFB", "#C8E6C9",
            "#FFF9C4", "#F5F5F5", "#FFFFFF", "#000000"
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Palette,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "选择颜色",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(currentArgb),
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = currentHex,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = ThbCodeFontFamily,
                            fontWeight = FontWeight.ExtraBold
                        ),
                        color = Color(fgArgb)
                    )
                }
            }

            OutlinedTextField(
                value = hexInput,
                onValueChange = { raw ->
                    hexInput = raw
                    WikitextColorUtils.parseHexColorArgb(raw)?.let { parsed ->
                        red = (parsed ushr 16) and 0xFF
                        green = (parsed ushr 8) and 0xFF
                        blue = parsed and 0xFF
                    }
                },
                label = { Text("十六进制 (#RRGGBB)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            ColorChannelSliderRow("R", red, Color(0xFFD32F2F)) { v ->
                red = v
                hexInput = WikitextColorUtils.formatHexRgb((0xFF shl 24) or (v shl 16) or (green shl 8) or blue)
            }
            ColorChannelSliderRow("G", green, Color(0xFF388E3C)) { v ->
                green = v
                hexInput = WikitextColorUtils.formatHexRgb((0xFF shl 24) or (red shl 16) or (v shl 8) or blue)
            }
            ColorChannelSliderRow("B", blue, Color(0xFF1976D2)) { v ->
                blue = v
                hexInput = WikitextColorUtils.formatHexRgb((0xFF shl 24) or (red shl 16) or (green shl 8) or v)
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                presets.forEach { preset ->
                    val pArgb = WikitextColorUtils.parseHexColorArgb(preset) ?: return@forEach
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(pArgb))
                            .border(
                                width = if (preset.equals(currentHex, ignoreCase = true)) 2.dp else 0.7.dp,
                                color = if (preset.equals(currentHex, ignoreCase = true)) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                                shape = CircleShape
                            )
                            .clickable {
                                red = (pArgb ushr 16) and 0xFF
                                green = (pArgb ushr 8) and 0xFF
                                blue = pArgb and 0xFF
                                hexInput = preset
                            }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("取消")
                }
                Button(
                    onClick = {
                        onConfirmHex(currentHex)
                        onDismiss()
                    },
                    shape = CircleShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (isReplacingSelection) "替换色值" else "插入色值")
                }
            }
        }
    }
}

@Composable
private fun ColorChannelSliderRow(
    label: String,
    value: Int,
    accent: Color,
    onChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = ThbCodeFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = accent,
            modifier = Modifier.width(16.dp)
        )
        val clampedValue = value.coerceIn(0, 255).toFloat()
        val channelSliderState = rememberSliderState(
            value = clampedValue,
            trackRange = 0f..255f
        )
        LaunchedEffect(clampedValue) {
            if (!channelSliderState.isDragging && channelSliderState.value != clampedValue) {
                channelSliderState.value = clampedValue
            }
        }
        Slider(
            state = channelSliderState,
            onValueChange = { next ->
                channelSliderState.value = next
                onChange(next.toInt().coerceIn(0, 255))
            },
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value.toString().padStart(3, ' '),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(30.dp)
        )
    }
}

/**
 * In-editor quick local view preferences sheet so editors can toggle invisible chars, word wrap,
 * line numbers, auto-close, sticky scroll, and lint without leaving the editing session.
 */
@Composable
fun EditorQuickViewSettingsSheet(
    prefs: LocalEditorPreferences,
    onUpdatePrefs: ((LocalEditorPreferences) -> LocalEditorPreferences) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "编辑器设置",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(bottom = 6.dp)
            )
            QuickToggleRow("显示行号", prefs.showLineNumbers) { c -> onUpdatePrefs { it.copy(showLineNumbers = c) } }
            QuickToggleRow("自动换行", prefs.wordWrap) { c -> onUpdatePrefs { it.copy(wordWrap = c) } }
            QuickToggleRow("高亮当前行", prefs.highlightCurrentLine) { c -> onUpdatePrefs { it.copy(highlightCurrentLine = c) } }
            QuickToggleRow("显示不可见字符", prefs.showInvisibleChars) { c -> onUpdatePrefs { it.copy(showInvisibleChars = c) } }
            QuickToggleRow("自动闭合括号与标签", prefs.autoCloseBracketsAndTags) { c -> onUpdatePrefs { it.copy(autoCloseBracketsAndTags = c) } }
            QuickToggleRow("括号与标签匹配", prefs.bracketMatching) { c -> onUpdatePrefs { it.copy(bracketMatching = c) } }
            QuickToggleRow("高亮选中匹配项", prefs.highlightSelectionMatches) { c -> onUpdatePrefs { it.copy(highlightSelectionMatches = c) } }
            QuickToggleRow("粘性滚动标题栏", prefs.stickyScroll) { c -> onUpdatePrefs { it.copy(stickyScroll = c) } }
            QuickToggleRow("缩进参考线", prefs.showIndentGuides) { c -> onUpdatePrefs { it.copy(showIndentGuides = c) } }
            QuickToggleRow("本地语法检查", prefs.enableLocalLint) { c -> onUpdatePrefs { it.copy(enableLocalLint = c) } }
            QuickToggleRow("十六进制颜色预览", prefs.enableColorPreview) { c -> onUpdatePrefs { it.copy(enableColorPreview = c) } }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun QuickToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
