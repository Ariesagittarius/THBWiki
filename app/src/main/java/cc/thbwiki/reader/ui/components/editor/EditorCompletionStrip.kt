package cc.thbwiki.reader.ui.components.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily
import cc.thbwiki.reader.data.editor.CategorySuggestion
import cc.thbwiki.reader.data.editor.EditorCompletionItem
import cc.thbwiki.reader.data.editor.EditorIntelligenceRepository
import cc.thbwiki.reader.data.editor.TemplateCompletionCandidate
import cc.thbwiki.reader.data.editor.WikiLinkSuggestion
import cc.thbwiki.reader.data.editor.WikitextCursorContext
import coil.compose.AsyncImage

/**
 * Exclusive content modes hosted inside the single fixed-height bottom docked accessory bar
 * so switching between symbols, completions, and template enum suggestions causes zero vertical
 * layout shift.
 */
enum class EditorAccessoryMode {
    SYMBOLS,
    COMPLETION,
    TEMPLATE_ENUMS
}

internal fun resolveEditorAccessoryMode(
    hasActiveCompletion: Boolean,
    hasActiveTemplateEnums: Boolean,
    userForcedSymbols: Boolean
): EditorAccessoryMode = when {
    userForcedSymbols -> EditorAccessoryMode.SYMBOLS
    hasActiveCompletion -> EditorAccessoryMode.COMPLETION
    hasActiveTemplateEnums -> EditorAccessoryMode.TEMPLATE_ENUMS
    else -> EditorAccessoryMode.SYMBOLS
}

/**
 * Pure helper computing the exact replacement text and relative cursor offset when accepting
 * an [EditorCompletionItem] for the active [WikitextCursorContext].
 */
internal fun computeCompletionInsertion(
    context: WikitextCursorContext,
    item: EditorCompletionItem,
    fullText: String
): Pair<String, Int> {
    val safeEnd = context.replaceEnd.coerceIn(0, fullText.length)
    val tail = fullText.substring(
        startIndex = safeEnd,
        endIndex = (safeEnd + 64).coerceAtMost(fullText.length)
    )
    return when {
        context is WikitextCursorContext.ParserFunctionName && item is EditorCompletionItem.ParserFunctionItem -> {
            val prefix = if (item.hasHashPrefix) "#${item.name}" else item.name
            val trimmedTail = tail.trimStart(' ', '\t')
            when {
                trimmedTail.startsWith(":") -> prefix to prefix.length
                trimmedTail.startsWith("}}") -> "$prefix: " to (prefix.length + 2)
                else -> "$prefix: }}" to (prefix.length + 2)
            }
        }

        context is WikitextCursorContext.TemplateName && item is EditorCompletionItem.TemplateItem -> {
            val name = item.candidate.name
            val trimmedTail = tail.trimStart(' ', '\t', '\r', '\n')
            if (trimmedTail.startsWith("}}") || trimmedTail.startsWith("|")) {
                name to name.length
            } else {
                "$name}}" to name.length
            }
        }

        context is WikitextCursorContext.TemplateParam && item is EditorCompletionItem.TemplateParamItem -> {
            val paramName = item.param.name
            val trimmedTail = tail.trimStart(' ', '\t')
            if (trimmedTail.startsWith("=")) {
                paramName to paramName.length
            } else {
                "$paramName = " to (paramName.length + 3)
            }
        }

        context is WikitextCursorContext.FileLink && item is EditorCompletionItem.LinkItem -> {
            val fileName = EditorIntelligenceRepository.stripFilePrefix(item.suggestion.title)
                .ifBlank { item.suggestion.displayTitle }
            if (tail.startsWith("]]") || tail.startsWith("|") || tail.startsWith("#")) {
                fileName to fileName.length
            } else {
                "$fileName]]" to fileName.length
            }
        }

        context is WikitextCursorContext.CategoryLink && item is EditorCompletionItem.CategoryItem -> {
            val catName = item.suggestion.name
            when {
                tail.startsWith("]]") -> catName to (catName.length + 2)
                tail.startsWith("|") -> catName to catName.length
                else -> "$catName]]" to (catName.length + 2)
            }
        }

        context is WikitextCursorContext.WikiLink && item is EditorCompletionItem.LinkItem -> {
            val title = item.suggestion.title
            when {
                tail.startsWith("]]") -> title to (title.length + 2)
                tail.startsWith("|") || tail.startsWith("#") -> title to title.length
                else -> "$title]]" to (title.length + 2)
            }
        }

        else -> "" to 0
    }
}

/**
 * Single-line compact completion chip strip hosted inside the fixed-height docked accessory bar.
 *
 * - Tap inserts the candidate at the cursor.
 * - Long-press on a WikiLink/File/Category candidate opens the target page directly (preserving
 *   the current draft and undo stack).
 * - Long-press on a Template candidate opens Template Inspector; long-press on a TemplateParam
 *   opens the Template Semantic details sheet.
 */
@Composable
fun EditorCompletionStrip(
    context: WikitextCursorContext?,
    items: List<EditorCompletionItem>,
    isLoading: Boolean,
    enabled: Boolean,
    onSelectItem: (WikitextCursorContext, EditorCompletionItem) -> Unit,
    onLongClickTemplate: ((TemplateCompletionCandidate) -> Unit)? = null,
    onLongClickParam: (() -> Unit)? = null,
    onLongClickLink: ((WikiLinkSuggestion) -> Unit)? = null,
    onLongClickCategory: ((CategorySuggestion) -> Unit)? = null,
    onLongClickParserFunction: ((EditorCompletionItem.ParserFunctionItem) -> Unit)? = null,
    leadingHeader: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (context == null) return

    if (isLoading && items.isEmpty()) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (leadingHeader != null) {
                leadingHeader()
            }
            CircularProgressIndicator(
                modifier = Modifier.size(12.dp),
                strokeWidth = 1.6.dp,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "检索候选项…",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }

    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight(),
        verticalAlignment = Alignment.CenterVertically,
        contentPadding = PaddingValues(horizontal = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (leadingHeader != null) {
            item(key = "completion_leading_header") {
                leadingHeader()
            }
        }
        if (isLoading) {
            item(key = "completion_inline_spinner") {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.6.dp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        itemsIndexed(
            items = items,
            key = { index, item ->
                when (item) {
                    is EditorCompletionItem.TemplateItem -> "tpl_${item.candidate.name}_$index"
                    is EditorCompletionItem.TemplateParamItem -> "prm_${item.param.name}_$index"
                    is EditorCompletionItem.LinkItem -> "lnk_${item.suggestion.title}_$index"
                    is EditorCompletionItem.CategoryItem -> "cat_${item.suggestion.name}_$index"
                    is EditorCompletionItem.ParserFunctionItem -> "pfn_${item.name}_$index"
                }
            }
        ) { _, item ->
            CompactCompletionChip(
                item = item,
                enabled = enabled,
                onClick = { onSelectItem(context, item) },
                onLongClickTemplate = onLongClickTemplate,
                onLongClickParam = onLongClickParam,
                onLongClickLink = onLongClickLink,
                onLongClickCategory = onLongClickCategory,
                onLongClickParserFunction = onLongClickParserFunction
            )
        }
    }
}

@Composable
private fun CompactCompletionChip(
    item: EditorCompletionItem,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClickTemplate: ((TemplateCompletionCandidate) -> Unit)? = null,
    onLongClickParam: (() -> Unit)? = null,
    onLongClickLink: ((WikiLinkSuggestion) -> Unit)? = null,
    onLongClickCategory: ((CategorySuggestion) -> Unit)? = null,
    onLongClickParserFunction: ((EditorCompletionItem.ParserFunctionItem) -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    val chipShape = RoundedCornerShape(6.dp)
    val chipAlpha = if (item is EditorCompletionItem.TemplateParamItem && item.param.isAlreadyFilled) {
        0.56f
    } else {
        1f
    }

    val longClickAction: (() -> Unit)? = when (item) {
        is EditorCompletionItem.TemplateItem -> onLongClickTemplate?.let { cb -> { cb(item.candidate) } }
        is EditorCompletionItem.TemplateParamItem -> onLongClickParam
        is EditorCompletionItem.LinkItem -> onLongClickLink?.let { cb -> { cb(item.suggestion) } }
        is EditorCompletionItem.CategoryItem -> onLongClickCategory?.let { cb -> { cb(item.suggestion) } }
        is EditorCompletionItem.ParserFunctionItem -> onLongClickParserFunction?.let { cb -> { cb(item) } }
    }
    val longClickLabel = when (item) {
        is EditorCompletionItem.TemplateItem -> "查看模板详情"
        is EditorCompletionItem.TemplateParamItem -> "查看参数语义详情"
        is EditorCompletionItem.LinkItem -> "跳转到词条"
        is EditorCompletionItem.CategoryItem -> "跳转到分类"
        is EditorCompletionItem.ParserFunctionItem -> "查看函数文档"
    }

    val chipModifier = Modifier
        .heightIn(min = 30.dp)
        .alpha(chipAlpha)

    if (longClickAction != null) {
        Surface(
            shape = chipShape,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.68f)),
            modifier = chipModifier
                .clip(chipShape)
                .combinedClickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    onClick = onClick,
                    onClickLabel = "插入候选项",
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        longClickAction()
                    },
                    onLongClickLabel = longClickLabel
                )
        ) {
            CompactCompletionChipBody(item = item)
        }
    } else {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = chipShape,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.68f)),
            interactionSource = interactionSource,
            modifier = chipModifier
        ) {
            CompactCompletionChipBody(item = item)
        }
    }
}

@Composable
private fun CompactCompletionChipBody(
    item: EditorCompletionItem
) {
    when (item) {
        is EditorCompletionItem.ParserFunctionItem -> {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Functions,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (item.hasHashPrefix) "#${item.name}" else item.name,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = ThbCodeFontFamily
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 128.dp)
                )
                if (item.summary.isNotBlank()) {
                    Text(
                        text = item.summary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 136.dp)
                    )
                }
            }
        }

        is EditorCompletionItem.TemplateItem -> {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Code,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = item.candidate.name,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = ThbCodeFontFamily
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 160.dp)
                )
            }
        }

        is EditorCompletionItem.TemplateParamItem -> {
            val p = item.param
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = p.name,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = ThbCodeFontFamily
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 152.dp)
                )
                when {
                    p.deprecated -> ParamMicroTag(
                        text = "废",
                        container = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                        content = MaterialTheme.colorScheme.onErrorContainer
                    )
                    p.isAlreadyFilled -> ParamMicroTag(
                        text = "已填",
                        container = MaterialTheme.colorScheme.surfaceContainerHigh,
                        content = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    p.required -> ParamMicroTag(
                        text = "必填",
                        container = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                        content = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        is EditorCompletionItem.LinkItem -> {
            val s = item.suggestion
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!s.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = s.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(20.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    )
                } else {
                    Icon(
                        imageVector = if (s.isFile) Icons.Rounded.Image else Icons.Rounded.Link,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Text(
                    text = s.displayTitle,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 172.dp)
                )
            }
        }

        is EditorCompletionItem.CategoryItem -> {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = item.suggestion.name,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 160.dp)
                )
            }
        }
    }
}

@Composable
private fun ParamMicroTag(
    text: String,
    container: androidx.compose.ui.graphics.Color,
    content: androidx.compose.ui.graphics.Color
) {
    Surface(
        shape = CircleShape,
        color = container
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 9.5.sp,
                lineHeight = 12.sp
            ),
            color = content,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
        )
    }
}
