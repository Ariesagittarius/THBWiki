package cc.thbwiki.reader.ui.components.editor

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.editor.CachedBoilerplateCatalog
import cc.thbwiki.reader.data.editor.ThbActiveFormAssist
import cc.thbwiki.reader.data.editor.ThbBoilerplateGroup
import cc.thbwiki.reader.data.editor.ThbFormEditRepository
import cc.thbwiki.reader.data.editor.ThbPageBoilerplateEntry
import cc.thbwiki.reader.data.editor.ThbSuggestListEntry
import cc.thbwiki.reader.data.editor.ThbSuggestRule
import kotlinx.coroutines.launch
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Official THBWiki Page Boilerplate (`模板:页面模板/...`) & Initial Snippet (`MediaWiki:Suggest-list-*初始建议`)
 * browser and inserter sheet. Designed with a compact, geek/code-editor aesthetic and zero layout jank.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorPageBoilerplateSheet(
    formEditRepository: ThbFormEditRepository,
    currentWikitext: String,
    pageTitle: String,
    hasExistingContent: Boolean,
    initialTab: Int = 0,
    onReplaceFullText: (wikitext: String, boilerplateTitle: String) -> Unit,
    onInsertAtCursor: (wikitext: String, label: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val scope = rememberCoroutineScope()

    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    var catalog by remember { mutableStateOf<CachedBoilerplateCatalog?>(null) }
    var isLoadingCatalog by remember { mutableStateOf(true) }
    var selectedGroup by remember { mutableStateOf<ThbBoilerplateGroup?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    var selectedEntry by remember { mutableStateOf<ThbPageBoilerplateEntry?>(null) }
    var loadedPreview by remember { mutableStateOf<String?>(null) }
    var isLoadingPreview by remember { mutableStateOf(false) }
    var previewError by remember { mutableStateOf<String?>(null) }
    var pendingReplaceConfirm by remember { mutableStateOf<Pair<String, String>?>(null) }

    var snippetGroups by remember { mutableStateOf<List<Pair<ThbSuggestRule, List<ThbSuggestListEntry>>>>(emptyList()) }
    var isLoadingSnippets by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        isLoadingCatalog = true
        catalog = formEditRepository.fetchBoilerplateCatalog(forceRefresh = false)
        isLoadingCatalog = false
    }

    LaunchedEffect(activeTab, currentWikitext, pageTitle) {
        if (activeTab == 1 && snippetGroups.isEmpty()) {
            isLoadingSnippets = true
            snippetGroups = formEditRepository.fetchInitialSnippetGroups(currentWikitext, pageTitle)
            isLoadingSnippets = false
        }
    }

    LaunchedEffect(selectedEntry?.fullTitle) {
        val entry = selectedEntry ?: return@LaunchedEffect
        isLoadingPreview = true
        previewError = null
        loadedPreview = null
        val content = formEditRepository.fetchBoilerplateContent(entry.fullTitle, forceRefresh = false)
        if (content.isNullOrBlank()) {
            previewError = "未能拉取 ${entry.fullTitle} 内容，请检查网络后重试。"
        } else {
            loadedPreview = content
        }
        isLoadingPreview = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "页面模板与片段",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        scope.launch {
                            if (activeTab == 0) {
                                isLoadingCatalog = true
                                catalog = formEditRepository.fetchBoilerplateCatalog(forceRefresh = true)
                                isLoadingCatalog = false
                            } else {
                                isLoadingSnippets = true
                                formEditRepository.getSuggestIndex(forceRefresh = true)
                                snippetGroups = formEditRepository.fetchInitialSnippetGroups(currentWikitext, pageTitle)
                                isLoadingSnippets = false
                            }
                        }
                    }
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "刷新主站定义", modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭", modifier = Modifier.size(19.dp))
                }
            }

            // Tab chips
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    shape = RoundedCornerShape(8.dp),
                    label = {
                        Text(
                            text = "页面模板 (${catalog?.entries?.size ?: 23})",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                )
                FilterChip(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    shape = RoundedCornerShape(8.dp),
                    label = {
                        Text(
                            text = "初始片段",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                )
            }

            if (activeTab == 0) {
                // Search & group filter
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("搜索模板名或分类", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    item(key = "grp_all") {
                        FilterChip(
                            selected = selectedGroup == null,
                            onClick = { selectedGroup = null },
                            shape = CircleShape,
                            label = { Text("全部", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                    items(ThbBoilerplateGroup.entries, key = { it.name }) { grp ->
                        FilterChip(
                            selected = selectedGroup == grp,
                            onClick = { selectedGroup = if (selectedGroup == grp) null else grp },
                            shape = CircleShape,
                            label = { Text(grp.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                // Preview panel for currently selected boilerplate
                selectedEntry?.let { entry ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = entry.fullTitle,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = ThbCodeFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = entry.group.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            when {
                                isLoadingPreview -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    ) {
                                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                        Text(
                                            text = "加载模板中…",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                previewError != null -> {
                                    Text(
                                        text = previewError.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                                !loadedPreview.isNullOrBlank() -> {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 150.dp)
                                    ) {
                                        Text(
                                            text = loadedPreview.orEmpty().trimEnd(),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = ThbCodeFontFamily,
                                                lineHeight = 15.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier
                                                .verticalScroll(rememberScrollState())
                                                .padding(8.dp)
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                val code = loadedPreview ?: return@OutlinedButton
                                                onInsertAtCursor(code, entry.name)
                                                onDismiss()
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("光标处插入", maxLines = 1)
                                        }
                                        Button(
                                            onClick = {
                                                val code = loadedPreview ?: return@Button
                                                if (hasExistingContent) {
                                                    pendingReplaceConfirm = code to entry.fullTitle
                                                } else {
                                                    onReplaceFullText(code, entry.fullTitle)
                                                    onDismiss()
                                                }
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("替换全文", maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Catalog list
                val filteredEntries = remember(catalog, selectedGroup, searchQuery) {
                    val all = catalog?.entries.orEmpty()
                    val q = searchQuery.trim().lowercase()
                    all.filter { entry ->
                        (selectedGroup == null || entry.group == selectedGroup) &&
                            (q.isEmpty() || entry.name.lowercase().contains(q) || entry.group.label.lowercase().contains(q))
                    }
                }

                if (isLoadingCatalog && filteredEntries.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredEntries, key = { it.fullTitle }) { entry ->
                            val isSelected = selectedEntry?.fullTitle == entry.fullTitle
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLowest
                                },
                                border = BorderStroke(
                                    width = if (isSelected) 1.dp else 0.5.dp,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedEntry = entry }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Description,
                                        contentDescription = null,
                                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.name,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = entry.fullTitle,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ) {
                                        Text(
                                            text = entry.group.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Tab 1: Official Initial / Section Snippets (`MediaWiki:Suggest-list-*初始建议`)
                if (isLoadingSnippets) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                    }
                } else if (snippetGroups.isEmpty()) {
                    Text(
                        text = "暂无初始片段",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        snippetGroups.forEach { (rule, entries) ->
                            item(key = "hdr_${rule.listName}") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(top = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = rule.listName,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (rule.categories.isNotEmpty()) {
                                        Text(
                                            text = rule.categories.take(3).joinToString(" / "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            items(entries, key = { "${rule.listName}_${it.display}" }) { item ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onInsertAtCursor(item.insertValue, item.display)
                                            onDismiss()
                                        }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = item.display,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = item.insertValue.trimEnd(),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = ThbCodeFontFamily,
                                                lineHeight = 15.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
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

    pendingReplaceConfirm?.let { (code, fullTitle) ->
        AlertDialog(
            onDismissRequest = { pendingReplaceConfirm = null },
            title = { Text("替换全文？") },
            text = {
                Text(
                    text = "当前内容将被「$fullTitle」替换，可随时撤销。",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingReplaceConfirm = null
                        onReplaceFullText(code, fullTitle)
                        onDismiss()
                    }
                ) {
                    Text("确认替换")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingReplaceConfirm = null }) {
                    Text("取消")
                }
            }
        )
    }
}

/**
 * Compact geek-style dialog displaying THBWiki's official Form Edit Extension 0.7.2 parameter
 * & category guidance (`MediaWiki:Edit-hint-definition`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorEditHintDialog(
    assist: ThbActiveFormAssist,
    onOpenBoilerplateSheet: () -> Unit,
    onDismiss: () -> Unit
) {
    val paramHint = assist.activeParamHint
    val generalHint = assist.categoryGeneralHint

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = if (paramHint != null) {
                    "参数说明 · ${assist.activeParamName ?: paramHint.paramName}"
                } else {
                    "表单说明"
                },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (assist.inferredCategories.isNotEmpty() || paramHint != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        paramHint?.section?.takeIf { it.isNotBlank() }?.let { sec ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = sec,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (paramHint?.supportsNumberedSuffix == true) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Text(
                                    text = "支持递增编号 (@)",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        assist.matchedSuggestListName?.let { listName ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "建议表: $listName",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                if (paramHint != null) {
                    SelectionContainer {
                        Text(
                            text = paramHint.hintText,
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (generalHint != null) {
                    if (paramHint != null) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    }
                    Text(
                        text = "通用说明（${generalHint.section}）",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SelectionContainer {
                        Text(
                            text = generalHint.hintText,
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = "来源：MediaWiki:Edit-hint-definition",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                )
            }
        },
        confirmButton = {
            FilledTonalButton(onClick = onDismiss) {
                Text("知道了")
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onOpenBoilerplateSheet()
                }
            ) {
                Text("模板与片段")
            }
        }
    )
}
