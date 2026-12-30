package cc.thbwiki.reader.ui.components.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.editor.ActiveParserFunctionContext
import cc.thbwiki.reader.data.editor.ParserFunctionDocEntry
import cc.thbwiki.reader.data.editor.ParserFunctionDocStatus
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import cc.thbwiki.reader.ui.components.WikiBlockView
import cc.thbwiki.reader.ui.navigation.ExternalBrowserLauncher
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Compact single-line chip for the fixed-height editor bottom accessory bar (Zero Layout Shift).
 * Displays the active parser function name, current parameter slot, and an optional update dot.
 */
@Composable
fun EditorParserFunctionInlineChip(
    context: ActiveParserFunctionContext,
    docStatus: ParserFunctionDocStatus,
    enabled: Boolean,
    compactLabelOnly: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeParamLabel = context.docEntry?.paramLabels?.getOrNull(context.activeArgIndex)
    val slotSuffix = when {
        compactLabelOnly -> ""
        !activeParamLabel.isNullOrBlank() -> " · ${activeParamLabel.take(12)}"
        else -> " · 参数 ${context.activeArgIndex + 1}"
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        border = BorderStroke(
            0.6.dp,
            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
        ),
        modifier = modifier.heightIn(min = 30.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Functions,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = "${context.displayName}$slotSuffix",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = ThbCodeFontFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = if (compactLabelOnly) 110.dp else 188.dp)
            )
            if (docStatus.updateAvailable) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }
    }
}

/**
 * MD3E ModalBottomSheet displaying cached parser function documentation, active parameter slot,
 * copyable/insertable examples, update prompt, and direct link to `帮助:解析函数#<anchor>`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorParserFunctionDocSheet(
    functionName: String,
    hasHashPrefix: Boolean,
    activeParamIndex: Int?,
    docEntry: ParserFunctionDocEntry?,
    docStatus: ParserFunctionDocStatus,
    onDismiss: () -> Unit,
    onDownloadOrUpdate: () -> Unit,
    onInsertExample: (String) -> Unit,
    onOpenHelpPage: (String) -> Unit,
    onCopiedNotice: (String) -> Unit = {}
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val displayTitle = if (docEntry != null) {
        docEntry.displayName
    } else {
        if (hasHashPrefix) "#$functionName" else functionName
    }
    val helpAnchor = docEntry?.anchor?.takeIf { it.isNotBlank() } ?: functionName
    val helpTarget = docEntry?.fullHelpTarget ?: "帮助:解析函数#$helpAnchor"
    val parsedRichDoc = remember(docEntry?.sectionHtml) {
        val html = docEntry?.sectionHtml.orEmpty()
        if (html.isBlank()) null
        else runCatching { WikiHtmlParser.parseSync(html) }.getOrNull()
    }
    val richBlocks = remember(parsedRichDoc) {
        if (parsedRichDoc == null) emptyList()
        else parsedRichDoc.leadBlocks + parsedRichDoc.sections.flatMap { it.blocks }
    }
    var revealedHeimuIds by remember(docEntry?.canonicalName) { mutableStateOf(emptySet<String>()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Functions,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(18.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = ThbCodeFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val metaLine = buildString {
                            if (docEntry != null && docEntry.extension.isNotBlank()) {
                                append(docEntry.extension)
                            }
                            if (activeParamIndex != null) {
                                if (isNotEmpty()) append(" · ")
                                append("当前参数 ${activeParamIndex + 1}")
                            }
                        }
                        if (metaLine.isNotBlank()) {
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Update available banner
            if (docStatus.updateAvailable) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Update,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "帮助页面已更新，可获取最新版本。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        TextButton(
                            onClick = onDownloadOrUpdate,
                            enabled = !docStatus.isLoading
                        ) {
                            if (docStatus.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 1.8.dp
                                )
                            } else {
                                Text("更新文档")
                            }
                        }
                    }
                }
            }

            if (docEntry != null) {
                // Parameter slots (always shown first when active so user immediately sees current arg)
                if (docEntry.paramLabels.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "参数",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            docEntry.paramLabels.forEachIndexed { idx, label ->
                                val isActive = activeParamIndex == idx
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isActive) {
                                        MaterialTheme.colorScheme.tertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    border = if (isActive) {
                                        BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary)
                                    } else {
                                        null
                                    }
                                ) {
                                    Text(
                                        text = "${idx + 1}. $label",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal
                                        ),
                                        color = if (isActive) {
                                            MaterialTheme.colorScheme.onTertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (richBlocks.isNotEmpty()) {
                    // Rich article-engine rendering (zero format downgrade: inline <code>, links,
                    // definition lists, tables, and language-highlighted code blocks)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        richBlocks.forEach { block ->
                            WikiBlockView(
                                block = block,
                                fontScale = 0.94f,
                                revealedHeimuIds = revealedHeimuIds,
                                onToggleHeimu = { id ->
                                    revealedHeimuIds = if (id in revealedHeimuIds) {
                                        revealedHeimuIds - id
                                    } else {
                                        revealedHeimuIds + id
                                    }
                                },
                                onWikiLinkClick = { target ->
                                    onDismiss()
                                    onOpenHelpPage(target)
                                },
                                onRedLinkClick = { target ->
                                    onDismiss()
                                    onOpenHelpPage(target)
                                },
                                onExternalLinkClick = { url ->
                                    ExternalBrowserLauncher.openInExternalBrowser(context, url)
                                },
                                onFootnoteClick = { fnId ->
                                    val fn = parsedRichDoc?.footnotes?.get(fnId)
                                    if (fn != null) {
                                        onCopiedNotice(fn.text.trim().ifBlank { "注释 $fnId" })
                                    }
                                },
                                onImageClick = { img ->
                                    onCopiedNotice(img.caption.ifBlank { img.fullUrl })
                                }
                            )
                        }
                    }

                    // Quick example insert bar (convenience actions preserved alongside rich doc)
                    if (docEntry.examples.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "快捷插入示例",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            docEntry.examples.take(4).forEach { example ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                                            text = example.code,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = ThbCodeFontFamily
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(example.code))
                                                onCopiedNotice("已复制")
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ContentCopy,
                                                contentDescription = "复制",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        FilledTonalButton(
                                            onClick = {
                                                onInsertExample(example.code)
                                                onDismiss()
                                            }
                                        ) {
                                            Text("插入")
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Fallback rendering for legacy v1 cache (before user refreshes rich HTML)
                    if (docEntry.summary.isNotBlank()) {
                        Text(
                            text = docEntry.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    // Syntax block
                    if (docEntry.syntax.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "格式",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = docEntry.syntax,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = ThbCodeFontFamily
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }

                    // Notes
                    if (docEntry.notes.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "说明",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            docEntry.notes.forEach { note ->
                                Text(
                                    text = "• $note",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Examples
                    if (docEntry.examples.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "示例",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            docEntry.examples.take(4).forEach { example ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = example.code,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = ThbCodeFontFamily
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (example.description.isNotBlank()) {
                                            Text(
                                                text = "→ ${example.description}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            IconButton(
                                                onClick = {
                                                    clipboard.setText(AnnotatedString(example.code))
                                                    onCopiedNotice("已复制")
                                                },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ContentCopy,
                                                    contentDescription = "复制",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            FilledTonalButton(
                                                onClick = {
                                                    onInsertExample(example.code)
                                                    onDismiss()
                                                }
                                            ) {
                                                Text("插入示例")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Uncached or entry not found
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (!docStatus.isCached) {
                                "尚未下载解析函数文档。下载后可在本地查看语法、参数与示例。"
                            } else {
                                "本地缓存中未找到该函数的文档条目。"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onDownloadOrUpdate,
                            enabled = !docStatus.isLoading
                        ) {
                            if (docStatus.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("正在下载…")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (!docStatus.isCached) "下载文档" else "更新文档")
                            }
                        }
                    }
                }
            }

            if (!docStatus.errorMessage.isNullOrBlank()) {
                Text(
                    text = docStatus.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (docStatus.isCached) {
                    Text(
                        text = "已缓存 · ${docStatus.entryCount} 个函数",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenHelpPage(helpTarget)
                    }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("打开帮助页")
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * MD3E ModalBottomSheet for managing the local parser function documentation cache in Settings.
 */
@Composable
fun ParserFunctionDocCacheSheet(
    status: ParserFunctionDocStatus,
    onDismiss: () -> Unit,
    onDownloadOrUpdate: () -> Unit,
    onCheckUpdates: () -> Unit,
    onClearCache: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "解析函数文档",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "从「帮助:解析函数」获取并缓存在本地，用于编辑器补全和底栏提示。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val headline = when {
                        status.isLoading -> "正在下载文档…"
                        !status.isCached -> "未下载"
                        status.updateAvailable -> "有可用更新 · ${status.entryCount} 个函数"
                        else -> "已缓存 · ${status.entryCount} 个函数"
                    }
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (status.updateAvailable) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                    if (status.isCached) {
                        val bundle = status.cachedBundle
                        val revInfo = buildString {
                            if (bundle != null && bundle.revId > 0L) {
                                append("版本 #${bundle.revId}")
                            }
                            if (bundle != null && bundle.fetchedAtMs > 0L) {
                                if (isNotEmpty()) append(" · ")
                                val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                                append("缓存于 ${fmt.format(Date(bundle.fetchedAtMs))}")
                            }
                        }
                        if (revInfo.isNotBlank()) {
                            Text(
                                text = revInfo,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (status.updateAvailable) {
                            Text(
                                text = "帮助页面已更新，可获取最新版本。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (!status.errorMessage.isNullOrBlank()) {
                        Text(
                            text = status.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onDownloadOrUpdate,
                    enabled = !status.isLoading,
                    modifier = Modifier.weight(1f)
                ) {
                    if (status.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("正在下载…")
                    } else {
                        Icon(
                            imageVector = if (status.isCached) Icons.Rounded.Update else Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (status.isCached) "更新文档" else "下载文档")
                    }
                }

                if (status.isCached) {
                    OutlinedButton(
                        onClick = onCheckUpdates,
                        enabled = !status.isCheckingUpdate && !status.isLoading
                    ) {
                        if (status.isCheckingUpdate) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 1.8.dp
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("检查中…")
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("检查更新")
                        }
                    }
                }
            }

            if (status.isCached) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onClearCache,
                        enabled = !status.isLoading
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("清除缓存")
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}
