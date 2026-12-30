package cc.thbwiki.reader.ui.components.templates.filterdict

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.parser.templates.filterdict.DictionaryEntry
import cc.thbwiki.reader.data.parser.templates.filterdict.DictionaryEntryTag
import cc.thbwiki.reader.data.parser.templates.filterdict.FilterDictionaryData
import cc.thbwiki.reader.data.parser.templates.filterdict.FilterDictionaryKind
import cc.thbwiki.reader.data.parser.templates.filterdict.FilterMatchMode
import cc.thbwiki.reader.data.parser.templates.filterdict.FilterTagCategory
import cc.thbwiki.reader.ui.components.WikiBlockView
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.components.rememberSmoothBottomSheetNestedScroll
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion

/**
 * Shared Material 3 Expressive multi-dimensional filterable dictionary renderer for Family B:
 * - `捏他列表` (work / character / custom tags + A–Z quick filter + rich neta cards)
 * - `东方CP列表` (character tags grouped by work + 双人CP/多人CP switcher + rich CP cards)
 *
 * 100% local in-memory filtering with zero network requests and zero full-page reloads.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun FilterableDictionaryView(
    data: FilterDictionaryData,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val reduceMotion = LocalThbReduceMotion.current

    var searchQuery by rememberSaveable(data.kind.name) { mutableStateOf("") }
    var selectedTagsList by rememberSaveable(data.kind.name, data.initialSelectedTags) {
        mutableStateOf(data.initialSelectedTags)
    }
    var matchModeName by rememberSaveable(data.kind.name) { mutableStateOf(FilterMatchMode.AND.name) }
    var activeSectionKey by rememberSaveable(data.kind.name) { mutableStateOf<String?>(null) }
    var visibleLimit by rememberSaveable(data.kind.name, activeSectionKey) { mutableIntStateOf(24) }
    var showFilterSheet by remember { mutableStateOf(false) }

    val selectedTags = remember(selectedTagsList) { selectedTagsList.toSet() }
    val matchMode = remember(matchModeName) {
        FilterMatchMode.entries.firstOrNull { it.name == matchModeName } ?: FilterMatchMode.AND
    }

    fun toggleTag(tag: String) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        selectedTagsList = if (tag in selectedTags) {
            selectedTagsList.filterNot { it == tag }
        } else {
            selectedTagsList + tag
        }
    }

    fun clearAllFilters() {
        selectedTagsList = emptyList()
        searchQuery = ""
        activeSectionKey = null
    }

    val filteredEntries = remember(
        data.entries,
        searchQuery,
        selectedTags,
        matchMode,
        activeSectionKey
    ) {
        data.filterEntries(
            query = searchQuery,
            selectedTags = selectedTags,
            matchMode = matchMode,
            sectionKey = activeSectionKey
        )
    }

    val sectionCounts = remember(data.entries, searchQuery, selectedTags, matchMode) {
        val base = data.filterEntries(
            query = searchQuery,
            selectedTags = selectedTags,
            matchMode = matchMode,
            sectionKey = null
        )
        base.groupingBy { it.sectionKey }.eachCount() to base.size
    }

    val hasActiveNarrowing = searchQuery.isNotBlank() || selectedTags.isNotEmpty() || activeSectionKey != null
    val effectiveLimit = if (hasActiveNarrowing && filteredEntries.size <= 48) {
        filteredEntries.size
    } else {
        visibleLimit
    }
    val shownEntries = remember(filteredEntries, effectiveLimit) {
        filteredEntries.take(effectiveLimit)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec()
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Sticky-feel MD3E Top Control Card (Search + Filter Tonal Button + Active Chips)
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        shape = CircleShape,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp)
                            )
                        },
                        trailingIcon = {
                            AnimatedVisibility(
                                visible = searchQuery.isNotEmpty(),
                                enter = fadeIn(if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec()),
                                exit = fadeOut(if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec())
                            ) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "清空搜索",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        placeholder = {
                            Text(
                                text = data.kind.searchPlaceholder,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )

                    BadgedBox(
                        badge = {
                            if (selectedTags.isNotEmpty()) {
                                Badge(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ) {
                                    Text("${selectedTags.size}")
                                }
                            }
                        }
                    ) {
                        FilledTonalButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showFilterSheet = true
                            },
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = data.kind.filterButtonLabel,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1
                            )
                        }
                    }
                }

                // Active Filter InputChips + AND/OR toggle + Clear
                AnimatedVisibility(visible = selectedTags.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (selectedTags.size >= 2) {
                            item(key = "match_mode_toggle") {
                                FilterChip(
                                    selected = matchMode == FilterMatchMode.AND,
                                    onClick = {
                                        matchModeName = if (matchMode == FilterMatchMode.AND) {
                                            FilterMatchMode.OR.name
                                        } else {
                                            FilterMatchMode.AND.name
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = if (matchMode == FilterMatchMode.AND) "交集 AND" else "并集 OR",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                        )
                                    }
                                )
                            }
                        }
                        items(selectedTagsList, key = { "active_tag_$it" }) { tag ->
                            InputChip(
                                selected = true,
                                onClick = { toggleTag(tag) },
                                label = {
                                    Text(
                                        text = tag,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "移除筛选 $tag",
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            )
                        }
                        item(key = "clear_tags") {
                            TextButton(
                                onClick = { selectedTagsList = emptyList() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text("清空标签", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                // Section Quick Switcher (CP -> SegmentedButtonRow; Neta -> A–Z FilterChip bar)
                if (data.sectionTabs.size >= 2) {
                    if (data.kind == FilterDictionaryKind.CP && data.sectionTabs.size <= 4) {
                        val allCount = sectionCounts.second
                        val options = listOf<Pair<String?, String>>(null to "全部 ($allCount)") +
                            data.sectionTabs.map { tab ->
                                tab.id to "${tab.label} (${sectionCounts.first[tab.id] ?: 0})"
                            }
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            options.forEachIndexed { idx, (key, label) ->
                                SegmentedButton(
                                    selected = activeSectionKey == key,
                                    onClick = { activeSectionKey = key },
                                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = options.size),
                                    icon = {}
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item(key = "sec_all") {
                                FilterChip(
                                    selected = activeSectionKey == null,
                                    onClick = { activeSectionKey = null },
                                    label = {
                                        Text(
                                            text = "全部",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (activeSectionKey == null) FontWeight.Bold else FontWeight.Medium
                                            )
                                        )
                                    }
                                )
                            }
                            items(data.sectionTabs, key = { "sec_${it.id}" }) { tab ->
                                val count = sectionCounts.first[tab.id] ?: 0
                                val selected = activeSectionKey == tab.id
                                FilterChip(
                                    selected = selected,
                                    onClick = { activeSectionKey = if (selected) null else tab.id },
                                    label = {
                                        Text(
                                            text = if (count > 0 && hasActiveNarrowing) "${tab.label} ($count)" else tab.label,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            )
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                // Result Summary & Gesture Tip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = if (filteredEntries.size == data.entries.size) {
                                "共 ${data.entries.size} ${data.kind.itemUnit}"
                            } else {
                                "匹配 ${filteredEntries.size} / ${data.entries.size} ${data.kind.itemUnit}"
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = "点按胶囊筛选 · 长按跳转词条",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }
            }
        }

        // 2. Filtered Dictionary Entries List
        if (shownEntries.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 30.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "当前筛选条件下未找到匹配词条",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (selectedTags.size >= 2 && matchMode == FilterMatchMode.AND) {
                            "可尝试切换为「并集 OR」匹配或放宽筛选标签"
                        } else {
                            "清空关键词或调整筛选条件可重新浏览全部 ${data.entries.size} ${data.kind.itemUnit}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (selectedTags.size >= 2 && matchMode == FilterMatchMode.AND) {
                            FilledTonalButton(onClick = { matchModeName = FilterMatchMode.OR.name }) {
                                Text("切换为并集匹配")
                            }
                        }
                        OutlinedButton(onClick = { clearAllFilters() }) {
                            Text("重置筛选")
                        }
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                shownEntries.forEach { entry ->
                    DictionaryEntryCard(
                        entry = entry,
                        kind = data.kind,
                        selectedTags = selectedTags,
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onTagFilterToggle = ::toggleTag,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick,
                        onImageClick = onImageClick
                    )
                }
            }

            if (shownEntries.size < filteredEntries.size) {
                val remaining = filteredEntries.size - shownEntries.size
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                ) {
                    FilledTonalButton(onClick = { visibleLimit += 24 }) {
                        Text(
                            text = "展开更多 (剩余 $remaining 条)",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    if (remaining > 24) {
                        OutlinedButton(onClick = { visibleLimit = filteredEntries.size }) {
                            Text(
                                text = "显示全部",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }

    // 3. MD3E ModalBottomSheet Multi-Dimensional Filter Picker
    if (showFilterSheet) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        )
        val smoothScroll = rememberSmoothBottomSheetNestedScroll()
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            sheetState = sheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            FilterPickerSheetContent(
                data = data,
                selectedTags = selectedTags,
                matchMode = matchMode,
                nestedScrollModifier = Modifier.nestedScroll(smoothScroll),
                onToggleTag = ::toggleTag,
                onSelectMatchMode = { matchModeName = it.name },
                onClearAll = { selectedTagsList = emptyList() },
                onDone = { showFilterSheet = false }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun DictionaryEntryCard(
    entry: DictionaryEntry,
    kind: FilterDictionaryKind,
    selectedTags: Set<String>,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onTagFilterToggle: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit
) {
    val haptic = LocalHapticFeedback.current

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header row: section pill + title + warning badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (entry.sectionKey.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = if (kind == FilterDictionaryKind.CP && entry.sectionKey.contains("多人")) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        }
                    ) {
                        Text(
                            text = entry.sectionKey,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (kind == FilterDictionaryKind.CP && entry.sectionKey.contains("多人")) {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                if (entry.titleSpans.isNotEmpty()) {
                    WikiRichText(
                        spans = entry.titleSpans,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        fontScale = fontScale,
                        revealedHeimuIds = revealedHeimuIds,
                        onToggleHeimu = onToggleHeimu,
                        onWikiLinkClick = onWikiLinkClick,
                        onRedLinkClick = onRedLinkClick,
                        onExternalLinkClick = onExternalLinkClick,
                        onFootnoteClick = onFootnoteClick,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (entry.aliases.isNotEmpty()) {
                Text(
                    text = entry.aliases.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (entry.warningText.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = entry.warningText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            // For CP entries, show member character pills right under the title for immediate scannability
            if (kind == FilterDictionaryKind.CP && entry.tags.isNotEmpty()) {
                DictionaryTagChipRow(
                    tags = entry.tags,
                    selectedTags = selectedTags,
                    onTapTag = onTagFilterToggle,
                    onLongPressTarget = { target ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onWikiLinkClick(target)
                    }
                )
            }

            // Origin blocks (CP `来源`)
            if (entry.originBlocks.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "来源",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        entry.originBlocks.forEach { blk ->
                            WikiBlockView(
                                block = blk,
                                fontScale = fontScale * 0.94f,
                                revealedHeimuIds = revealedHeimuIds,
                                onToggleHeimu = onToggleHeimu,
                                onWikiLinkClick = onWikiLinkClick,
                                onRedLinkClick = onRedLinkClick,
                                onExternalLinkClick = onExternalLinkClick,
                                onFootnoteClick = onFootnoteClick,
                                onImageClick = onImageClick
                            )
                        }
                    }
                }
            }

            // Main body blocks (Neta explanation/images OR CP intro)
            if (entry.bodyBlocks.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (kind == FilterDictionaryKind.CP && entry.originBlocks.isNotEmpty()) {
                        Text(
                            text = "简介",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    entry.bodyBlocks.forEach { blk ->
                        WikiBlockView(
                            block = blk,
                            fontScale = fontScale * 0.95f,
                            revealedHeimuIds = revealedHeimuIds,
                            onToggleHeimu = onToggleHeimu,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onFootnoteClick = onFootnoteClick,
                            onImageClick = onImageClick
                        )
                    }
                }
            }

            // Extra badges (e.g. Pixiv/Nico CP tags)
            if (entry.extraBadges.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    entry.extraBadges.forEach { badge ->
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LocalOffer,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = badge,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // For Neta entries, render tag footer pills at bottom (tap to filter, long-press to navigate)
            if (kind == FilterDictionaryKind.NETA && entry.tags.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                DictionaryTagChipRow(
                    tags = entry.tags,
                    selectedTags = selectedTags,
                    onTapTag = onTagFilterToggle,
                    onLongPressTarget = { target ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onWikiLinkClick(target)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun DictionaryTagChipRow(
    tags: List<DictionaryEntryTag>,
    selectedTags: Set<String>,
    onTapTag: (String) -> Unit,
    onLongPressTarget: (String) -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        tags.forEach { tag ->
            val isSelected = selectedTags.any { it.equals(tag.value, ignoreCase = true) }
            val interaction = remember(tag.value, isSelected) { MutableInteractionSource() }
            val (bg, fg, border) = when {
                isSelected -> Triple(
                    MaterialTheme.colorScheme.primary,
                    MaterialTheme.colorScheme.onPrimary,
                    MaterialTheme.colorScheme.primary
                )
                tag.category == FilterTagCategory.CHARACTER -> Triple(
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = if (tag.isOptional) 0.45f else 0.78f),
                    MaterialTheme.colorScheme.onSecondaryContainer,
                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)
                )
                tag.category == FilterTagCategory.WORK -> Triple(
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.68f),
                    MaterialTheme.colorScheme.onPrimaryContainer,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                )
                else -> Triple(
                    MaterialTheme.colorScheme.surfaceContainerHigh,
                    MaterialTheme.colorScheme.onSurfaceVariant,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )
            }

            Surface(
                shape = CircleShape,
                color = bg,
                border = BorderStroke(0.75.dp, border),
                modifier = Modifier
                    .expressivePressMotion(interaction, pressedScale = 0.95f)
                    .clip(CircleShape)
                    .combinedClickable(
                        interactionSource = interaction,
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClickLabel = "按 ${tag.label} 筛选",
                        onLongClickLabel = tag.targetPage?.let { "打开 $it 词条" },
                        onClick = { onTapTag(tag.value) },
                        onLongClick = {
                            val target = tag.targetPage
                            if (!target.isNullOrBlank()) {
                                onLongPressTarget(target)
                            }
                        }
                    )
            ) {
                Text(
                    text = if (tag.isOptional) "${tag.label}*" else "#${tag.label}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                    ),
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterPickerSheetContent(
    data: FilterDictionaryData,
    selectedTags: Set<String>,
    matchMode: FilterMatchMode,
    nestedScrollModifier: Modifier,
    onToggleTag: (String) -> Unit,
    onSelectMatchMode: (FilterMatchMode) -> Unit,
    onClearAll: () -> Unit,
    onDone: () -> Unit
) {
    val categories = remember(data.filterGroups) { data.availableCategories }
    var activeCategory by remember(categories) {
        mutableStateOf(
            when {
                FilterTagCategory.CHARACTER in categories && data.kind == FilterDictionaryKind.CP -> FilterTagCategory.CHARACTER
                else -> categories.firstOrNull() ?: FilterTagCategory.CHARACTER
            }
        )
    }
    var sheetQuery by remember { mutableStateOf("") }

    val filteredGroups = remember(data.filterGroups, activeCategory, sheetQuery, categories.size) {
        val q = sheetQuery.trim().lowercase()
        val scoped = if (categories.size > 1 && q.isEmpty()) {
            data.filterGroups.filter { it.category == activeCategory }
        } else if (categories.size > 1) {
            // When user types a search query inside the sheet, search across ALL categories seamlessly
            data.filterGroups
        } else {
            data.filterGroups
        }
        if (q.isEmpty()) {
            scoped
        } else {
            scoped.mapNotNull { grp ->
                val groupMatch = grp.groupName.lowercase().contains(q)
                val matchedOpts = if (groupMatch) {
                    grp.options
                } else {
                    grp.options.filter {
                        it.label.lowercase().contains(q) || it.value.lowercase().contains(q)
                    }
                }
                if (matchedOpts.isNotEmpty()) grp.copy(options = matchedOpts) else null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 360.dp, max = 640.dp)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (data.kind == FilterDictionaryKind.CP) "按角色筛选" else "按标签筛选",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (selectedTags.isNotEmpty()) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "已选 ${selectedTags.size}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (selectedTags.isNotEmpty()) {
                    TextButton(onClick = onClearAll) {
                        Text("清空")
                    }
                }
                FilledTonalButton(
                    onClick = onDone,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text("完成")
                }
            }
        }

        // In-sheet tag/group search
        OutlinedTextField(
            value = sheetQuery,
            onValueChange = { sheetQuery = it },
            singleLine = true,
            shape = CircleShape,
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (sheetQuery.isNotEmpty()) {
                    IconButton(onClick = { sheetQuery = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "清空")
                    }
                }
            },
            placeholder = {
                Text(
                    text = "搜索作品名、角色名或标签…",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            modifier = Modifier.fillMaxWidth()
        )

        // Category switcher (for Neta: 作品 / 角色 / 其他)
        if (categories.size > 1 && sheetQuery.isBlank()) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                categories.forEachIndexed { idx, cat ->
                    SegmentedButton(
                        selected = activeCategory == cat,
                        onClick = { activeCategory = cat },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = categories.size),
                        icon = {}
                    ) {
                        Text(
                            text = cat.label,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
            }
        }

        // Multi-select match mode (AND vs OR)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            FilterMatchMode.entries.forEachIndexed { idx, mode ->
                SegmentedButton(
                    selected = matchMode == mode,
                    onClick = { onSelectMatchMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = FilterMatchMode.entries.size),
                    icon = {}
                ) {
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        LazyColumn(
            modifier = nestedScrollModifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (filteredGroups.isEmpty()) {
                item(key = "sheet_empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "未找到匹配「${sheetQuery.trim()}」的筛选项",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(filteredGroups, key = { "${it.category.name}_${it.groupName}" }) { group ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = group.groupName,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (sheetQuery.isNotBlank() && categories.size > 1) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Text(
                                        text = group.category.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            group.options.forEach { opt ->
                                val selected = selectedTags.any { it.equals(opt.value, ignoreCase = true) }
                                FilterChip(
                                    selected = selected,
                                    onClick = { onToggleTag(opt.value) },
                                    label = {
                                        Text(
                                            text = opt.label,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            )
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
