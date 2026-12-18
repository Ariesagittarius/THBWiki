package cc.thbwiki.reader.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.SavedSmwPreset
import cc.thbwiki.reader.data.model.SmwFilterCondition
import cc.thbwiki.reader.data.model.SmwOperator
import cc.thbwiki.reader.data.model.SmwQuerySpec
import cc.thbwiki.reader.data.model.SmwResultItem
import cc.thbwiki.reader.data.model.SmwSearchCatalog
import cc.thbwiki.reader.data.model.SmwSearchTemplate
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.ExpressiveSpringCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

internal object AdvancedSearchSessionCache {
    var selectedTemplateId: String = "custom"
    var conditions: List<SmwFilterCondition> = emptyList()
    var sortProperty: String? = null
    var sortDesc: Boolean = true
    var results: List<SmwResultItem> = emptyList()
    var nextOffset: Int? = null
    var queryTimeSec: Float? = null
    var hasExecuted: Boolean = false
    var builderExpanded: Boolean = true
    var autoRunPending: Boolean = false
    var pivotVersion: Int by mutableIntStateOf(0)

    fun applyPivotRequest(req: cc.thbwiki.reader.data.model.SmwPivotRequest) {
        selectedTemplateId = req.templateId ?: "custom"
        conditions = req.conditions.map { it.copy(id = UUID.randomUUID().toString()) }
        sortProperty = null
        sortDesc = true
        results = emptyList()
        nextOffset = null
        queryTimeSec = null
        hasExecuted = false
        builderExpanded = true
        autoRunPending = true
        pivotVersion++
    }
}

private enum class SmwResultStage {
    IDLE,
    LOADING,
    RESULTS,
    EMPTY,
    ERROR
}

private fun templateIcon(templateId: String): ImageVector = when (templateId) {
    "album" -> Icons.Rounded.Album
    "track" -> Icons.Rounded.MusicNote
    "character" -> Icons.Rounded.Person
    "game" -> Icons.Rounded.SportsEsports
    "doujinshi" -> Icons.AutoMirrored.Rounded.MenuBook
    "circle" -> Icons.Rounded.Groups
    "event" -> Icons.Rounded.Event
    else -> Icons.Rounded.Tune
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AdvancedSearchPane(
    repository: WikiRepository,
    onOpenArticle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val savedPresets by repository.preferences.savedSmwPresets.collectAsState(initial = emptyList())

    var selectedTemplateId by remember { mutableStateOf(AdvancedSearchSessionCache.selectedTemplateId) }
    val activeTemplate = remember(selectedTemplateId) { SmwSearchCatalog.findTemplate(selectedTemplateId) }

    var conditions by remember { mutableStateOf(AdvancedSearchSessionCache.conditions) }
    var sortProperty by remember { mutableStateOf(AdvancedSearchSessionCache.sortProperty) }
    var sortDesc by remember { mutableStateOf(AdvancedSearchSessionCache.sortDesc) }
    var results by remember { mutableStateOf(AdvancedSearchSessionCache.results) }
    var nextOffset by remember { mutableStateOf(AdvancedSearchSessionCache.nextOffset) }
    var queryTimeSec by remember { mutableStateOf(AdvancedSearchSessionCache.queryTimeSec) }
    var hasExecuted by remember { mutableStateOf(AdvancedSearchSessionCache.hasExecuted) }
    var builderExpanded by remember { mutableStateOf(AdvancedSearchSessionCache.builderExpanded) }

    var isLoading by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showRawQuery by remember { mutableStateOf(false) }
    var copiedNotice by remember { mutableStateOf(false) }
    var filterChromeVisible by remember { mutableStateOf(true) }
    val smwResultsListState = rememberLazyListState()

    val filterAutoHideNestedScroll = remember {
        object : NestedScrollConnection {
            private var accumulatedDy = 0f
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy != 0f) {
                    if ((dy > 0f && accumulatedDy < 0f) || (dy < 0f && accumulatedDy > 0f)) {
                        accumulatedDy = 0f
                    }
                    accumulatedDy += dy
                    if (accumulatedDy < -32f && filterChromeVisible) {
                        filterChromeVisible = false
                        accumulatedDy = 0f
                    } else if (accumulatedDy > 18f && !filterChromeVisible) {
                        filterChromeVisible = true
                        accumulatedDy = 0f
                    }
                }
                return Offset.Zero
            }
        }
    }

    // Sheet & Dialog states
    var editingCondition by remember { mutableStateOf<SmwFilterCondition?>(null) }
    var showConditionSheet by remember { mutableStateOf(false) }
    var prefillPropertyForNew by remember { mutableStateOf<String?>(null) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }

    fun syncCache() {
        AdvancedSearchSessionCache.selectedTemplateId = selectedTemplateId
        AdvancedSearchSessionCache.conditions = conditions
        AdvancedSearchSessionCache.sortProperty = sortProperty
        AdvancedSearchSessionCache.sortDesc = sortDesc
        AdvancedSearchSessionCache.results = results
        AdvancedSearchSessionCache.nextOffset = nextOffset
        AdvancedSearchSessionCache.queryTimeSec = queryTimeSec
        AdvancedSearchSessionCache.hasExecuted = hasExecuted
        AdvancedSearchSessionCache.builderExpanded = builderExpanded
    }

    val currentSpec = remember(activeTemplate, conditions, sortProperty, sortDesc) {
        SmwQuerySpec(
            templateId = activeTemplate.id,
            baseConditions = activeTemplate.baseConditions,
            userConditions = conditions,
            printouts = activeTemplate.defaultPrintouts,
            sortProperty = sortProperty,
            sortDesc = sortDesc,
            limit = 20,
            offset = 0
        )
    }
    val compiledAskQuery = remember(currentSpec) { currentSpec.toAskQueryString() }

    fun selectTemplate(tpl: SmwSearchTemplate) {
        selectedTemplateId = tpl.id
        conditions = tpl.starterConditions.map { it.copy(id = UUID.randomUUID().toString()) }
        sortProperty = tpl.defaultSort
        sortDesc = tpl.defaultSortDesc
        builderExpanded = true
        errorMsg = null
        syncCache()
    }

    fun applyPreset(preset: SavedSmwPreset) {
        selectedTemplateId = preset.templateId ?: "custom"
        conditions = preset.conditions.map { it.copy(id = UUID.randomUUID().toString()) }
        sortProperty = preset.sortProperty
        sortDesc = preset.sortDesc
        builderExpanded = true
        errorMsg = null
        syncCache()
    }

    fun runQuery(appendOffset: Int = 0, specOverride: SmwQuerySpec? = null) {
        val spec = (specOverride ?: currentSpec).copy(offset = appendOffset)
        if (spec.toAskQueryString().isBlank()) return
        scope.launch {
            if (appendOffset == 0) {
                isLoading = true
                errorMsg = null
            } else {
                isLoadingMore = true
            }
            runCatching {
                repository.executeSmwSearch(spec)
            }.onSuccess { resp ->
                if (appendOffset == 0) {
                    results = resp.items
                    hasExecuted = true
                    if (resp.items.isNotEmpty()) {
                        builderExpanded = false
                    }
                } else {
                    val existingKeys = results.mapTo(HashSet()) { it.fullKey }
                    results = results + resp.items.filterNot { it.fullKey in existingKeys }
                }
                nextOffset = resp.nextOffset
                queryTimeSec = resp.queryTimeSec
                errorMsg = null
                syncCache()
            }.onFailure { err ->
                if (appendOffset == 0) {
                    errorMsg = err.message?.takeIf { it.isNotBlank() } ?: "语义查询失败，请检查网络或条件语法"
                    hasExecuted = true
                }
            }
            isLoading = false
            isLoadingMore = false
        }
    }

    LaunchedEffect(copiedNotice) {
        if (copiedNotice) {
            delay(1600)
            copiedNotice = false
        }
    }

    LaunchedEffect(AdvancedSearchSessionCache.pivotVersion) {
        if (AdvancedSearchSessionCache.autoRunPending) {
            AdvancedSearchSessionCache.autoRunPending = false
            val targetTemplateId = AdvancedSearchSessionCache.selectedTemplateId
            val targetConditions = AdvancedSearchSessionCache.conditions
            val targetSortProp = AdvancedSearchSessionCache.sortProperty
            val targetSortDesc = AdvancedSearchSessionCache.sortDesc
            selectedTemplateId = targetTemplateId
            conditions = targetConditions
            sortProperty = targetSortProp
            sortDesc = targetSortDesc
            results = emptyList()
            nextOffset = null
            queryTimeSec = null
            hasExecuted = false
            builderExpanded = true
            filterChromeVisible = true
            if (targetConditions.any { it.isValid() }) {
                val targetTemplate = SmwSearchCatalog.findTemplate(targetTemplateId)
                val pivotSpec = SmwQuerySpec(
                    templateId = targetTemplate.id,
                    baseConditions = targetTemplate.baseConditions,
                    userConditions = targetConditions,
                    printouts = targetTemplate.defaultPrintouts,
                    sortProperty = targetSortProp,
                    sortDesc = targetSortDesc,
                    limit = 20,
                    offset = 0
                )
                runQuery(appendOffset = 0, specOverride = pivotSpec)
            }
        }
    }

    val stage = when {
        isLoading -> SmwResultStage.LOADING
        errorMsg != null -> SmwResultStage.ERROR
        hasExecuted && results.isEmpty() -> SmwResultStage.EMPTY
        hasExecuted -> SmwResultStage.RESULTS
        else -> SmwResultStage.IDLE
    }

    LaunchedEffect(stage, builderExpanded) {
        if (stage != SmwResultStage.RESULTS || builderExpanded) {
            filterChromeVisible = true
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Collapsible top filter chrome: auto-hides smoothly when scrolling down results, reappears on scroll up
        AnimatedVisibility(
            visible = filterChromeVisible || builderExpanded || stage != SmwResultStage.RESULTS,
            enter = fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                expandVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = 420f
                    )
                ),
            exit = fadeOut(tween(140, easing = FastOutSlowInEasing)) +
                shrinkVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = 420f
                    )
                )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
        // 1. Template selector strip (Google Material 3 FilterChips)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(SmwSearchCatalog.templates, key = { it.id }) { tpl ->
                val selected = tpl.id == selectedTemplateId
                FilterChip(
                    selected = selected,
                    onClick = { selectTemplate(tpl) },
                    label = {
                        Text(
                            text = tpl.name,
                            style = MaterialTheme.typography.labelLarge
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = templateIcon(tpl.id),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    shape = RoundedCornerShape(14.dp)
                )
            }
        }

        // 2. Saved custom presets strip
        AnimatedVisibility(
            visible = savedPresets.isNotEmpty(),
            enter = fadeIn(tween(180)) + expandVertically(),
            exit = fadeOut(tween(140)) + shrinkVertically()
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(savedPresets, key = { it.id }) { preset ->
                    InputChip(
                        selected = false,
                        onClick = { applyPreset(preset) },
                        label = {
                            Text(
                                text = preset.name,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        avatar = {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkBorder,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "删除方案",
                                modifier = Modifier
                                    .size(15.dp)
                                    .clickable {
                                        scope.launch { repository.preferences.deleteSmwPreset(preset.id) }
                                    }
                            )
                        },
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }
        }

        // 3. Free Property Query Builder Card
        val chevronRotation by animateFloatAsState(
            targetValue = if (builderExpanded) 180f else 0f,
            animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f),
            label = "smwBuilderChevron"
        )
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                // Header row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            builderExpanded = !builderExpanded
                            syncCache()
                        }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = activeTemplate.name,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val validCount = conditions.count { it.isValid() }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = if (validCount > 0) "$validCount 个条件" else "未设条件",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (builderExpanded) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = activeTemplate.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = if (builderExpanded) "收起筛选" else "展开筛选",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer { rotationZ = chevronRotation }
                    )
                }

                AnimatedVisibility(
                    visible = builderExpanded,
                    enter = fadeIn(tween(200)) + expandVertically(),
                    exit = fadeOut(tween(140)) + shrinkVertically()
                ) {
                    Column(modifier = Modifier.padding(top = 10.dp)) {
                        // Active conditions
                        if (conditions.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                conditions.forEach { cond ->
                                    ConditionChip(
                                        condition = cond,
                                        onClick = {
                                            editingCondition = cond
                                            prefillPropertyForNew = null
                                            showConditionSheet = true
                                        },
                                        onRemove = {
                                            conditions = conditions.filterNot { it.id == cond.id }
                                            syncCache()
                                        }
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                        }

                        // Quick suggested property chips for current template
                        val usedProps = remember(conditions) { conditions.map { it.property }.toSet() }
                        val quickProps = remember(activeTemplate, usedProps) {
                            activeTemplate.suggestedProperties.filterNot { it in usedProps }.take(6)
                        }
                        if (quickProps.isNotEmpty()) {
                            Text(
                                text = "快捷添加属性",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(5.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                quickProps.forEach { prop ->
                                    SuggestionChip(
                                        onClick = {
                                            editingCondition = null
                                            prefillPropertyForNew = prop
                                            showConditionSheet = true
                                        },
                                        label = {
                                            Text(
                                                text = "+ $prop",
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        },
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                        }

                        // Collapsible raw SMW Ask preview
                        AnimatedVisibility(
                            visible = showRawQuery && compiledAskQuery.isNotBlank(),
                            enter = fadeIn(tween(180)) + expandVertically(),
                            exit = fadeOut(tween(130)) + shrinkVertically()
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = compiledAskQuery,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("SMW Ask", compiledAskQuery))
                                            copiedNotice = true
                                        },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = "复制 SMW 语法",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (copiedNotice) {
                            Text(
                                text = "已复制 SMW 查询语句",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        )
                        Spacer(Modifier.height(8.dp))

                        // Action toolbar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    editingCondition = null
                                    prefillPropertyForNew = null
                                    showConditionSheet = true
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("条件", style = MaterialTheme.typography.labelLarge)
                            }

                            FilterChip(
                                selected = !sortProperty.isNullOrBlank(),
                                onClick = { showSortSheet = true },
                                label = {
                                    Text(
                                        text = if (sortProperty.isNullOrBlank()) {
                                            "排序"
                                        } else {
                                            "${sortProperty}${if (sortDesc) " ↓" else " ↑"}"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                shape = RoundedCornerShape(14.dp)
                            )

                            Spacer(Modifier.weight(1f))

                            IconButton(
                                onClick = { showRawQuery = !showRawQuery },
                                enabled = compiledAskQuery.isNotBlank(),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Code,
                                    contentDescription = "查看 SMW 语法",
                                    tint = if (showRawQuery) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            IconButton(
                                onClick = { showSavePresetDialog = true },
                                enabled = conditions.any { it.isValid() },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BookmarkAdd,
                                    contentDescription = "保存筛选方案",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Button(
                                onClick = { runQuery(appendOffset = 0) },
                                enabled = compiledAskQuery.isNotBlank() && !isLoading,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                if (isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(15.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Spacer(Modifier.width(5.dp))
                                Text("查询", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
            }
        }

        // 4. Result Stage (AnimatedContent with M3 Fade-Through)
        AnimatedContent(
            targetState = stage,
            transitionSpec = {
                (fadeIn(tween(220, delayMillis = 40, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(240, delayMillis = 40, easing = FastOutSlowInEasing)) {
                        (it * 0.04f).toInt().coerceIn(0, 48)
                    } +
                    scaleIn(initialScale = 0.985f, animationSpec = tween(240, delayMillis = 40))) togetherWith
                    (fadeOut(tween(110, easing = FastOutSlowInEasing)) +
                        scaleOut(targetScale = 0.98f, animationSpec = tween(110)))
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            label = "smwResultStageTransition"
        ) { currentStage ->
            when (currentStage) {
                SmwResultStage.LOADING -> {
                    ExpressiveLoadingView(message = "正在向 SMW 语义索引检索…")
                }

                SmwResultStage.ERROR -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = errorMsg ?: "查询失败",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(10.dp))
                        FilledTonalButton(onClick = { runQuery(0) }) {
                            Text("重试")
                        }
                    }
                }

                SmwResultStage.EMPTY -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "没有匹配当前语义条件的词条",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "建议放宽部分条件，或点选属性候选词精确匹配",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        FilledTonalButton(onClick = {
                            builderExpanded = true
                            syncCache()
                        }) {
                            Text("调整条件")
                        }
                    }
                }

                SmwResultStage.IDLE -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "SMW 语义属性构建器",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "选择上方模板或点击「+ 条件」自由组合 THBWiki 的 217 项语义属性，支持实时候选词补全与方案保存",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                SmwResultStage.RESULTS -> {
                    LazyColumn(
                        state = smwResultsListState,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(filterAutoHideNestedScroll)
                    ) {
                        item(key = "smw_results_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val timeText = queryTimeSec?.let {
                                    String.format(Locale.US, " · %.2fs", it)
                                }.orEmpty()
                                Text(
                                    text = "已返回 ${results.size} 项$timeText",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!builderExpanded) {
                                    TextButton(
                                        onClick = {
                                            builderExpanded = true
                                            syncCache()
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                    ) {
                                        Text("修改条件", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }

                        items(results, key = { it.fullKey }) { item ->
                            SmwResultCard(
                                item = item,
                                onClick = { onOpenArticle(item.pageTitle) },
                                modifier = Modifier.animateItem(
                                    fadeInSpec = tween(220, easing = FastOutSlowInEasing),
                                    fadeOutSpec = tween(120),
                                    placementSpec = spring(dampingRatio = 0.88f, stiffness = 420f)
                                )
                            )
                        }

                        if (nextOffset != null) {
                            item(key = "smw_load_more") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    FilledTonalButton(
                                        onClick = { nextOffset?.let { runQuery(it) } },
                                        enabled = !isLoadingMore,
                                        shape = RoundedCornerShape(16.dp)
                                    ) {
                                        if (isLoadingMore) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text("加载中…")
                                        } else {
                                            Text("加载更多结果")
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

    // Condition Editor BottomSheet
    if (showConditionSheet) {
        SmwConditionEditorSheet(
            repository = repository,
            initialCondition = editingCondition,
            prefillProperty = prefillPropertyForNew,
            onDismiss = {
                showConditionSheet = false
                editingCondition = null
                prefillPropertyForNew = null
            },
            onConfirm = { newCond ->
                val idx = conditions.indexOfFirst { it.id == newCond.id }
                conditions = if (idx >= 0) {
                    conditions.toMutableList().apply { set(idx, newCond) }
                } else {
                    conditions + newCond
                }
                showConditionSheet = false
                editingCondition = null
                prefillPropertyForNew = null
                syncCache()
            }
        )
    }

    // Sort Picker BottomSheet
    if (showSortSheet) {
        SmwSortSheet(
            sortOptions = (activeTemplate.sortOptions + conditions.map { it.property }).distinct(),
            currentSort = sortProperty,
            currentDesc = sortDesc,
            onDismiss = { showSortSheet = false },
            onSelect = { prop, desc ->
                sortProperty = prop
                sortDesc = desc
                showSortSheet = false
                syncCache()
            }
        )
    }

    // Save Preset Dialog
    if (showSavePresetDialog) {
        var presetName by remember {
            mutableStateOf(
                buildString {
                    append(activeTemplate.name)
                    conditions.firstOrNull { it.isValid() }?.let { first ->
                        val summary = first.displayValueSummary()
                        if (summary.isNotBlank()) {
                            append(" · ")
                            append(summary.take(12))
                        }
                    }
                }
            )
        }
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            title = { Text("保存筛选方案") },
            text = {
                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it },
                    label = { Text("方案名称") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleanName = presetName.trim().ifBlank { activeTemplate.name }
                        val preset = SavedSmwPreset(
                            name = cleanName,
                            templateId = selectedTemplateId,
                            conditions = conditions.filter { it.isValid() },
                            printouts = activeTemplate.defaultPrintouts,
                            sortProperty = sortProperty,
                            sortDesc = sortDesc
                        )
                        scope.launch { repository.preferences.saveSmwPreset(preset) }
                        showSavePresetDialog = false
                    }
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun ConditionChip(
    condition: SmwFilterCondition,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = condition.property,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = condition.operator.shortLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f)
            )
            if (condition.operator.requiresValue) {
                Text(
                    text = condition.displayValueSummary(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "移除条件",
                tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f),
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onRemove)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmwResultCard(
    item: SmwResultItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isSubobject = !item.subobjectAnchor.isNullOrBlank()
    val trackTitle = item.printouts["曲目名称"]?.firstOrNull()
        ?: item.printouts["展会名称"]?.firstOrNull()
    val headline = if (isSubobject && !trackTitle.isNullOrBlank()) {
        trackTitle
    } else {
        item.displayTitle.ifBlank { item.pageTitle }
    }

    ExpressiveSpringCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 13.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isSubobject) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = "#${item.subobjectAnchor}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (isSubobject) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "所属页面：${item.pageTitle}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val displayBadges = remember(item.printouts, headline) {
                item.printouts.entries.mapNotNull { (k, vals) ->
                    val joined = vals.take(3).joinToString(" / ")
                    if (joined.isBlank() || joined == headline) null else k to joined
                }.take(6)
            }

            if (displayBadges.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    displayBadges.forEach { (prop, valText) ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = prop,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = valText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SmwConditionEditorSheet(
    repository: WikiRepository,
    initialCondition: SmwFilterCondition?,
    prefillProperty: String?,
    onDismiss: () -> Unit,
    onConfirm: (SmwFilterCondition) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var propertyQuery by remember {
        mutableStateOf(initialCondition?.property ?: prefillProperty.orEmpty())
    }
    var selectedOperator by remember {
        mutableStateOf(initialCondition?.operator ?: SmwOperator.EQUALS)
    }
    val initialVals = remember(initialCondition) { initialCondition?.effectiveValues().orEmpty() }
    var selectedValues by remember {
        mutableStateOf(if (initialVals.size > 1) initialVals else emptyList())
    }
    var valueInput by remember {
        mutableStateOf(if (initialVals.size == 1) initialVals.first() else "")
    }
    val supportsMultiOr = selectedOperator == SmwOperator.EQUALS || selectedOperator == SmwOperator.CONTAINS

    val effectiveSelectedValues = remember(selectedValues, valueInput, supportsMultiOr) {
        if (!supportsMultiOr) {
            listOfNotNull(valueInput.trim().takeIf { it.isNotBlank() } ?: selectedValues.firstOrNull())
        } else {
            (selectedValues + listOfNotNull(valueInput.trim().takeIf { it.isNotBlank() })).distinct()
        }
    }

    var livePropertySuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var isFetchingProps by remember { mutableStateOf(false) }

    var liveValueSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var isFetchingValues by remember { mutableStateOf(false) }

    // Live property search via smwbrowse(browse=property)
    LaunchedEffect(propertyQuery) {
        val q = propertyQuery.trim()
        if (q.isEmpty()) {
            livePropertySuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(180)
        isFetchingProps = true
        livePropertySuggestions = repository.browseSmwProperties(search = q, limit = 18)
        isFetchingProps = false
    }

    // Live property value autocomplete via smwbrowse(browse=pvalue)
    LaunchedEffect(propertyQuery, valueInput, selectedOperator) {
        val prop = propertyQuery.trim()
        if (prop.isBlank() || !selectedOperator.requiresValue) {
            liveValueSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(180)
        isFetchingValues = true
        liveValueSuggestions = repository.browseSmwPropertyValues(
            property = prop,
            search = valueInput.trim(),
            limit = 20
        )
        isFetchingValues = false
    }

    val canConfirm = propertyQuery.isNotBlank() && (!selectedOperator.requiresValue || effectiveSelectedValues.isNotEmpty())

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp)
        ) {
            Text(
                text = if (initialCondition != null) "编辑语义条件" else "添加语义属性条件",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(14.dp))

            // 1. Property picker
            OutlinedTextField(
                value = propertyQuery,
                onValueChange = { propertyQuery = it },
                label = { Text("SMW 属性名（如：专辑风格、曲目原曲、运行平台）") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                trailingIcon = {
                    if (isFetchingProps) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else if (propertyQuery.isNotEmpty()) {
                        IconButton(onClick = { propertyQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "清空", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            if (livePropertySuggestions.isNotEmpty() && propertyQuery.trim() !in livePropertySuggestions) {
                Text(
                    text = "匹配到的 THBWiki 属性",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    livePropertySuggestions.take(12).forEach { prop ->
                        SuggestionChip(
                            onClick = { propertyQuery = prop },
                            label = { Text(prop, style = MaterialTheme.typography.labelMedium) },
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            } else if (propertyQuery.isBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmwSearchCatalog.propertyGroups.forEach { group ->
                        Text(
                            text = group.title,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            group.properties.forEach { prop ->
                                SuggestionChip(
                                    onClick = { propertyQuery = prop },
                                    label = { Text(prop, style = MaterialTheme.typography.labelMedium) },
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            // 2. Operator segmented selector
            Text(
                text = "匹配方式",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            val ops = SmwOperator.entries
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ops.forEachIndexed { index, op ->
                    SegmentedButton(
                        selected = selectedOperator == op,
                        onClick = { selectedOperator = op },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = ops.size),
                        icon = {}
                    ) {
                        Text(
                            text = op.shortLabel,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    }
                }
            }

            // 3. Value input + live smwbrowse pvalue autocomplete
            AnimatedVisibility(
                visible = selectedOperator.requiresValue,
                enter = fadeIn(tween(180)) + expandVertically(),
                exit = fadeOut(tween(130)) + shrinkVertically()
            ) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    OutlinedTextField(
                        value = valueInput,
                        onValueChange = { valueInput = it },
                        label = {
                            Text(
                                if (supportsMultiOr) "属性值（可点选多项按「或」合并）" else "属性值（支持下方实时候选词）"
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (supportsMultiOr && valueInput.trim().isNotBlank() && valueInput.trim() !in selectedValues) {
                                    IconButton(
                                        onClick = {
                                            selectedValues = (selectedValues + valueInput.trim()).distinct()
                                            valueInput = ""
                                        }
                                    ) {
                                        Icon(
                                            Icons.Rounded.Add,
                                            contentDescription = "加入多选或列表",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                if (isFetchingValues) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(10.dp))
                                } else if (valueInput.isNotEmpty()) {
                                    IconButton(onClick = { valueInput = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "清空", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (supportsMultiOr && selectedValues.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "已选多值（满足任意一项即可 · OR）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            selectedValues.forEach { v ->
                                InputChip(
                                    selected = true,
                                    onClick = { selectedValues = selectedValues - v },
                                    label = { Text(v, style = MaterialTheme.typography.labelMedium) },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "移除",
                                            modifier = Modifier.size(14.dp)
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                        }
                    }

                    if (selectedOperator == SmwOperator.CONTAINS) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "模糊匹配服务端耗时较长，优先推荐选择精确候选值",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (liveValueSuggestions.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (supportsMultiOr) "THBWiki 实时候选值（可多选）" else "THBWiki 实时候选值",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(5.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.heightIn(max = 180.dp)
                        ) {
                            liveValueSuggestions.take(18).forEach { candidate ->
                                val isPicked = if (supportsMultiOr) {
                                    candidate in selectedValues || valueInput.trim() == candidate
                                } else {
                                    valueInput.trim() == candidate
                                }
                                FilterChip(
                                    selected = isPicked,
                                    onClick = {
                                        if (supportsMultiOr) {
                                            if (candidate in selectedValues) {
                                                selectedValues = selectedValues - candidate
                                            } else {
                                                val carry = valueInput.trim().takeIf { it.isNotBlank() && it != candidate }
                                                selectedValues = (selectedValues + listOfNotNull(carry) + candidate).distinct()
                                                valueInput = ""
                                            }
                                        } else {
                                            valueInput = candidate
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = candidate,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("取消")
                }
                Button(
                    onClick = {
                        val finalVals = if (selectedOperator.requiresValue) effectiveSelectedValues else emptyList()
                        onConfirm(
                            SmwFilterCondition(
                                id = initialCondition?.id ?: UUID.randomUUID().toString(),
                                property = propertyQuery.trim(),
                                operator = selectedOperator,
                                value = finalVals.firstOrNull().orEmpty(),
                                values = finalVals
                            )
                        )
                    },
                    enabled = canConfirm,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.4f)
                ) {
                    Text(if (initialCondition != null) "更新条件" else "添加条件")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SmwSortSheet(
    sortOptions: List<String>,
    currentSort: String?,
    currentDesc: Boolean,
    onDismiss: () -> Unit,
    onSelect: (String?, Boolean) -> Unit
) {
    var selectedSort by remember { mutableStateOf(currentSort) }
    var desc by remember { mutableStateOf(currentDesc) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 6.dp)
        ) {
            Text(
                text = "结果排序",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedSort.isNullOrBlank(),
                    onClick = { selectedSort = null },
                    label = { Text("默认排序") },
                    shape = RoundedCornerShape(12.dp)
                )
                sortOptions.forEach { prop ->
                    FilterChip(
                        selected = selectedSort == prop,
                        onClick = { selectedSort = prop },
                        label = { Text(prop) },
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }

            if (!selectedSort.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = desc,
                        onClick = { desc = true },
                        shape = SegmentedButtonDefaults.itemShape(0, 2)
                    ) {
                        Text("降序（最新 / 最多优先）")
                    }
                    SegmentedButton(
                        selected = !desc,
                        onClick = { desc = false },
                        shape = SegmentedButtonDefaults.itemShape(1, 2)
                    ) {
                        Text("升序（最早 / 最少优先）")
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text("取消")
                }
                Button(
                    onClick = { onSelect(selectedSort, desc) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.4f)
                ) {
                    Text("应用排序")
                }
            }
        }
    }
}
