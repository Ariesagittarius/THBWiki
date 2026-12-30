package cc.thbwiki.reader.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.PageRevisionItem
import cc.thbwiki.reader.data.model.PageRevisionsPage
import cc.thbwiki.reader.data.model.UserProfileFormatters
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import kotlinx.coroutines.launch
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

private sealed interface PageHistoryLoadPhase {
    data object Loading : PageHistoryLoadPhase
    data object Loaded : PageHistoryLoadPhase
    data class Error(val message: String) : PageHistoryLoadPhase
}

/**
 * Pure-native Material 3 Expressive (MD3E) Page History bottom sheet (`action=query&prop=revisions`).
 *
 * Features:
 * - Streaming `rvcontinue` pagination with automatic adjacent `sizeDiff` backfill across page boundaries
 * - Clickable editor pills routing directly to native `UserProfileScreen`
 * - Strict East-8 CST timestamps, localized change tags, and accessible byte-delta badges
 * - Direct one-tap actions per revision: **对比 Diff** (in-place [RevisionDiffBottomSheet]) and
 *   **预览此版** (native `action=parse&oldid=<revId>` rendering inside `ArticleScreen`)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PageHistoryBottomSheet(
    articleTitle: String,
    displayTitle: String,
    activePreviewRevId: Long?,
    fetchRevisions: suspend (title: String, continueToken: String?) -> PageRevisionsPage,
    onDismiss: () -> Unit,
    onInspectDiff: (PageRevisionItem) -> Unit,
    onPreviewRevision: (ArticleRevisionSnapshot) -> Unit,
    onReturnToLatest: () -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val isDark = LocalThbDarkTheme.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val listState = rememberLazyListState()

    var refreshSeq by remember(articleTitle) { mutableIntStateOf(0) }
    var phase by remember(articleTitle) { mutableStateOf<PageHistoryLoadPhase>(PageHistoryLoadPhase.Loading) }
    var revisions by remember(articleTitle) { mutableStateOf<List<PageRevisionItem>>(emptyList()) }
    var nextContinue by remember(articleTitle) { mutableStateOf<String?>(null) }
    var isLoadingMore by remember(articleTitle) { mutableStateOf(false) }
    var loadMoreError by remember(articleTitle) { mutableStateOf<String?>(null) }

    LaunchedEffect(articleTitle, refreshSeq) {
        phase = PageHistoryLoadPhase.Loading
        loadMoreError = null
        runCatching {
            fetchRevisions(articleTitle, null)
        }.onSuccess { page ->
            revisions = page.items
            nextContinue = page.nextContinue
            phase = PageHistoryLoadPhase.Loaded
        }.onFailure { e ->
            val msg = NetworkErrorFormatter.format(e, "词条编辑历史").toCompactMessage()
            phase = PageHistoryLoadPhase.Error(msg)
        }
    }

    fun loadMore() {
        val token = nextContinue ?: return
        if (isLoadingMore || phase !is PageHistoryLoadPhase.Loaded) return
        scope.launch {
            isLoadingMore = true
            loadMoreError = null
            runCatching {
                fetchRevisions(articleTitle, token)
            }.onSuccess { page ->
                val seen = revisions.mapTo(HashSet()) { it.revId }
                val fresh = page.items.filter { it.revId !in seen }
                revisions = WikiRevisionFormatters.computeRevisionSizeDiffs(revisions + fresh)
                nextContinue = if (page.nextContinue == token || fresh.isEmpty()) null else page.nextContinue
            }.onFailure { e ->
                loadMoreError = NetworkErrorFormatter.format(e, "更多修订记录").toCompactMessage()
            }
            isLoadingMore = false
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 4
        }
    }
    LaunchedEffect(shouldLoadMore, nextContinue) {
        if (shouldLoadMore && nextContinue != null && loadMoreError == null) {
            loadMore()
        }
    }

    val maxListHeight = (screenHeightDp * 0.62f).coerceIn(280f, 580f).dp
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Editorial Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = MaterialShapes.Cookie6Sided.toShape(),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "词条编辑历史",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(displayTitle.ifBlank { articleTitle })
                            if (revisions.isNotEmpty()) {
                                append(" · 已载入 ${revisions.size}${if (nextContinue != null) "+" else ""} 个版本")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { refreshSeq += 1 }) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "刷新修订历史"
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭编辑历史"
                    )
                }
            }

            HorizontalDivider(
                thickness = 0.6.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )

            // 2. Body
            AnimatedContent(
                targetState = phase,
                contentKey = { p ->
                    when (p) {
                        PageHistoryLoadPhase.Loading -> "loading"
                        PageHistoryLoadPhase.Loaded -> "loaded"
                        is PageHistoryLoadPhase.Error -> "error"
                    }
                },
                transitionSpec = {
                    if (reduceMotion) {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    } else {
                        (fadeIn(effectsSpec) + scaleIn(spatialSpec, initialScale = 0.985f))
                            .togetherWith(fadeOut(effectsSpec))
                    }
                },
                label = "pageHistoryPhase",
                modifier = Modifier.fillMaxWidth()
            ) { currentPhase ->
                when (currentPhase) {
                    PageHistoryLoadPhase.Loading -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ExpressiveLoadingView(
                                message = "正在读取修订历史轨迹…",
                                contained = false
                            )
                            LinearWavyProgressIndicator(
                                modifier = Modifier.width(168.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                amplitude = if (reduceMotion) 0f else 1f,
                                wavelength = 22.dp
                            )
                        }
                    }

                    is PageHistoryLoadPhase.Error -> {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = MaterialShapes.SoftBurst.toShape(),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = currentPhase.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                                FilledTonalButton(
                                    onClick = { refreshSeq += 1 },
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("重新加载")
                                }
                            }
                        }
                    }

                    PageHistoryLoadPhase.Loaded -> {
                        if (revisions.isEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 16.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Text(
                                        text = "暂无公开修订记录",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "该页面尚未创建，或为特殊结构化讨论页面。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = maxListHeight)
                                    .nestedScroll(rememberSmoothBottomSheetNestedScroll()),
                                contentPadding = PaddingValues(bottom = 22.dp),
                                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                            ) {
                                itemsIndexed(
                                    items = revisions,
                                    key = { _, rev -> "page_rev_${rev.revId}" }
                                ) { index, rev ->
                                    val isLatest = index == 0
                                    val isCurrentPreview = activePreviewRevId != null && rev.revId == activePreviewRevId
                                    PageRevisionSegmentedCard(
                                        item = rev,
                                        index = index,
                                        count = revisions.size,
                                        isLatest = isLatest,
                                        isCurrentPreview = isCurrentPreview,
                                        hasActiveSnapshot = activePreviewRevId != null,
                                        isDark = isDark,
                                        onOpenUserProfile = {
                                            if (rev.user.isNotBlank()) {
                                                onDismiss()
                                                onOpenUserProfile(rev.user, rev.userId)
                                            }
                                        },
                                        onInspectDiff = { onInspectDiff(rev) },
                                        onPreview = {
                                            onDismiss()
                                            if (isLatest && activePreviewRevId != null) {
                                                onReturnToLatest()
                                            } else {
                                                onPreviewRevision(rev.toRevisionSnapshot())
                                            }
                                        }
                                    )
                                }

                                item(key = "page_history_footer") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 12.dp, bottom = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        when {
                                            isLoadingMore -> {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    LoadingIndicator(
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(22.dp)
                                                    )
                                                    Text(
                                                        text = "加载更早修订…",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            !loadMoreError.isNullOrBlank() -> {
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = loadMoreError!!,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.error
                                                    )
                                                    TextButton(onClick = { loadMore() }) {
                                                        Text("重试加载")
                                                    }
                                                }
                                            }
                                            nextContinue != null -> {
                                                TextButton(onClick = { loadMore() }) {
                                                    Text("加载更早的修订记录")
                                                }
                                            }
                                            else -> {
                                                Text(
                                                    text = "已加载全部 ${revisions.size} 条历史修订",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PageRevisionSegmentedCard(
    item: PageRevisionItem,
    index: Int,
    count: Int,
    isLatest: Boolean,
    isCurrentPreview: Boolean,
    hasActiveSnapshot: Boolean,
    isDark: Boolean,
    onOpenUserProfile: () -> Unit,
    onInspectDiff: () -> Unit,
    onPreview: () -> Unit
) {
    val effectiveComment = remember(item.comment, item.parsedCommentHtml) {
        item.comment.ifBlank { WikiRevisionFormatters.extractPlainSummary(item.parsedCommentHtml) }
    }
    val (sectionTag, summaryBody) = remember(effectiveComment) {
        UserProfileFormatters.parseEditComment(effectiveComment)
    }
    val summaryText = remember(sectionTag, summaryBody) {
        buildString {
            if (!sectionTag.isNullOrBlank()) append("「$sectionTag」")
            if (summaryBody.isNotBlank()) {
                if (isNotEmpty()) append(" ")
                append(summaryBody)
            }
        }
    }
    val formattedTime = remember(item.timestampIso) {
        WikiRevisionFormatters.formatCstTime(item.timestampIso)
    }
    val diffText = remember(item.sizeDiff) {
        UserProfileFormatters.formatSizeDiff(item.sizeDiff)
    }
    val (diffBg, diffFg) = when {
        item.sizeDiff == null || item.sizeDiff == 0 ->
            MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
        item.sizeDiff > 0 ->
            if (isDark) Color(0xFF163D2B) to Color(0xFF90E6B6)
            else Color(0xFFDDF6E8) to Color(0xFF0C5633)
        else ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }
    val diffA11y = when {
        item.sizeDiff == null -> "字节变化未知"
        item.sizeDiff > 0 -> "增加 ${item.sizeDiff} 字节"
        item.sizeDiff < 0 -> "减少 ${-item.sizeDiff} 字节"
        else -> "字节数无变化"
    }

    val containerColor = if (isCurrentPreview) {
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = if (isDark) 0.34f else 0.48f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val border = if (isCurrentPreview) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f))
    } else {
        null
    }

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = containerColor,
        border = border
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Row 1: Rev ID + badges + byte delta
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = "#${item.revId}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = ThbCodeFontFamily
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                    )
                }

                if (isCurrentPreview) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.tertiary
                    ) {
                        Text(
                            text = "当前预览",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onTertiary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                } else if (isLatest) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "最新",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }

                if (item.isNewPage) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "新建",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                        )
                    }
                } else if (item.isMinor) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = "小",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                if (item.sizeDiff != null) {
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = diffBg,
                        modifier = Modifier.semantics { contentDescription = diffA11y }
                    ) {
                        Text(
                            text = diffText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                fontFamily = ThbCodeFontFamily
                            ),
                            color = diffFg,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                        )
                    }
                } else if (item.sizeBytes != null) {
                    Text(
                        text = "${item.sizeBytes} B",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Row 2: Clickable Editor + East-8 Timestamp
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (item.user.isNotBlank()) {
                    val userInteraction = remember(item.revId, item.user) { MutableInteractionSource() }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .clip(CircleShape)
                            .expressivePressMotion(userInteraction, pressedScale = 0.96f)
                            .clickable(
                                interactionSource = userInteraction,
                                indication = ripple(bounded = true),
                                role = Role.Button,
                                onClickLabel = "查看编者 ${item.user} 主页",
                                onClick = onOpenUserProfile
                            )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = item.user,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (formattedTime.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = formattedTime,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Row 3: Edit Summary + Tags
            if (summaryText.isNotBlank() || item.tags.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (summaryText.isNotBlank()) {
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (item.tags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            item.tags.take(3).forEach { rawTag ->
                                val label = WikiRevisionFormatters.localizeTag(rawTag)
                                if (label.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Row 4: Clean two-pill action row (Diff + Native Render Preview)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val diffInteraction = remember(item.revId, "diff") { MutableInteractionSource() }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 36.dp)
                        .clip(CircleShape)
                        .expressivePressMotion(diffInteraction, pressedScale = 0.97f)
                        .clickable(
                            interactionSource = diffInteraction,
                            indication = ripple(bounded = true),
                            role = Role.Button,
                            onClick = onInspectDiff
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (item.isNewPage) Icons.Rounded.AutoAwesome else Icons.AutoMirrored.Rounded.CompareArrows,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (item.isNewPage) "查看创建" else "对比 Diff",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                val previewInteraction = remember(item.revId, "preview") { MutableInteractionSource() }
                val previewEnabled = !isCurrentPreview && !(isLatest && !hasActiveSnapshot)
                val previewBg = when {
                    isCurrentPreview -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f)
                    isLatest && !hasActiveSnapshot -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    isLatest && hasActiveSnapshot -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.secondaryContainer
                }
                val previewFg = when {
                    isCurrentPreview -> MaterialTheme.colorScheme.tertiary
                    isLatest -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.onSecondaryContainer
                }
                val previewIcon = when {
                    isCurrentPreview || (isLatest && !hasActiveSnapshot) -> Icons.Rounded.CheckCircle
                    isLatest && hasActiveSnapshot -> Icons.Rounded.Restore
                    else -> Icons.Rounded.Visibility
                }
                val previewLabel = when {
                    isCurrentPreview -> "正在预览"
                    isLatest && !hasActiveSnapshot -> "当前版本"
                    isLatest && hasActiveSnapshot -> "返回最新"
                    else -> "预览此版"
                }

                Surface(
                    shape = CircleShape,
                    color = previewBg,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 36.dp)
                        .clip(CircleShape)
                        .then(
                            if (previewEnabled) {
                                Modifier
                                    .expressivePressMotion(previewInteraction, pressedScale = 0.97f)
                                    .clickable(
                                        interactionSource = previewInteraction,
                                        indication = ripple(bounded = true),
                                        role = Role.Button,
                                        onClick = onPreview
                                    )
                            } else {
                                Modifier
                            }
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = previewIcon,
                            contentDescription = null,
                            tint = previewFg,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = previewLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = previewFg,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}
