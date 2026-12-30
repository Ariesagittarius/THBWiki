package cc.thbwiki.reader.ui.screens.special

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.SpecialFileListFilter
import cc.thbwiki.reader.data.special.SpecialFileMimeFilter
import cc.thbwiki.reader.data.special.SpecialFileSortMode
import cc.thbwiki.reader.data.special.SpecialMediaFileItem
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.FullscreenImageViewerDialog
import cc.thbwiki.reader.ui.components.RatedImageGate
import cc.thbwiki.reader.ui.components.WikiConnectedModeGroup
import cc.thbwiki.reader.ui.components.shouldMaskRatedImage
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

/**
 * Pure-native MD3E site-wide media gallery for `特殊:文件列表` / `特殊:新建文件`
 * (`Special:ListFiles` / `Special:NewFiles`).
 *
 * Strictly enforces [RatedImageGate] across every rated file card (`pageprops["content-rating"]`
 * and upload summary fallback), supports switching between newest uploads (`aisort=timestamp`,
 * with uploader filter `aiuser`) and alphabetical index (`aisort=name`, with `aiprefix`),
 * plus MIME/type filtering and adaptive multi-column grid pagination.
 */
@Composable
fun SpecialListFilesScreen(
    repository: WikiRepository,
    initialUser: String = "",
    initialPrefix: String = "",
    preferNewest: Boolean = true,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val gridState = rememberLazyGridState()

    var sortModeOrdinal by rememberSaveable(initialUser, initialPrefix, preferNewest) {
        mutableIntStateOf(
            when {
                initialUser.isNotBlank() -> SpecialFileSortMode.TIMESTAMP.ordinal
                !preferNewest || initialPrefix.isNotBlank() -> SpecialFileSortMode.NAME.ordinal
                else -> SpecialFileSortMode.TIMESTAMP.ordinal
            }
        )
    }
    val sortMode = SpecialFileSortMode.entries.getOrElse(sortModeOrdinal) { SpecialFileSortMode.TIMESTAMP }

    var descending by rememberSaveable(sortModeOrdinal) {
        mutableStateOf(sortMode == SpecialFileSortMode.TIMESTAMP)
    }
    var userInput by rememberSaveable(initialUser) { mutableStateOf(initialUser.trim()) }
    var committedUser by rememberSaveable(initialUser) { mutableStateOf(initialUser.trim()) }
    var prefixInput by rememberSaveable(initialPrefix) { mutableStateOf(initialPrefix.trim()) }
    var committedPrefix by rememberSaveable(initialPrefix) { mutableStateOf(initialPrefix.trim()) }
    var mimeOrdinal by rememberSaveable { mutableIntStateOf(SpecialFileMimeFilter.ALL.ordinal) }
    val mimeFilter = SpecialFileMimeFilter.entries.getOrElse(mimeOrdinal) { SpecialFileMimeFilter.ALL }

    var items by remember { mutableStateOf<List<SpecialMediaFileItem>>(emptyList()) }
    var nextContinue by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var viewerImage by remember { mutableStateOf<GalleryImage?>(null) }

    val activeFilter = remember(sortMode, descending, committedPrefix, committedUser, mimeFilter) {
        SpecialFileListFilter(
            sortMode = sortMode,
            descending = descending,
            prefix = if (sortMode == SpecialFileSortMode.NAME) committedPrefix else "",
            uploader = if (sortMode == SpecialFileSortMode.TIMESTAMP) committedUser else "",
            mimeFilter = mimeFilter
        )
    }

    LaunchedEffect(activeFilter, refreshNonce) {
        isLoading = true
        errorMsg = null
        loadMoreError = null
        runCatching {
            repository.specialMediaAndFeed.fetchFileList(
                filter = activeFilter,
                continueToken = null,
                limit = 24
            )
        }.onSuccess { page ->
            items = page.items
            nextContinue = page.nextContinue
            if (gridState.firstVisibleItemIndex > 0) {
                gridState.scrollToItem(0, 0)
            }
        }.onFailure { err ->
            errorMsg = NetworkErrorFormatter.format(err, "全站文件列表").toCompactMessage()
        }
        isLoading = false
    }

    fun loadMore() {
        val token = nextContinue ?: return
        if (isLoading || isLoadingMore) return
        val snapFilter = activeFilter
        scope.launch {
            isLoadingMore = true
            loadMoreError = null
            runCatching {
                repository.specialMediaAndFeed.fetchFileList(
                    filter = snapFilter,
                    continueToken = token,
                    limit = 24
                )
            }.onSuccess { page ->
                if (snapFilter == activeFilter) {
                    val seen = items.mapTo(HashSet()) { it.canonicalTitle }
                    val fresh = page.items.filter { it.canonicalTitle !in seen }
                    items = items + fresh
                    nextContinue = if (page.nextContinue == token || fresh.isEmpty()) null else page.nextContinue
                }
            }.onFailure { err ->
                loadMoreError = NetworkErrorFormatter.format(err, "更多文件").toCompactMessage()
            }
            isLoadingMore = false
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val total = info.totalItemsCount
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && last >= total - 6
        }
    }
    LaunchedEffect(shouldLoadMore, nextContinue) {
        if (shouldLoadMore && nextContinue != null && loadMoreError == null) {
            loadMore()
        }
    }

    val showBackToTop by remember {
        computedStateOf { gridState.firstVisibleItemIndex >= 8 }
    }

    val subtitleText = buildString {
        append(sortMode.label)
        if (activeFilter.uploader.isNotBlank()) append(" · 上传者：${activeFilter.uploader}")
        if (activeFilter.prefix.isNotBlank()) append(" · 前缀「${activeFilter.prefix}」")
        if (mimeFilter != SpecialFileMimeFilter.ALL) append(" · ${mimeFilter.label}")
        if (items.isNotEmpty()) append(" · ${items.size}${if (nextContinue != null) "+" else ""} 个")
    }

    SpecialPageScaffold(
        title = "文件列表",
        subtitle = subtitleText,
        onBack = onBack,
        modifier = modifier,
        actions = {
            IconButton(
                onClick = { refreshNonce++ },
                enabled = !isLoading
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "刷新文件列表"
                )
            }
        },
        floatingActionButton = {
            SpecialQuickBackToTopFab(
                visible = showBackToTop,
                onClick = { scope.launch { gridState.animateScrollToItem(0) } }
            )
        }
    ) { _, adaptive ->
        val hPad = adaptive.browseHorizontalPadding
        val gridColumns = when {
            adaptive.isExpandedOrWider -> 4
            adaptive.isMediumOrWider -> 3
            else -> 2
        }

        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = hPad, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Mode switch + direction toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                        WikiConnectedModeGroup(
                            options = SpecialFileSortMode.entries.map { it.label },
                            selectedIndex = sortMode.ordinal,
                            onSelect = { idx ->
                                val nextMode = SpecialFileSortMode.entries[idx]
                                if (nextMode != sortMode) {
                                    sortModeOrdinal = nextMode.ordinal
                                    descending = nextMode == SpecialFileSortMode.TIMESTAMP
                                }
                            },
                            compact = true
                        )
                    }

                    Spacer(Modifier.weight(1f))

                    AssistChip(
                        onClick = { descending = !descending },
                        shape = CircleShape,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.SwapVert,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                text = when {
                                    sortMode == SpecialFileSortMode.TIMESTAMP && descending -> "最新优先"
                                    sortMode == SpecialFileSortMode.TIMESTAMP -> "最早优先"
                                    descending -> "Z→A"
                                    else -> "A→Z"
                                }
                            )
                        }
                    )
                }

                // Contextual filter input (respecting MediaWiki `aiuser` <-> `aisort=timestamp` & `aiprefix` <-> `aisort=name`)
                if (sortMode == SpecialFileSortMode.TIMESTAMP) {
                    SpecialSearchInputBar(
                        value = userInput,
                        onValueChange = { userInput = it },
                        placeholder = "按上传者筛选（例如 VincentDirac）",
                        leadingIcon = Icons.Rounded.Person,
                        submitLabel = "筛选",
                        onSubmit = {
                            val clean = userInput.trim()
                            if (clean != committedUser) committedUser = clean else refreshNonce++
                        }
                    )
                } else {
                    SpecialSearchInputBar(
                        value = prefixInput,
                        onValueChange = { prefixInput = it },
                        placeholder = "按文件名前缀索引（例如 Th06、封面）",
                        leadingIcon = Icons.Rounded.Search,
                        submitLabel = "检索",
                        onSubmit = {
                            val clean = prefixInput.trim()
                            if (clean != committedPrefix) committedPrefix = clean else refreshNonce++
                        }
                    )
                }

                // MIME / media type quick filter chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SpecialFileMimeFilter.entries.forEach { preset ->
                        val selected = preset == mimeFilter
                        FilterChip(
                            selected = selected,
                            onClick = { mimeOrdinal = preset.ordinal },
                            shape = CircleShape,
                            label = { Text(preset.label) },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                                    )
                                }
                            } else null
                        )
                    }
                }
            }

            AnimatedContent(
                targetState = Triple(isLoading && items.isEmpty(), errorMsg != null && items.isEmpty(), items.isEmpty()),
                transitionSpec = {
                    if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                    else fadeIn() togetherWith fadeOut()
                },
                label = "specialListFilesState",
                modifier = Modifier.weight(1f)
            ) { (showLoading, showError, showEmpty) ->
                when {
                    showLoading -> {
                        ExpressiveLoadingView(
                            message = "正在加载全站媒体相册库…",
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    showError -> {
                        SpecialErrorStateCard(
                            message = errorMsg ?: "无法加载文件列表",
                            onRetry = { refreshNonce++ },
                            modifier = Modifier.padding(horizontal = hPad)
                        )
                    }

                    showEmpty -> {
                        SpecialEmptyStateCard(
                            icon = Icons.Rounded.Collections,
                            title = "未找到匹配的媒体文件",
                            description = "在当前排序、筛选与文件类型条件下没有可展示的条目。",
                            actionLabel = "重置筛选",
                            onAction = {
                                userInput = ""
                                committedUser = ""
                                prefixInput = ""
                                committedPrefix = ""
                                mimeOrdinal = SpecialFileMimeFilter.ALL.ordinal
                            },
                            modifier = Modifier.padding(horizontal = hPad)
                        )
                    }

                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(gridColumns),
                            state = gridState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = hPad,
                                end = hPad,
                                top = 8.dp,
                                bottom = 28.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(
                                items = items,
                                key = { item -> "file_${item.pageId}_${item.canonicalTitle}" }
                            ) { item ->
                                MediaGalleryGridCard(
                                    item = item,
                                    onOpenFileArticle = { onOpenArticle(item.canonicalTitle) },
                                    onOpenUserProfile = { onOpenUserProfile(item.user, 0) },
                                    onInspectFullscreen = { img -> viewerImage = img }
                                )
                            }

                            item(
                                key = "files_footer",
                                span = { GridItemSpan(maxLineSpan) }
                            ) {
                                SpecialPaginationFooter(
                                    isLoadingMore = isLoadingMore,
                                    hasMore = nextContinue != null,
                                    loadMoreError = loadMoreError,
                                    loadedCount = items.size,
                                    unitLabel = "个文件",
                                    onLoadMore = ::loadMore
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    viewerImage?.let { img ->
        FullscreenImageViewerDialog(
            image = img,
            onDismiss = { viewerImage = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MediaGalleryGridCard(
    item: SpecialMediaFileItem,
    onOpenFileArticle: () -> Unit,
    onOpenUserProfile: () -> Unit,
    onInspectFullscreen: (GalleryImage) -> Unit
) {
    val isMasked = shouldMaskRatedImage(item.canonicalTitle, item.contentRating)
    val timeLabel = remember(item.timestampIso) {
        WikiRevisionFormatters.formatCstTime(item.timestampIso)
    }
    val sizeLabel = remember(item.sizeBytes) {
        formatByteSize(item.sizeBytes)
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onOpenFileArticle)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Media preview stage (uniform 1:1 card visual rhythm, strictly guarded by RatedImageGate)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                if (item.isImage && item.displayPreviewUrl.isNotBlank()) {
                    RatedImageGate(
                        imageKey = item.canonicalTitle,
                        rating = item.contentRating,
                        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                        minHeight = 0.dp,
                        compact = true,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        AsyncImage(
                            model = item.displayPreviewUrl,
                            contentDescription = item.fileName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    if (!isMasked) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.48f),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(7.dp)
                                .size(30.dp)
                                .clip(CircleShape)
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = "查看大图 ${item.fileName}"
                                ) {
                                    onInspectFullscreen(
                                        GalleryImage(
                                            thumbnailUrl = item.displayPreviewUrl,
                                            fullUrl = item.url.ifBlank { item.displayPreviewUrl },
                                            caption = item.fileName
                                        )
                                    )
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.ZoomIn,
                                    contentDescription = "查看大图",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (item.isAudio) Icons.Rounded.AudioFile else Icons.AutoMirrored.Rounded.InsertDriveFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(34.dp)
                        )
                        if (item.mime.isNotBlank()) {
                            Text(
                                text = item.mime.substringAfter('/').uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = ThbCodeFontFamily
                                ),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
            }

            // Metadata column
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 11.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.fileName,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                        lineHeight = 17.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (item.width != null && item.height != null) {
                        SpecialTonalBadge(text = "${item.width}×${item.height}")
                    }
                    if (sizeLabel.isNotBlank()) {
                        SpecialTonalBadge(text = sizeLabel)
                    }
                }

                if (item.user.isNotBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onOpenUserProfile)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = item.user,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (timeLabel.isNotBlank()) {
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
