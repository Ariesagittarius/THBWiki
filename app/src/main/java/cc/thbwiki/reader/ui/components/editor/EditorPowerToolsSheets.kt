package cc.thbwiki.reader.ui.components.editor

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.editor.CachedEditToolsSnapshot
import cc.thbwiki.reader.data.editor.EditToolToken
import cc.thbwiki.reader.data.editor.EditorPagePermissionState
import cc.thbwiki.reader.data.editor.EditorUploadOutcome
import cc.thbwiki.reader.data.editor.EditorWorkflowRepository
import cc.thbwiki.reader.data.editor.SmwDebugPropertyEntry
import cc.thbwiki.reader.data.editor.SmwDebugTab
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Slim MD3E permission warning strip displayed beneath the editor status bar whenever the page
 * carries protection rules that restrict the current account (or when the account is blocked).
 */
@Composable
fun EditorPermissionBanner(
    permission: EditorPagePermissionState?,
    modifier: Modifier = Modifier
) {
    if (permission == null || (permission.canCurrentUserEdit && !permission.isProtected)) return
    val hint = permission.statusHint ?: return
    val cs = MaterialTheme.colorScheme
    val isRestricted = !permission.canCurrentUserEdit
    val bg = if (isRestricted) cs.errorContainer.copy(alpha = 0.85f) else cs.tertiaryContainer.copy(alpha = 0.72f)
    val fg = if (isRestricted) cs.onErrorContainer else cs.onTertiaryContainer

    Surface(
        color = bg,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 16.sp
                ),
                color = fg,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * MD3E BottomSheet displaying cached `MediaWiki:Edittools` (or Touhou/CN fallback) symbol groups
 * for 1-tap insertion into the Wikitext editor.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorEditToolsSheet(
    snapshot: CachedEditToolsSnapshot,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onInsertToken: (EditToolToken) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    var selectedGroupIndex by remember(snapshot.groups) { mutableIntStateOf(0) }
    val safeGroupIndex = selectedGroupIndex.coerceIn(0, (snapshot.groups.size - 1).coerceAtLeast(0))
    val activeGroup = snapshot.groups.getOrNull(safeGroupIndex)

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Keyboard,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "常用符号",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = if (snapshot.isFallback) "内置符号" else "Edittools",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    enabled = !isRefreshing,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "刷新站点符号",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (snapshot.groups.size > 1) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    itemsIndexed(snapshot.groups) { idx, group ->
                        FilterChip(
                            selected = idx == safeGroupIndex,
                            onClick = { selectedGroupIndex = idx },
                            label = {
                                Text(
                                    text = group.title,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        )
                    }
                }
            }

            if (activeGroup != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 300.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        activeGroup.tokens.forEach { token ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    0.6.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(role = Role.Button) { onInsertToken(token) }
                            ) {
                                Text(
                                    text = token.label,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = ThbCodeFontFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

/**
 * MD3E BottomSheet for `POST action=expandtemplates&prop=wikitext&formatversion=2`.
 */
@Composable
fun EditorExpandTemplatesSheet(
    title: String,
    initialWikitext: String,
    workflowRepository: EditorWorkflowRepository,
    onCopyExpanded: (String) -> Unit,
    onInsertExpanded: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val reduceMotion = LocalThbReduceMotion.current
    val scope = rememberCoroutineScope()

    var sourceInput by remember(initialWikitext) { mutableStateOf(initialWikitext) }
    var expandedOutput by remember { mutableStateOf<String?>(null) }
    var isVolatile by remember { mutableStateOf(false) }
    var isExpanding by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun runExpand() {
        val text = sourceInput.trim()
        if (text.isEmpty() || isExpanding) return
        scope.launch {
            isExpanding = true
            errorMsg = null
            runCatching {
                workflowRepository.expandTemplates(title = title, wikitext = text)
            }.onSuccess { res ->
                expandedOutput = res.expandedWikitext
                isVolatile = res.isVolatile
                isExpanding = false
            }.onFailure { err ->
                errorMsg = NetworkErrorFormatter.format(err, "展开模板").toCompactMessage()
                isExpanding = false
            }
        }
    }

    LaunchedEffect(initialWikitext) {
        if (initialWikitext.isNotBlank()) {
            runExpand()
        }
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
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoFixHigh,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "模板展开调试",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = ::runExpand,
                    enabled = sourceInput.isNotBlank() && !isExpanding,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("展开", style = MaterialTheme.typography.labelMedium)
                }
            }

            OutlinedTextField(
                value = sourceInput,
                onValueChange = { sourceInput = it },
                label = { Text("Wikitext / 模板") },
                placeholder = { Text("如：{{Ruby|博丽灵梦|はくれい れいむ}}") },
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = ThbCodeFontFamily),
                modifier = Modifier.fillMaxWidth()
            )

            if (isExpanding) {
                LinearWavyProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    amplitude = if (reduceMotion) 0f else 1f,
                    wavelength = 22.dp
                )
            }

            if (!errorMsg.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMsg.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            expandedOutput?.let { out ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isVolatile) "展开结果（含动态内容）" else "展开结果",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onCopyExpanded(out) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "复制",
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            onInsertExpanded(out)
                            onDismiss()
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("插入正文", style = MaterialTheme.typography.labelSmall)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp, max = 240.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        SelectionContainer {
                            Text(
                                text = out.ifBlank { "（展开结果为空）" },
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = ThbCodeFontFamily,
                                    lineHeight = 19.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}

/**
 * Lightweight MD3E BottomSheet for Semantic MediaWiki (`action=smwbrowse`) debugging:
 * inspect current page semantic properties, search site SMW properties, or browse categories.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorSmwDebugSheet(
    pageTitle: String,
    workflowRepository: EditorWorkflowRepository,
    onInsertSnippet: (String) -> Unit,
    onCopySnippet: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val reduceMotion = LocalThbReduceMotion.current
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableStateOf(SmwDebugTab.SUBJECT) }
    var queryInput by remember(pageTitle) { mutableStateOf(pageTitle) }
    var entries by remember { mutableStateOf<List<SmwDebugPropertyEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }

    fun executeQuery(tab: SmwDebugTab, keyword: String) {
        scope.launch {
            isLoading = true
            hasSearched = true
            entries = when (tab) {
                SmwDebugTab.SUBJECT -> workflowRepository.querySmwSubjectProperties(keyword.ifBlank { pageTitle })
                SmwDebugTab.PROPERTIES -> workflowRepository.searchSmwCatalog("property", keyword)
                SmwDebugTab.CATEGORIES -> workflowRepository.searchSmwCatalog("category", keyword)
            }
            isLoading = false
        }
    }

    LaunchedEffect(activeTab) {
        val defaultInput = if (activeTab == SmwDebugTab.SUBJECT) pageTitle else ""
        queryInput = defaultInput
        executeQuery(activeTab, defaultInput)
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
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DataObject,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "SMW 语义调试",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmwDebugTab.entries.forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = queryInput,
                    onValueChange = { queryInput = it },
                    singleLine = true,
                    placeholder = {
                        Text(
                            when (activeTab) {
                                SmwDebugTab.SUBJECT -> "词条名（默认当前页）"
                                SmwDebugTab.PROPERTIES -> "搜索 SMW 属性关键词"
                                SmwDebugTab.CATEGORIES -> "搜索分类关键词"
                            }
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    onClick = { executeQuery(activeTab, queryInput) },
                    enabled = !isLoading,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = "查询", modifier = Modifier.size(18.dp))
                }
            }

            if (isLoading) {
                LinearWavyProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    amplitude = if (reduceMotion) 0f else 1f,
                    wavelength = 22.dp
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 340.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 18.dp)
            ) {
                if (!isLoading && hasSearched && entries.isEmpty()) {
                    item(key = "smw_empty") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "未查询到匹配的 SMW 语义数据",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    items(
                        items = entries,
                        key = { "${activeTab.name}_${it.name}" }
                    ) { entry ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    val snippet = when (activeTab) {
                                        SmwDebugTab.SUBJECT -> {
                                            val firstVal = entry.values.firstOrNull().orEmpty()
                                            if (entry.name.startsWith("分类")) "[[分类:$firstVal]]"
                                            else "[[${entry.name}::$firstVal]]"
                                        }
                                        SmwDebugTab.PROPERTIES -> "[[${entry.name}::]]"
                                        SmwDebugTab.CATEGORIES -> "[[分类:${entry.name}]]"
                                    }
                                    onInsertSnippet(snippet)
                                    onDismiss()
                                }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = entry.name,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    entry.usageCount?.let { count ->
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                                        ) {
                                            Text(
                                                text = "$count",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = ThbCodeFontFamily
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            val text = if (entry.values.isNotEmpty()) {
                                                "${entry.name}: ${entry.values.joinToString(", ")}"
                                            } else {
                                                entry.name
                                            }
                                            onCopySnippet(text)
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = "复制",
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                                if (entry.values.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        entry.values.take(8).forEach { v ->
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                                            ) {
                                                Text(
                                                    text = v,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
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
        }
    }
}

private val UPLOAD_LICENSE_PRESETS = listOf(
    "原创 / CC-BY-SA" to "== 授权协议 ==\n{{self|cc-by-sa-4.0}}",
    "官方作品合理使用" to "== 授权协议 ==\n{{非自由作品合理使用}}",
    "同人作品封面" to "== 授权协议 ==\n{{非自由封面}}"
)

/**
 * MD3E Dialog for in-place `POST action=upload&ignorewarnings=0&formatversion=2`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorImageUploadDialog(
    imageUri: Uri,
    suggestedFilename: String,
    fileSizeBytes: Long,
    isUploading: Boolean,
    outcome: EditorUploadOutcome?,
    onDismiss: () -> Unit,
    onUpload: (filename: String, comment: String, descriptionText: String, ignoreWarnings: Boolean) -> Unit
) {
    val reduceMotion = LocalThbReduceMotion.current
    var filename by remember(suggestedFilename) { mutableStateOf(suggestedFilename) }
    var description by remember(suggestedFilename) { mutableStateOf("") }

    val sizeLabel = remember(fileSizeBytes) {
        when {
            fileSizeBytes >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", fileSizeBytes / (1024f * 1024f))
            fileSizeBytes >= 1024L -> String.format(Locale.US, "%.1f KB", fileSizeBytes / 1024f)
            else -> "$fileSizeBytes B"
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isUploading) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Rounded.CloudUpload,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "上传图片",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AsyncImage(
                            model = imageUri,
                            contentDescription = "待上传图片预览",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "[[文件:${filename.trim().ifBlank { "文件名" }}|thumb]]",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = ThbCodeFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = sizeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = filename,
                    onValueChange = { filename = it },
                    enabled = !isUploading,
                    singleLine = true,
                    label = { Text("文件名") },
                    placeholder = { Text("例如 Example_cover.jpg") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    enabled = !isUploading,
                    minLines = 2,
                    maxLines = 4,
                    label = { Text("描述与授权") },
                    placeholder = { Text("来源、用途与授权模板") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    UPLOAD_LICENSE_PRESETS.forEach { (label, tpl) ->
                        FilterChip(
                            selected = description.contains(tpl),
                            onClick = {
                                if (!description.contains(tpl)) {
                                    description = if (description.isBlank()) tpl else "$description\n$tpl"
                                }
                            },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                if (isUploading) {
                    LinearWavyProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        amplitude = if (reduceMotion) 0f else 1f,
                        wavelength = 22.dp
                    )
                }

                when (outcome) {
                    is EditorUploadOutcome.Warnings -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "检测到上传警告",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                                outcome.warnings.forEach { warn ->
                                    Text(
                                        text = "• ${warn.message}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                    }

                    is EditorUploadOutcome.Failure -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = outcome.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }

                    else -> Unit
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (outcome is EditorUploadOutcome.Warnings && !isUploading) {
                    OutlinedButton(
                        onClick = {
                            onUpload(
                                filename.trim(),
                                description.lineSequence().firstOrNull()?.trim().orEmpty().ifBlank { "通过客户端上传图片" },
                                description.trim(),
                                true
                            )
                        },
                        enabled = filename.isNotBlank(),
                        shape = CircleShape
                    ) {
                        Text("忽略警告上传", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Button(
                    onClick = {
                        onUpload(
                            filename.trim(),
                            description.lineSequence().firstOrNull()?.trim().orEmpty().ifBlank { "通过客户端上传图片" },
                            description.trim(),
                            false
                        )
                    },
                    enabled = filename.isNotBlank() && !isUploading,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors()
                ) {
                    Text(if (isUploading) "上传中…" else "上传")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isUploading
            ) {
                Text("取消")
            }
        }
    )
}

internal data class PickedEditorImage(
    val uri: Uri,
    val suggestedFilename: String,
    val mimeType: String,
    val bytes: ByteArray
)

private const val MAX_EDITOR_UPLOAD_BYTES = 20 * 1024 * 1024

/**
 * Safely reads a picked image [Uri] off the main thread with a strict 20 MB cap so large gallery
 * items never cause OOM during multipart `action=upload`.
 */
internal suspend fun readPickedImageFromUri(
    context: Context,
    uri: Uri
): Result<PickedEditorImage> = withContext(Dispatchers.IO) {
    runCatching {
        val resolver = context.contentResolver
        val mimeType = resolver.getType(uri)?.trim()?.takeIf { it.isNotEmpty() } ?: "image/jpeg"
        var displayName = ""
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    displayName = cursor.getString(idx).orEmpty().trim()
                }
            }
        }
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)?.lowercase()
            ?.takeIf { it.isNotBlank() } ?: "jpg"
        val suggested = displayName.ifBlank { "THBWiki_upload_${System.currentTimeMillis()}.$ext" }
            .let { name -> if ('.' in name) name else "$name.$ext" }

        val input = resolver.openInputStream(uri) ?: throw IOException("无法读取所选图片文件")
        val bytes = input.use { stream ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(buf)
                if (read < 0) break
                total += read
                if (total > MAX_EDITOR_UPLOAD_BYTES) {
                    throw IOException("图片体积超过 20 MB 上限，请压缩后再上传")
                }
                out.write(buf, 0, read)
            }
            out.toByteArray()
        }
        if (bytes.isEmpty()) throw IOException("所选图片内容为空")
        PickedEditorImage(
            uri = uri,
            suggestedFilename = suggested,
            mimeType = mimeType,
            bytes = bytes
        )
    }
}
