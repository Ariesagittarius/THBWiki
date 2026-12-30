package cc.thbwiki.reader.ui.components.editor.json

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.json.JsonArrayItem
import cc.thbwiki.reader.data.json.JsonDiagnosticSeverity
import cc.thbwiki.reader.data.json.JsonDocumentEngine
import cc.thbwiki.reader.data.json.JsonIndentStyle
import cc.thbwiki.reader.data.json.JsonObjectEntry
import cc.thbwiki.reader.data.json.JsonPathSegment
import cc.thbwiki.reader.data.json.JsonTreeNode
import cc.thbwiki.reader.data.json.JsonValueKind
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

private sealed interface JsonSheetRequest {
    data class AddToObject(val containerPath: List<JsonPathSegment>, val existingKeys: Set<String>) : JsonSheetRequest
    data class AddToArray(val containerPath: List<JsonPathSegment>) : JsonSheetRequest
    data class EditObjectEntry(
        val containerPath: List<JsonPathSegment>,
        val index: Int,
        val entry: JsonObjectEntry,
        val siblingKeys: Set<String>
    ) : JsonSheetRequest
    data class EditArrayItem(
        val containerPath: List<JsonPathSegment>,
        val index: Int,
        val item: JsonArrayItem
    ) : JsonSheetRequest
    data class EditPrimitiveRoot(val node: JsonTreeNode) : JsonSheetRequest
}

/**
 * MD3E Visual JSON Editor modeled after THBWiki's structured JSON table/tree workflow.
 * Supports two-way lossless sync with Source mode, inline boolean toggles, nested expand/drill-down,
 * search filtering, reordering, formatting, and duplicate-key warnings.
 */
@Composable
fun JsonVisualEditorPane(
    rawJson: String,
    enabled: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onCommitJson: (String) -> Unit,
    onFormatJson: (minify: Boolean, sortKeys: Boolean) -> Unit,
    onJumpToSourceLine: (lineOneBased: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val parsed = remember(rawJson) { JsonDocumentEngine.parse(rawJson) }
    val rootNode = parsed.root
    val indentStyle = parsed.detectedIndent
    val warningCount = remember(parsed.diagnostics) {
        parsed.diagnostics.count { it.severity == JsonDiagnosticSeverity.WARNING }
    }

    var searchQuery by remember { mutableStateOf("") }
    val focusPath = remember { mutableStateListOf<JsonPathSegment>() }
    var expandedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var activeSheet by remember { mutableStateOf<JsonSheetRequest?>(null) }
    var overflowExpanded by remember { mutableStateOf(false) }

    fun commitTree(updatedRoot: JsonTreeNode, style: JsonIndentStyle = indentStyle) {
        onCommitJson(JsonDocumentEngine.serialize(updatedRoot, style))
    }

    // Clamp focusPath if structure changed externally
    val focusedNode = remember(rootNode, focusPath.toList()) {
        if (rootNode == null) {
            null
        } else {
            var resolved = JsonDocumentEngine.resolveNodeAtPath(rootNode, focusPath)
            while (resolved == null && focusPath.isNotEmpty()) {
                focusPath.removeAt(focusPath.lastIndex)
                resolved = JsonDocumentEngine.resolveNodeAtPath(rootNode, focusPath)
            }
            resolved ?: rootNode
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
    ) {
        // 1. Blank document state
        if (rawJson.isBlank()) {
            JsonEmptyStarterState(
                enabled = enabled,
                onCreateObject = { onCommitJson("{\n\t\n}") },
                onCreateArray = { onCommitJson("[\n\t\n]") },
                modifier = Modifier.fillMaxSize()
            )
            return@Column
        }

        // 2. Syntax error fallback state
        val err = parsed.firstError
        if (rootNode == null || err != null) {
            JsonSyntaxErrorState(
                line = err?.line ?: 1,
                column = err?.column ?: 1,
                message = err?.message ?: "JSON 语法错误",
                onJumpToSource = { onJumpToSourceLine(err?.line ?: 1) },
                modifier = Modifier.fillMaxSize()
            )
            return@Column
        }

        // 3. Compact top utility bar (Search + Undo/Redo + Actions)
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "筛选键或值",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    maxLines = 1
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "清除",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }

                IconButton(
                    onClick = onUndo,
                    enabled = enabled && canUndo,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = "撤销",
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onRedo,
                    enabled = enabled && canRedo,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Redo,
                        contentDescription = "重做",
                        modifier = Modifier.size(18.dp)
                    )
                }

                Box {
                    IconButton(
                        onClick = { overflowExpanded = true },
                        enabled = enabled,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "更多",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = overflowExpanded,
                        onDismissRequest = { overflowExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("格式化") },
                            leadingIcon = { Icon(Icons.Rounded.Code, null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                overflowExpanded = false
                                onFormatJson(false, false)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("压缩") },
                            leadingIcon = { Icon(Icons.Rounded.ExpandLess, null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                overflowExpanded = false
                                onFormatJson(true, false)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("按键排序") },
                            leadingIcon = { Icon(Icons.Rounded.SortByAlpha, null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                overflowExpanded = false
                                onFormatJson(false, true)
                            }
                        )
                    }
                }
            }
        }

        // 4. Breadcrumb bar when drilled into nested container
        AnimatedVisibility(visible = focusPath.isNotEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                BreadcrumbChip(
                    label = "根",
                    selected = false,
                    onClick = { focusPath.clear() }
                )
                focusPath.forEachIndexed { idx, seg ->
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    val segLabel = when (seg) {
                        is JsonPathSegment.ObjectKey -> seg.key.ifEmpty { "\"\"" }
                        is JsonPathSegment.ArrayIndex -> "[${seg.index}]"
                    }
                    val isLast = idx == focusPath.lastIndex
                    BreadcrumbChip(
                        label = segLabel,
                        selected = isLast,
                        onClick = {
                            if (!isLast) {
                                while (focusPath.size > idx + 1) {
                                    focusPath.removeAt(focusPath.lastIndex)
                                }
                            }
                        }
                    )
                }
            }
        }

        HorizontalDivider(
            thickness = 0.6.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        )

        // 5. Focused Container Body
        val currentFocusPath = focusPath.toList()
        when (val node = focusedNode) {
            is JsonTreeNode.ObjectNode -> {
                val query = searchQuery.trim()
                val indexedEntries = remember(node.entries, query) {
                    node.entries.mapIndexed { idx, entry -> idx to entry }.filter { (_, entry) ->
                        query.isEmpty() || matchesQuery(entry.key, entry.value, query)
                    }
                }
                val duplicateKeys = remember(node.entries) {
                    val seen = HashSet<String>()
                    val dupes = HashSet<String>()
                    node.entries.forEach { if (!seen.add(it.key)) dupes.add(it.key) }
                    dupes
                }

                ContainerHeaderStrip(
                    badge = "{}",
                    countText = if (query.isEmpty()) "${node.entries.size} 项" else "${indexedEntries.size}/${node.entries.size}",
                    warningCount = warningCount,
                    enabled = enabled,
                    onAdd = {
                        activeSheet = JsonSheetRequest.AddToObject(
                            containerPath = currentFocusPath,
                            existingKeys = node.entries.mapTo(HashSet()) { it.key }
                        )
                    }
                )

                if (indexedEntries.isEmpty()) {
                    EmptyFilterOrContainerBox(
                        label = if (query.isEmpty()) "空对象" else "无匹配项",
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 92.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        itemsIndexed(
                            items = indexedEntries,
                            key = { _, (origIdx, entry) -> "${entry.id}_$origIdx" }
                        ) { _, (origIdx, entry) ->
                            JsonObjectEntryCard(
                                entry = entry,
                                isDuplicateKey = entry.key in duplicateKeys,
                                canMoveUp = origIdx > 0 && query.isEmpty(),
                                canMoveDown = origIdx < node.entries.lastIndex && query.isEmpty(),
                                expanded = entry.id in expandedIds,
                                enabled = enabled,
                                onToggleExpand = {
                                    expandedIds = if (entry.id in expandedIds) expandedIds - entry.id else expandedIds + entry.id
                                },
                                onDrillIn = {
                                    focusPath.add(JsonPathSegment.ObjectKey(origIdx, entry.key))
                                    searchQuery = ""
                                },
                                onEdit = {
                                    val siblings = node.entries.filterIndexed { i, _ -> i != origIdx }
                                        .mapTo(HashSet()) { it.key }
                                    activeSheet = JsonSheetRequest.EditObjectEntry(
                                        containerPath = currentFocusPath,
                                        index = origIdx,
                                        entry = entry,
                                        siblingKeys = siblings
                                    )
                                },
                                onToggleBool = { nextBool ->
                                    val updated = JsonDocumentEngine.updateNodeAtPath(rootNode, currentFocusPath) { target ->
                                        val obj = target as? JsonTreeNode.ObjectNode ?: return@updateNodeAtPath target
                                        val list = obj.entries.toMutableList()
                                        if (origIdx in list.indices) {
                                            list[origIdx] = list[origIdx].copy(value = JsonTreeNode.BoolNode(nextBool))
                                        }
                                        JsonTreeNode.ObjectNode(list)
                                    }
                                    commitTree(updated)
                                },
                                onDuplicate = {
                                    val nextId = JsonDocumentEngine.nextUniqueId(rootNode)
                                    val copyKey = generateCopyKey(entry.key, node.entries.mapTo(HashSet()) { it.key })
                                    val updated = JsonDocumentEngine.updateNodeAtPath(rootNode, currentFocusPath) { target ->
                                        val obj = target as? JsonTreeNode.ObjectNode ?: return@updateNodeAtPath target
                                        val list = obj.entries.toMutableList()
                                        list.add((origIdx + 1).coerceAtMost(list.size), entry.copy(id = nextId, key = copyKey))
                                        JsonTreeNode.ObjectNode(list)
                                    }
                                    commitTree(updated)
                                },
                                onMove = { delta ->
                                    val targetIdx = origIdx + delta
                                    val updated = JsonDocumentEngine.updateNodeAtPath(rootNode, currentFocusPath) { target ->
                                        val obj = target as? JsonTreeNode.ObjectNode ?: return@updateNodeAtPath target
                                        if (origIdx !in obj.entries.indices || targetIdx !in obj.entries.indices) return@updateNodeAtPath target
                                        val list = obj.entries.toMutableList()
                                        val moved = list.removeAt(origIdx)
                                        list.add(targetIdx, moved)
                                        JsonTreeNode.ObjectNode(list)
                                    }
                                    commitTree(updated)
                                },
                                onDelete = {
                                    val updated = JsonDocumentEngine.updateNodeAtPath(rootNode, currentFocusPath) { target ->
                                        val obj = target as? JsonTreeNode.ObjectNode ?: return@updateNodeAtPath target
                                        val list = obj.entries.toMutableList()
                                        if (origIdx in list.indices) list.removeAt(origIdx)
                                        JsonTreeNode.ObjectNode(list)
                                    }
                                    commitTree(updated)
                                },
                                onAddChild = {
                                    val childPath = currentFocusPath + JsonPathSegment.ObjectKey(origIdx, entry.key)
                                    when (val v = entry.value) {
                                        is JsonTreeNode.ObjectNode -> {
                                            activeSheet = JsonSheetRequest.AddToObject(
                                                containerPath = childPath,
                                                existingKeys = v.entries.mapTo(HashSet()) { it.key }
                                            )
                                        }
                                        is JsonTreeNode.ArrayNode -> {
                                            activeSheet = JsonSheetRequest.AddToArray(containerPath = childPath)
                                        }
                                        else -> Unit
                                    }
                                }
                            )
                        }
                    }
                }
            }

            is JsonTreeNode.ArrayNode -> {
                val query = searchQuery.trim()
                val indexedItems = remember(node.items, query) {
                    node.items.mapIndexed { idx, item -> idx to item }.filter { (idx, item) ->
                        query.isEmpty() || matchesQuery("[$idx]", item.value, query)
                    }
                }

                ContainerHeaderStrip(
                    badge = "[]",
                    countText = if (query.isEmpty()) "${node.items.size} 项" else "${indexedItems.size}/${node.items.size}",
                    warningCount = warningCount,
                    enabled = enabled,
                    onAdd = {
                        activeSheet = JsonSheetRequest.AddToArray(containerPath = currentFocusPath)
                    }
                )

                if (indexedItems.isEmpty()) {
                    EmptyFilterOrContainerBox(
                        label = if (query.isEmpty()) "空数组" else "无匹配项",
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 92.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        itemsIndexed(
                            items = indexedItems,
                            key = { _, (origIdx, item) -> "${item.id}_$origIdx" }
                        ) { _, (origIdx, item) ->
                            JsonArrayItemCard(
                                index = origIdx,
                                item = item,
                                canMoveUp = origIdx > 0 && query.isEmpty(),
                                canMoveDown = origIdx < node.items.lastIndex && query.isEmpty(),
                                expanded = item.id in expandedIds,
                                enabled = enabled,
                                onToggleExpand = {
                                    expandedIds = if (item.id in expandedIds) expandedIds - item.id else expandedIds + item.id
                                },
                                onDrillIn = {
                                    focusPath.add(JsonPathSegment.ArrayIndex(origIdx))
                                    searchQuery = ""
                                },
                                onEdit = {
                                    activeSheet = JsonSheetRequest.EditArrayItem(
                                        containerPath = currentFocusPath,
                                        index = origIdx,
                                        item = item
                                    )
                                },
                                onToggleBool = { nextBool ->
                                    val updated = JsonDocumentEngine.updateNodeAtPath(rootNode, currentFocusPath) { target ->
                                        val arr = target as? JsonTreeNode.ArrayNode ?: return@updateNodeAtPath target
                                        val list = arr.items.toMutableList()
                                        if (origIdx in list.indices) {
                                            list[origIdx] = list[origIdx].copy(value = JsonTreeNode.BoolNode(nextBool))
                                        }
                                        JsonTreeNode.ArrayNode(list)
                                    }
                                    commitTree(updated)
                                },
                                onDuplicate = {
                                    val nextId = JsonDocumentEngine.nextUniqueId(rootNode)
                                    val updated = JsonDocumentEngine.updateNodeAtPath(rootNode, currentFocusPath) { target ->
                                        val arr = target as? JsonTreeNode.ArrayNode ?: return@updateNodeAtPath target
                                        val list = arr.items.toMutableList()
                                        list.add((origIdx + 1).coerceAtMost(list.size), item.copy(id = nextId))
                                        JsonTreeNode.ArrayNode(list)
                                    }
                                    commitTree(updated)
                                },
                                onMove = { delta ->
                                    val targetIdx = origIdx + delta
                                    val updated = JsonDocumentEngine.updateNodeAtPath(rootNode, currentFocusPath) { target ->
                                        val arr = target as? JsonTreeNode.ArrayNode ?: return@updateNodeAtPath target
                                        if (origIdx !in arr.items.indices || targetIdx !in arr.items.indices) return@updateNodeAtPath target
                                        val list = arr.items.toMutableList()
                                        val moved = list.removeAt(origIdx)
                                        list.add(targetIdx, moved)
                                        JsonTreeNode.ArrayNode(list)
                                    }
                                    commitTree(updated)
                                },
                                onDelete = {
                                    val updated = JsonDocumentEngine.updateNodeAtPath(rootNode, currentFocusPath) { target ->
                                        val arr = target as? JsonTreeNode.ArrayNode ?: return@updateNodeAtPath target
                                        val list = arr.items.toMutableList()
                                        if (origIdx in list.indices) list.removeAt(origIdx)
                                        JsonTreeNode.ArrayNode(list)
                                    }
                                    commitTree(updated)
                                },
                                onAddChild = {
                                    val childPath = currentFocusPath + JsonPathSegment.ArrayIndex(origIdx)
                                    when (val v = item.value) {
                                        is JsonTreeNode.ObjectNode -> {
                                            activeSheet = JsonSheetRequest.AddToObject(
                                                containerPath = childPath,
                                                existingKeys = v.entries.mapTo(HashSet()) { it.key }
                                            )
                                        }
                                        is JsonTreeNode.ArrayNode -> {
                                            activeSheet = JsonSheetRequest.AddToArray(containerPath = childPath)
                                        }
                                        else -> Unit
                                    }
                                }
                            )
                        }
                    }
                }
            }

            else -> {
                if (node != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(20.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(enabled = enabled) {
                                    activeSheet = JsonSheetRequest.EditPrimitiveRoot(node)
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    JsonTypeBadge(kind = node.kind)
                                    Text(
                                        text = summarizeValue(node),
                                        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = ThbCodeFontFamily),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "编辑",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 6. Add / Edit Bottom Sheet
    val sheet = activeSheet
    if (sheet != null && rootNode != null) {
        JsonNodeEditSheet(
            request = sheet,
            onDismiss = { activeSheet = null },
            onSave = { newKey, newValue ->
                val nextId = JsonDocumentEngine.nextUniqueId(rootNode)
                val updated = when (sheet) {
                    is JsonSheetRequest.AddToObject -> {
                        JsonDocumentEngine.updateNodeAtPath(rootNode, sheet.containerPath) { target ->
                            val obj = target as? JsonTreeNode.ObjectNode ?: return@updateNodeAtPath target
                            JsonTreeNode.ObjectNode(obj.entries + JsonObjectEntry(nextId, newKey, newValue))
                        }
                    }
                    is JsonSheetRequest.AddToArray -> {
                        JsonDocumentEngine.updateNodeAtPath(rootNode, sheet.containerPath) { target ->
                            val arr = target as? JsonTreeNode.ArrayNode ?: return@updateNodeAtPath target
                            JsonTreeNode.ArrayNode(arr.items + JsonArrayItem(nextId, newValue))
                        }
                    }
                    is JsonSheetRequest.EditObjectEntry -> {
                        JsonDocumentEngine.updateNodeAtPath(rootNode, sheet.containerPath) { target ->
                            val obj = target as? JsonTreeNode.ObjectNode ?: return@updateNodeAtPath target
                            val list = obj.entries.toMutableList()
                            if (sheet.index in list.indices) {
                                list[sheet.index] = list[sheet.index].copy(key = newKey, value = newValue)
                            }
                            JsonTreeNode.ObjectNode(list)
                        }
                    }
                    is JsonSheetRequest.EditArrayItem -> {
                        JsonDocumentEngine.updateNodeAtPath(rootNode, sheet.containerPath) { target ->
                            val arr = target as? JsonTreeNode.ArrayNode ?: return@updateNodeAtPath target
                            val list = arr.items.toMutableList()
                            if (sheet.index in list.indices) {
                                list[sheet.index] = list[sheet.index].copy(value = newValue)
                            }
                            JsonTreeNode.ArrayNode(list)
                        }
                    }
                    is JsonSheetRequest.EditPrimitiveRoot -> newValue
                }
                commitTree(updated)
                activeSheet = null
            },
            onDelete = when (sheet) {
                is JsonSheetRequest.EditObjectEntry -> {
                    {
                        val updated = JsonDocumentEngine.updateNodeAtPath(rootNode, sheet.containerPath) { target ->
                            val obj = target as? JsonTreeNode.ObjectNode ?: return@updateNodeAtPath target
                            val list = obj.entries.toMutableList()
                            if (sheet.index in list.indices) list.removeAt(sheet.index)
                            JsonTreeNode.ObjectNode(list)
                        }
                        commitTree(updated)
                        activeSheet = null
                    }
                }
                is JsonSheetRequest.EditArrayItem -> {
                    {
                        val updated = JsonDocumentEngine.updateNodeAtPath(rootNode, sheet.containerPath) { target ->
                            val arr = target as? JsonTreeNode.ArrayNode ?: return@updateNodeAtPath target
                            val list = arr.items.toMutableList()
                            if (sheet.index in list.indices) list.removeAt(sheet.index)
                            JsonTreeNode.ArrayNode(list)
                        }
                        commitTree(updated)
                        activeSheet = null
                    }
                }
                else -> null
            }
        )
    }
}

@Composable
private fun ContainerHeaderStrip(
    badge: String,
    countText: String,
    warningCount: Int,
    enabled: Boolean,
    onAdd: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.secondaryContainer
        ) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = ThbCodeFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        Text(
            text = countText,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (warningCount > 0) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.tertiaryContainer
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "重复键 $warningCount",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        FilledTonalButton(
            onClick = onAdd,
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            modifier = Modifier.height(30.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(3.dp))
            Text(
                text = "新增",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
            )
        }
    }
}

@Composable
private fun JsonObjectEntryCard(
    entry: JsonObjectEntry,
    isDuplicateKey: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    expanded: Boolean,
    enabled: Boolean,
    onToggleExpand: () -> Unit,
    onDrillIn: () -> Unit,
    onEdit: () -> Unit,
    onToggleBool: (Boolean) -> Unit,
    onDuplicate: () -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
    onAddChild: () -> Unit
) {
    val isContainer = entry.value is JsonTreeNode.ObjectNode || entry.value is JsonTreeNode.ArrayNode
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (isDuplicateKey) 1.dp else 0.6.dp,
            color = if (isDuplicateKey) {
                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) {
                if (isContainer) onToggleExpand() else onEdit()
            }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
            ) {
                if (isContainer) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandMore else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = entry.key.ifEmpty { "\"\"" },
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = ThbCodeFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            ),
                            color = if (isDuplicateKey) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        JsonTypeBadge(kind = entry.value.kind, count = containerCount(entry.value))
                    }

                    if (entry.value !is JsonTreeNode.BoolNode) {
                        JsonValuePreviewText(node = entry.value)
                    }
                }

                if (entry.value is JsonTreeNode.BoolNode) {
                    Switch(
                        checked = entry.value.value,
                        onCheckedChange = onToggleBool,
                        enabled = enabled
                    )
                } else if (isContainer) {
                    IconButton(
                        onClick = onDrillIn,
                        enabled = enabled,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "进入",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        enabled = enabled,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "操作",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    JsonRowActionMenu(
                        expanded = menuExpanded,
                        isContainer = isContainer,
                        canMoveUp = canMoveUp,
                        canMoveDown = canMoveDown,
                        onDismiss = { menuExpanded = false },
                        onEdit = onEdit,
                        onAddChild = onAddChild,
                        onDuplicate = onDuplicate,
                        onMoveUp = { onMove(-1) },
                        onMoveDown = { onMove(1) },
                        onDelete = onDelete
                    )
                }
            }

            if (isContainer && expanded) {
                JsonInlineChildPreview(
                    node = entry.value,
                    onDrillIn = onDrillIn
                )
            }
        }
    }
}

@Composable
private fun JsonArrayItemCard(
    index: Int,
    item: JsonArrayItem,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    expanded: Boolean,
    enabled: Boolean,
    onToggleExpand: () -> Unit,
    onDrillIn: () -> Unit,
    onEdit: () -> Unit,
    onToggleBool: (Boolean) -> Unit,
    onDuplicate: () -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
    onAddChild: () -> Unit
) {
    val isContainer = item.value is JsonTreeNode.ObjectNode || item.value is JsonTreeNode.ArrayNode
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) {
                if (isContainer) onToggleExpand() else onEdit()
            }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = "#$index",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = ThbCodeFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    JsonTypeBadge(kind = item.value.kind, count = containerCount(item.value))
                    if (item.value !is JsonTreeNode.BoolNode) {
                        JsonValuePreviewText(node = item.value)
                    }
                }

                if (item.value is JsonTreeNode.BoolNode) {
                    Switch(
                        checked = item.value.value,
                        onCheckedChange = onToggleBool,
                        enabled = enabled
                    )
                } else if (isContainer) {
                    IconButton(
                        onClick = onDrillIn,
                        enabled = enabled,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "进入",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        enabled = enabled,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "操作",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    JsonRowActionMenu(
                        expanded = menuExpanded,
                        isContainer = isContainer,
                        canMoveUp = canMoveUp,
                        canMoveDown = canMoveDown,
                        onDismiss = { menuExpanded = false },
                        onEdit = onEdit,
                        onAddChild = onAddChild,
                        onDuplicate = onDuplicate,
                        onMoveUp = { onMove(-1) },
                        onMoveDown = { onMove(1) },
                        onDelete = onDelete
                    )
                }
            }

            if (isContainer && expanded) {
                JsonInlineChildPreview(
                    node = item.value,
                    onDrillIn = onDrillIn
                )
            }
        }
    }
}

@Composable
private fun JsonInlineChildPreview(
    node: JsonTreeNode,
    onDrillIn: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.65f))
            .clickable(onClick = onDrillIn)
            .padding(start = 18.dp, end = 12.dp, top = 6.dp, bottom = 8.dp)
    ) {
        when (node) {
            is JsonTreeNode.ObjectNode -> {
                if (node.entries.isEmpty()) {
                    Text(
                        text = "空对象",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    node.entries.take(6).forEach { child ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = child.key,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = ThbCodeFontFamily,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(0.45f, fill = false)
                            )
                            Text(
                                text = ":",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = summarizeValue(child.value),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (node.entries.size > 6) {
                        Text(
                            text = "其余 ${node.entries.size - 6} 项…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            is JsonTreeNode.ArrayNode -> {
                if (node.items.isEmpty()) {
                    Text(
                        text = "空数组",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    node.items.take(6).forEachIndexed { idx, child ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "[$idx]",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = summarizeValue(child.value),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (node.items.size > 6) {
                        Text(
                            text = "其余 ${node.items.size - 6} 项…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            else -> Unit
        }
    }
}

@Composable
private fun JsonRowActionMenu(
    expanded: Boolean,
    isContainer: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onAddChild: () -> Unit,
    onDuplicate: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("编辑") },
            leadingIcon = { Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(18.dp)) },
            onClick = { onDismiss(); onEdit() }
        )
        if (isContainer) {
            DropdownMenuItem(
                text = { Text("新增子项") },
                leadingIcon = { Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp)) },
                onClick = { onDismiss(); onAddChild() }
            )
        }
        DropdownMenuItem(
            text = { Text("复制") },
            leadingIcon = { Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(18.dp)) },
            onClick = { onDismiss(); onDuplicate() }
        )
        if (canMoveUp) {
            DropdownMenuItem(
                text = { Text("上移") },
                leadingIcon = { Icon(Icons.Rounded.ArrowUpward, null, modifier = Modifier.size(18.dp)) },
                onClick = { onDismiss(); onMoveUp() }
            )
        }
        if (canMoveDown) {
            DropdownMenuItem(
                text = { Text("下移") },
                leadingIcon = { Icon(Icons.Rounded.ArrowDownward, null, modifier = Modifier.size(18.dp)) },
                onClick = { onDismiss(); onMoveDown() }
            )
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
        DropdownMenuItem(
            text = { Text("删除", color = MaterialTheme.colorScheme.error) },
            leadingIcon = {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            },
            onClick = { onDismiss(); onDelete() }
        )
    }
}

@Composable
private fun JsonTypeBadge(
    kind: JsonValueKind,
    count: Int? = null
) {
    val label = when {
        kind == JsonValueKind.OBJECT && count != null -> "{$count}"
        kind == JsonValueKind.ARRAY && count != null -> "[$count]"
        else -> kind.badge
    }
    val container = when (kind) {
        JsonValueKind.STRING -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
        JsonValueKind.NUMBER -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
        JsonValueKind.BOOLEAN -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
        JsonValueKind.NULL -> MaterialTheme.colorScheme.surfaceContainerHighest
        JsonValueKind.OBJECT, JsonValueKind.ARRAY -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fg = when (kind) {
        JsonValueKind.STRING -> MaterialTheme.colorScheme.onTertiaryContainer
        JsonValueKind.NUMBER -> MaterialTheme.colorScheme.onSecondaryContainer
        JsonValueKind.BOOLEAN -> MaterialTheme.colorScheme.onPrimaryContainer
        JsonValueKind.NULL -> MaterialTheme.colorScheme.onSurfaceVariant
        JsonValueKind.OBJECT, JsonValueKind.ARRAY -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = container
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = ThbCodeFontFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium
            ),
            color = fg,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun JsonValuePreviewText(node: JsonTreeNode) {
    val color = when (node) {
        is JsonTreeNode.StringNode -> MaterialTheme.colorScheme.onSurface
        is JsonTreeNode.NumberNode -> MaterialTheme.colorScheme.secondary
        is JsonTreeNode.NullNode -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = summarizeValue(node),
        style = MaterialTheme.typography.bodySmall.copy(
            fontFamily = ThbCodeFontFamily,
            fontStyle = if (node is JsonTreeNode.NullNode) FontStyle.Italic else FontStyle.Normal,
            fontSize = 12.5.sp
        ),
        color = color,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun BreadcrumbChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = ThbCodeFontFamily,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun JsonNodeEditSheet(
    request: JsonSheetRequest,
    onDismiss: () -> Unit,
    onSave: (key: String, value: JsonTreeNode) -> Unit,
    onDelete: (() -> Unit)?
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val needsKey = request is JsonSheetRequest.AddToObject || request is JsonSheetRequest.EditObjectEntry
    val existingKeys = when (request) {
        is JsonSheetRequest.AddToObject -> request.existingKeys
        is JsonSheetRequest.EditObjectEntry -> request.siblingKeys
        else -> emptySet()
    }
    val initialKey = when (request) {
        is JsonSheetRequest.EditObjectEntry -> request.entry.key
        else -> ""
    }
    val initialNode: JsonTreeNode = when (request) {
        is JsonSheetRequest.EditObjectEntry -> request.entry.value
        is JsonSheetRequest.EditArrayItem -> request.item.value
        is JsonSheetRequest.EditPrimitiveRoot -> request.node
        else -> JsonTreeNode.StringNode("")
    }

    var keyText by remember(request) { mutableStateOf(initialKey) }
    var kind by remember(request) { mutableStateOf(initialNode.kind) }
    var strText by remember(request) {
        mutableStateOf(
            when (initialNode) {
                is JsonTreeNode.StringNode -> initialNode.value
                is JsonTreeNode.NumberNode -> initialNode.raw
                is JsonTreeNode.BoolNode -> initialNode.value.toString()
                else -> ""
            }
        )
    }
    var numText by remember(request) {
        mutableStateOf(
            when (initialNode) {
                is JsonTreeNode.NumberNode -> initialNode.raw
                is JsonTreeNode.StringNode -> if (JsonDocumentEngine.isValidJsonNumber(initialNode.value)) initialNode.value else "0"
                else -> "0"
            }
        )
    }
    var boolVal by remember(request) {
        mutableStateOf((initialNode as? JsonTreeNode.BoolNode)?.value ?: false)
    }

    val isDuplicateKey = needsKey && keyText in existingKeys
    val isNumberValid = kind != JsonValueKind.NUMBER || JsonDocumentEngine.isValidJsonNumber(numText)
    val canSave = isNumberValid

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Text(
                text = if (onDelete != null || request is JsonSheetRequest.EditPrimitiveRoot) "编辑" else "新增",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )

            if (needsKey) {
                OutlinedTextField(
                    value = keyText,
                    onValueChange = { keyText = it },
                    label = { Text("键名") },
                    singleLine = true,
                    isError = isDuplicateKey,
                    supportingText = if (isDuplicateKey) {
                        { Text("当前对象已有同名键") }
                    } else null,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = ThbCodeFontFamily),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                JsonValueKind.entries.forEach { option ->
                    FilterChip(
                        selected = kind == option,
                        onClick = { kind = option },
                        label = { Text(option.label, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }

            when (kind) {
                JsonValueKind.STRING -> {
                    OutlinedTextField(
                        value = strText,
                        onValueChange = { strText = it },
                        label = { Text("文本值") },
                        minLines = 1,
                        maxLines = 6,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = ThbCodeFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                JsonValueKind.NUMBER -> {
                    OutlinedTextField(
                        value = numText,
                        onValueChange = { numText = it },
                        label = { Text("数值") },
                        singleLine = true,
                        isError = !isNumberValid,
                        supportingText = if (!isNumberValid) {
                            { Text("无效 JSON 数值") }
                        } else null,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = ThbCodeFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                JsonValueKind.BOOLEAN -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = boolVal,
                            onClick = { boolVal = true },
                            label = { Text("true", fontFamily = ThbCodeFontFamily) }
                        )
                        FilterChip(
                            selected = !boolVal,
                            onClick = { boolVal = false },
                            label = { Text("false", fontFamily = ThbCodeFontFamily) }
                        )
                    }
                }
                JsonValueKind.NULL, JsonValueKind.OBJECT, JsonValueKind.ARRAY -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = when (kind) {
                                JsonValueKind.NULL -> "null"
                                JsonValueKind.OBJECT -> if (initialNode is JsonTreeNode.ObjectNode) "{ ${initialNode.entries.size} 项 }" else "{}"
                                JsonValueKind.ARRAY -> if (initialNode is JsonTreeNode.ArrayNode) "[ ${initialNode.items.size} 项 ]" else "[]"
                                else -> ""
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = ThbCodeFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 12.dp)
            ) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("删除", color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) {
                    Text("取消")
                }
                Button(
                    enabled = canSave,
                    onClick = {
                        val resultNode = when (kind) {
                            JsonValueKind.STRING -> JsonTreeNode.StringNode(strText)
                            JsonValueKind.NUMBER -> JsonTreeNode.NumberNode(numText.trim())
                            JsonValueKind.BOOLEAN -> JsonTreeNode.BoolNode(boolVal)
                            JsonValueKind.NULL -> JsonTreeNode.NullNode
                            JsonValueKind.OBJECT -> (initialNode as? JsonTreeNode.ObjectNode)
                                ?: JsonTreeNode.ObjectNode(emptyList())
                            JsonValueKind.ARRAY -> (initialNode as? JsonTreeNode.ArrayNode)
                                ?: JsonTreeNode.ArrayNode(emptyList())
                        }
                        onSave(keyText, resultNode)
                    }
                ) {
                    Text("保存")
                }
            }
        }
    }
}

@Composable
private fun JsonSyntaxErrorState(
    line: Int,
    column: Int,
    message: String,
    onJumpToSource: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.padding(24.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(20.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = "第 $line 行 第 $column 列",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = ThbCodeFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                FilledTonalButton(onClick = onJumpToSource) {
                    Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("定位源码")
                }
            }
        }
    }
}

@Composable
private fun JsonEmptyStarterState(
    enabled: Boolean,
    onCreateObject: () -> Unit,
    onCreateArray: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.padding(24.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(onClick = onCreateObject, enabled = enabled) {
                Text("新建对象 {}")
            }
            FilledTonalButton(onClick = onCreateArray, enabled = enabled) {
                Text("新建数组 []")
            }
        }
    }
}

@Composable
private fun EmptyFilterOrContainerBox(
    label: String,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.heightIn(min = 120.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun containerCount(node: JsonTreeNode): Int? = when (node) {
    is JsonTreeNode.ObjectNode -> node.entries.size
    is JsonTreeNode.ArrayNode -> node.items.size
    else -> null
}

private fun summarizeValue(node: JsonTreeNode): String = when (node) {
    is JsonTreeNode.StringNode -> node.value.ifEmpty { "\"\"" }
    is JsonTreeNode.NumberNode -> node.raw
    is JsonTreeNode.BoolNode -> if (node.value) "true" else "false"
    JsonTreeNode.NullNode -> "null"
    is JsonTreeNode.ObjectNode -> {
        if (node.entries.isEmpty()) "{}"
        else node.entries.take(3).joinToString(", ") { it.key } +
            if (node.entries.size > 3) " …" else ""
    }
    is JsonTreeNode.ArrayNode -> {
        if (node.items.isEmpty()) "[]"
        else node.items.take(3).joinToString(", ") { summarizeValue(it.value) } +
            if (node.items.size > 3) " …" else ""
    }
}

private fun matchesQuery(label: String, node: JsonTreeNode, query: String): Boolean {
    if (label.contains(query, ignoreCase = true)) return true
    return when (node) {
        is JsonTreeNode.StringNode -> node.value.contains(query, ignoreCase = true)
        is JsonTreeNode.NumberNode -> node.raw.contains(query, ignoreCase = true)
        is JsonTreeNode.BoolNode -> node.value.toString().contains(query, ignoreCase = true)
        JsonTreeNode.NullNode -> "null".contains(query, ignoreCase = true)
        is JsonTreeNode.ObjectNode -> node.entries.any { matchesQuery(it.key, it.value, query) }
        is JsonTreeNode.ArrayNode -> node.items.any { matchesQuery("", it.value, query) }
    }
}

private fun generateCopyKey(base: String, existing: Set<String>): String {
    var candidate = "${base}_copy"
    var n = 2
    while (candidate in existing) {
        candidate = "${base}_copy$n"
        n++
    }
    return candidate
}
