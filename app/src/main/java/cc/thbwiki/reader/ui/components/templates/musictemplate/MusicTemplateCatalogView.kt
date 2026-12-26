package cc.thbwiki.reader.ui.components.templates.musictemplate

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.ThbWikiApp
import cc.thbwiki.reader.data.parser.templates.musictemplate.MusicTemplateCatalogData
import cc.thbwiki.reader.data.parser.templates.musictemplate.MusicTemplateCatalogRepository
import cc.thbwiki.reader.data.parser.templates.musictemplate.MusicTemplateLang
import cc.thbwiki.reader.data.parser.templates.musictemplate.MusicTemplateSection
import cc.thbwiki.reader.data.parser.templates.musictemplate.MusicTemplateTrack
import cc.thbwiki.reader.data.parser.templates.musictemplate.MusicTemplateWorkGroup
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import kotlinx.coroutines.launch

/**
 * Native Material 3 Expressive renderer for Family C (`音乐名模板目录`).
 *
 * Features:
 * - Instant in-place `中 / 日 / 英` language switching via `SingleChoiceSegmentedButtonRow`
 *   backed by [MusicTemplateCatalogRepository] (0ms cached toggle, zero nav-stack push);
 * - Instant local search across track titles, indices, stage codes, and template names;
 * - Horizontal work-section quick-switch `FilterChip` bar;
 * - Expressive track rows with clickable track title -> wiki page + one-tap template syntax copy.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MusicTemplateCatalogView(
    initialData: MusicTemplateCatalogData,
    onWikiLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appHttpClient = remember(context) {
        (context.applicationContext as? ThbWikiApp)?.okHttpClient
    }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val reduceMotion = LocalThbReduceMotion.current

    // Seed initial language into repository cache once
    LaunchedEffect(initialData) {
        MusicTemplateCatalogRepository.seedCache(initialData)
    }

    var activeLangName by rememberSaveable { mutableStateOf(initialData.language.name) }
    val activeLang = remember(activeLangName) {
        MusicTemplateLang.entries.firstOrNull { it.name == activeLangName } ?: initialData.language
    }

    var activeData by remember {
        mutableStateOf(
            MusicTemplateCatalogRepository.getCached(activeLang) ?: initialData
        )
    }
    var isSwitchingLang by remember { mutableStateOf(false) }
    var langSwitchError by remember { mutableStateOf<String?>(null) }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedSectionId by rememberSaveable { mutableStateOf<String?>(null) }
    var visibleSectionLimit by rememberSaveable(selectedSectionId) { mutableIntStateOf(6) }

    fun switchLanguage(targetLang: MusicTemplateLang) {
        if (targetLang == activeLang && activeData.language == targetLang && !isSwitchingLang) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        activeLangName = targetLang.name
        langSwitchError = null

        val cached = MusicTemplateCatalogRepository.getCached(targetLang)
        if (cached != null) {
            activeData = cached
            isSwitchingLang = false
            return
        }

        scope.launch {
            isSwitchingLang = true
            MusicTemplateCatalogRepository.fetchLanguage(targetLang, client = appHttpClient)
                .onSuccess { fetched ->
                    if (activeLangName == targetLang.name) {
                        activeData = fetched
                    }
                    isSwitchingLang = false
                }
                .onFailure { err ->
                    isSwitchingLang = false
                    langSwitchError = "切换至${targetLang.displayLabel}失败：${err.message ?: "网络错误"}"
                    activeLangName = activeData.language.name
                }
        }
    }

    fun copyTemplateCode(code: String) {
        if (code.isBlank()) return
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("THBWiki 音乐名模板", code))
        Toast.makeText(context, "已复制：$code", Toast.LENGTH_SHORT).show()
    }

    val filteredSections = remember(activeData, selectedSectionId, searchQuery) {
        activeData.filterSections(
            selectedSectionId = selectedSectionId,
            query = searchQuery
        )
    }

    val effectiveSectionLimit = if (searchQuery.isNotBlank() || selectedSectionId != null) {
        filteredSections.size
    } else {
        visibleSectionLimit
    }
    val visibleSections = remember(filteredSections, effectiveSectionLimit) {
        filteredSections.take(effectiveSectionLimit)
    }
    val totalFilteredTracks = remember(filteredSections) {
        filteredSections.sumOf { it.totalTrackCount }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec()
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. MD3E Control Card (Language Segmented Row + Search + Work FilterChips)
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LibraryMusic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(19.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "音乐名模板目录",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "收录 ${activeData.sections.size} 部作品 · 共 ${activeData.totalTrackCount} 首曲目 · 当前${activeData.language.displayLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (isSwitchingLang) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    }
                }

                // Language SegmentedButtonRow (中 / 日 / 英)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    MusicTemplateLang.entries.forEachIndexed { idx, lang ->
                        SegmentedButton(
                            selected = activeLang == lang,
                            onClick = { switchLanguage(lang) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = idx,
                                count = MusicTemplateLang.entries.size
                            ),
                            icon = {}
                        ) {
                            Text(
                                text = "${lang.displayLabel} (${lang.shortLabel})",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (activeLang == lang) FontWeight.Bold else FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }

                if (isSwitchingLang) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                    )
                }

                if (!langSwitchError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = langSwitchError!!,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                // Local instant search bar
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
                            text = "搜索曲名、编号（如 1-1 / 7-2）、作品或模板名…",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                // Horizontal work-section quick-switch FilterChip strip
                LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    item(key = "work_all") {
                        FilterChip(
                            selected = selectedSectionId == null,
                            onClick = { selectedSectionId = null },
                            label = {
                                Text(
                                    text = "全部作品",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selectedSectionId == null) FontWeight.Bold else FontWeight.Medium
                                    )
                                )
                            }
                        )
                    }
                    items(activeData.sections, key = { it.sectionId }) { sec ->
                        val selected = selectedSectionId == sec.sectionId
                        FilterChip(
                            selected = selected,
                            onClick = {
                                selectedSectionId = if (selected) null else sec.sectionId
                            },
                            label = {
                                Text(
                                    text = sec.sectionTitle,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                )
                            }
                        )
                    }
                }

                // Result summary & copy hint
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
                            text = if (totalFilteredTracks == activeData.totalTrackCount) {
                                "显示全部 ${activeData.totalTrackCount} 首曲目"
                            } else {
                                "匹配 $totalFilteredTracks 首曲目"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = "点击曲名查看词条 · 点击代码复制",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }
            }
        }

        // 2. Work Sections & Track Rows
        if (visibleSections.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "未找到匹配的曲目或模板编号",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    OutlinedButton(onClick = {
                        searchQuery = ""
                        selectedSectionId = null
                    }) {
                        Text("重置筛选")
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                visibleSections.forEach { section ->
                    MusicTemplateSectionCard(
                        section = section,
                        activeLang = activeData.language,
                        onOpenTrack = { track ->
                            val target = MusicTemplateCatalogRepository.resolveWikiTarget(
                                track = track,
                                currentLang = activeData.language
                            )
                            onWikiLinkClick(target)
                        },
                        onCopyCode = ::copyTemplateCode
                    )
                }
            }

            if (visibleSections.size < filteredSections.size) {
                val remain = filteredSections.size - visibleSections.size
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                ) {
                    FilledTonalButton(onClick = { visibleSectionLimit += 8 }) {
                        Text(
                            text = "展开更多作品 (剩余 $remain 部)",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    if (remain > 8) {
                        OutlinedButton(onClick = { visibleSectionLimit = filteredSections.size }) {
                            Text("显示全部")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MusicTemplateSectionCard(
    section: MusicTemplateSection,
    activeLang: MusicTemplateLang,
    onOpenTrack: (MusicTemplateTrack) -> Unit,
    onCopyCode: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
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
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = section.sectionTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f)
                ) {
                    Text(
                        text = "${section.totalTrackCount} 曲",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }

            section.groups.forEachIndexed { gIdx, group ->
                if (gIdx > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
                MusicTemplateWorkGroupBlock(
                    group = group,
                    showGroupHeader = section.groups.size > 1 ||
                        group.workFullTitle != section.sectionTitle ||
                        group.gameTemplateName != null ||
                        group.albumTemplateName != null,
                    onOpenTrack = onOpenTrack,
                    onCopyCode = onCopyCode
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MusicTemplateWorkGroupBlock(
    group: MusicTemplateWorkGroup,
    showGroupHeader: Boolean,
    onOpenTrack: (MusicTemplateTrack) -> Unit,
    onCopyCode: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showGroupHeader) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = group.workFullTitle,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (group.albumFullTitle.isNotBlank()) {
                    Text(
                        text = "收录专辑：${group.albumFullTitle}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val templates = listOfNotNull(group.gameTemplateName, group.albumTemplateName).distinct()
                    templates.forEach { tpl ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        ) {
                            Text(
                                text = "{{$tpl}}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            group.tracks.forEach { track ->
                MusicTemplateTrackRow(
                    track = track,
                    onOpenTrack = { onOpenTrack(track) },
                    onCopyCode = onCopyCode
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MusicTemplateTrackRow(
    track: MusicTemplateTrack,
    onOpenTrack: () -> Unit,
    onCopyCode: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Track index badge
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.widthIn(min = 34.dp)
                ) {
                    Text(
                        text = track.primaryBadgeIndex,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }

                // Clickable Track Title -> Wiki Page
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenTrack)
                        .padding(horizontal = 3.dp, vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = track.displayTitle,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (track.albumVariantTitle.isNotBlank()) {
                        Text(
                            text = "专辑版：${track.albumVariantTitle}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Stage code badge (e.g. T, 1-1, 6-2, E, S)
                if (track.stageCode.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
                    ) {
                        Text(
                            text = track.stageCode,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.5.sp
                            ),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            // Copyable monospace template syntax pills
            val codes = listOfNotNull(
                track.primaryTemplateCode.takeIf { it.isNotBlank() },
                track.stageTemplateCode?.takeIf { it.isNotBlank() },
                track.albumTemplateCode?.takeIf { it.isNotBlank() }
            ).distinct()

            if (codes.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    codes.forEachIndexed { idx, code ->
                        Surface(
                            onClick = { onCopyCode(code) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (idx == 0) {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                0.6.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = code,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "复制模板语法 $code",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
