package cc.thbwiki.reader.ui.screens.special

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.CategoryTreeBranchState
import cc.thbwiki.reader.data.special.CategoryTreeFlattener
import cc.thbwiki.reader.data.special.CategoryTreeMemberInfo
import cc.thbwiki.reader.data.special.ThbCategoryTreePresets
import cc.thbwiki.reader.data.special.VisibleCategoryTreeRow
import cc.thbwiki.reader.data.special.normalizeCategoryKey
import cc.thbwiki.reader.data.special.normalizeCategoryName
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.WikiSegmentedItemContainer
import cc.thbwiki.reader.ui.components.safeNormalizedFraction
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import kotlinx.coroutines.launch

/**
 * Pure-native MD3E hierarchical knowledge-tree explorer for `特殊:分类树` (`Special:CategoryTree`).
 *
 * Features:
 * - Curated root chips verified against live `thwiki.cc` (`官方分类`, `官方作品`, `同人分类`, `官方角色`, `原曲`, `系统维护`, `THBWiki`)
 * - On-demand lazy expansion with spring-rotated arrows (`LocalThbReduceMotion`-aware)
 * - Ancestor-path cycle protection via [CategoryTreeFlattener] preventing infinite recursion
 * - Per-node loading, inline error retry, and `gcmcontinue` branch pagination
 * - Member count capsules (`子分类 / 词条 / 文件`) and direct jump to `分类:<name>`
 */
@Composable
fun SpecialCategoryTreeScreen(
    repository: WikiRepository,
    initialRootCategory: String = "",
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val listState = rememberLazyListState()

    val normalizedInitial = remember(initialRootCategory) {
        normalizeCategoryName(initialRootCategory).ifBlank { ThbCategoryTreePresets.DEFAULT_ROOT }
    }
    var rootInput by rememberSaveable(normalizedInitial) { mutableStateOf(normalizedInitial) }
    var committedRoot by rememberSaveable(normalizedInitial) { mutableStateOf(normalizedInitial) }
    var includePages by rememberSaveable { mutableStateOf(false) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    var rootNode by remember { mutableStateOf<CategoryTreeMemberInfo?>(null) }
    var isRootLoading by remember { mutableStateOf(true) }
    var rootError by remember { mutableStateOf<String?>(null) }
    var expandedNodePathIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val branches = remember { mutableStateMapOf<String, CategoryTreeBranchState>() }

    fun loadBranchChildren(categoryName: String, loadMore: Boolean = false) {
        val cleanName = normalizeCategoryName(categoryName)
        val key = normalizeCategoryKey(cleanName)
        val existing = branches[key]
        if (loadMore) {
            val token = existing?.nextContinue ?: return
            if (existing.isLoadingMore || existing.isLoading) return
            branches[key] = existing.copy(isLoadingMore = true, errorMessage = null)
            scope.launch {
                runCatching {
                    repository.specialMediaAndFeed.fetchCategoryTreeChildren(
                        categoryName = cleanName,
                        includePages = includePages,
                        continueToken = token
                    )
                }.onSuccess { page ->
                    val current = branches[key] ?: CategoryTreeBranchState()
                    val seen = current.children.mapTo(HashSet()) { "${it.namespace}:${it.title}" }
                    val fresh = page.items.filter { "${it.namespace}:${it.title}" !in seen }
                    val next = if (page.nextContinue == token || fresh.isEmpty()) null else page.nextContinue
                    branches[key] = current.copy(
                        children = current.children + fresh,
                        nextContinue = next,
                        isLoadingMore = false,
                        hasLoadedOnce = true,
                        errorMessage = null
                    )
                }.onFailure { err ->
                    val current = branches[key] ?: CategoryTreeBranchState()
                    branches[key] = current.copy(
                        isLoadingMore = false,
                        errorMessage = NetworkErrorFormatter.format(err, "子分类「$cleanName」").toCompactMessage()
                    )
                }
            }
        } else {
            if (existing?.isLoading == true) return
            branches[key] = (existing ?: CategoryTreeBranchState()).copy(
                isLoading = true,
                errorMessage = null
            )
            scope.launch {
                runCatching {
                    repository.specialMediaAndFeed.fetchCategoryTreeChildren(
                        categoryName = cleanName,
                        includePages = includePages,
                        continueToken = null
                    )
                }.onSuccess { page ->
                    branches[key] = CategoryTreeBranchState(
                        children = page.items,
                        nextContinue = page.nextContinue,
                        isLoading = false,
                        isLoadingMore = false,
                        hasLoadedOnce = true,
                        errorMessage = null
                    )
                }.onFailure { err ->
                    branches[key] = (branches[key] ?: CategoryTreeBranchState()).copy(
                        isLoading = false,
                        errorMessage = NetworkErrorFormatter.format(err, "分类「$cleanName」").toCompactMessage()
                    )
                }
            }
        }
    }

    LaunchedEffect(committedRoot, includePages, refreshNonce) {
        val cleanRoot = normalizeCategoryName(committedRoot)
        isRootLoading = true
        rootError = null
        branches.clear()
        expandedNodePathIds = emptySet()

        runCatching {
            val info = repository.specialMediaAndFeed.fetchCategoryRootInfo(cleanRoot)
                ?: throw IllegalStateException("未在 THBWiki 上找到「分类:$cleanRoot」或该分类暂无任何成员")
            val childrenPage = repository.specialMediaAndFeed.fetchCategoryTreeChildren(
                categoryName = info.displayName,
                includePages = includePages,
                continueToken = null
            )
            info to childrenPage
        }.onSuccess { (info, childrenPage) ->
            rootNode = info
            val rootPathId = "root:${info.normalizedKey}"
            expandedNodePathIds = setOf(rootPathId)
            branches[info.normalizedKey] = CategoryTreeBranchState(
                children = childrenPage.items,
                nextContinue = childrenPage.nextContinue,
                isLoading = false,
                hasLoadedOnce = true
            )
            if (listState.firstVisibleItemIndex > 0) {
                listState.scrollToItem(0, 0)
            }
        }.onFailure { err ->
            rootNode = null
            rootError = NetworkErrorFormatter.format(err, "分类树「$cleanRoot」").toCompactMessage()
        }
        isRootLoading = false
    }

    fun toggleExpandNode(row: VisibleCategoryTreeRow) {
        if (!row.member.isSubcategory || row.isCycleReference) return
        if (row.depth >= CategoryTreeFlattener.MAX_EXPAND_DEPTH) return
        val pathId = row.nodePathId
        if (pathId in expandedNodePathIds) {
            expandedNodePathIds = expandedNodePathIds - pathId
        } else {
            expandedNodePathIds = expandedNodePathIds + pathId
            val existing = branches[row.member.normalizedKey]
            if (existing == null || (!existing.hasLoadedOnce && !existing.isLoading)) {
                loadBranchChildren(row.member.displayName, loadMore = false)
            }
        }
    }

    val visibleRows by remember(rootNode, expandedNodePathIds, includePages, branches.toMap()) {
        derivedStateOf {
            val root = rootNode ?: return@derivedStateOf emptyList()
            CategoryTreeFlattener.flatten(
                rootNode = root,
                expandedNodePathIds = expandedNodePathIds,
                branchesByCategoryKey = branches.toMap(),
                includePages = includePages
            )
        }
    }

    val showBackToTop by remember {
        computedStateOf { listState.firstVisibleItemIndex >= 8 }
    }

    val subtitleText = buildString {
        append("根分类：$committedRoot")
        rootNode?.let { r ->
            append(" · ${r.subcatCount} 子分类 / ${r.pageCount} 词条")
        }
    }

    SpecialPageScaffold(
        title = "分类树",
        subtitle = subtitleText,
        onBack = onBack,
        modifier = modifier,
        actions = {
            IconButton(
                onClick = { refreshNonce++ },
                enabled = !isRootLoading
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "刷新分类树"
                )
            }
        },
        floatingActionButton = {
            SpecialQuickBackToTopFab(
                visible = showBackToTop,
                onClick = { scope.launch { listState.animateScrollToItem(0) } }
            )
        }
    ) { _, adaptive ->
        val hPad = adaptive.browseHorizontalPadding

        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = hPad, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpecialSearchInputBar(
                    value = rootInput,
                    onValueChange = { rootInput = it },
                    placeholder = "输入根分类名称（如 官方分类、官方作品、原曲）",
                    leadingIcon = Icons.Rounded.AccountTree,
                    submitLabel = "展开",
                    onSubmit = {
                        val clean = normalizeCategoryName(rootInput)
                        if (clean.isNotBlank()) {
                            rootInput = clean
                            if (clean != committedRoot) committedRoot = clean else refreshNonce++
                        }
                    }
                )

                // Curated verified root categories + show-pages toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = includePages,
                        onClick = { includePages = !includePages },
                        shape = CircleShape,
                        label = { Text("含词条页") },
                        leadingIcon = if (includePages) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(FilterChipDefaults.IconSize)
                                )
                            }
                        } else null
                    )

                    ThbCategoryTreePresets.CURATED_ROOTS.forEach { preset ->
                        val selected = committedRoot.equals(preset.categoryName, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = {
                                rootInput = preset.categoryName
                                if (committedRoot != preset.categoryName) {
                                    committedRoot = preset.categoryName
                                } else {
                                    refreshNonce++
                                }
                            },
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
                targetState = Triple(isRootLoading, rootError != null, visibleRows.isEmpty()),
                transitionSpec = {
                    if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                    else fadeIn() togetherWith fadeOut()
                },
                label = "specialCategoryTreeState",
                modifier = Modifier.weight(1f)
            ) { (showLoading, showError, showEmpty) ->
                when {
                    showLoading -> {
                        ExpressiveLoadingView(
                            message = "正在构建「$committedRoot」知识树…",
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    showError -> {
                        SpecialErrorStateCard(
                            message = rootError ?: "无法加载分类树",
                            onRetry = { refreshNonce++ },
                            modifier = Modifier.padding(horizontal = hPad)
                        )
                    }

                    showEmpty -> {
                        SpecialEmptyStateCard(
                            icon = Icons.Rounded.AccountTree,
                            title = "暂无可展开的分类节点",
                            description = "请尝试切换其他根分类，或勾选「含词条页」查看直属词条。",
                            modifier = Modifier.padding(horizontal = hPad)
                        )
                    }

                    else -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = hPad,
                                end = hPad,
                                top = 6.dp,
                                bottom = 32.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                        ) {
                            itemsIndexed(
                                items = visibleRows,
                                key = { _, row -> row.rowKey }
                            ) { idx, row ->
                                CategoryTreeNodeCard(
                                    row = row,
                                    index = idx,
                                    count = visibleRows.size,
                                    reduceMotion = reduceMotion,
                                    onToggleExpand = { toggleExpandNode(row) },
                                    onOpenTarget = { onOpenArticle(row.member.title) },
                                    onRetryNode = { loadBranchChildren(row.member.displayName, loadMore = false) },
                                    onLoadMoreChildren = { loadBranchChildren(row.member.displayName, loadMore = true) }
                                )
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
private fun CategoryTreeNodeCard(
    row: VisibleCategoryTreeRow,
    index: Int,
    count: Int,
    reduceMotion: Boolean,
    onToggleExpand: () -> Unit,
    onOpenTarget: () -> Unit,
    onRetryNode: () -> Unit,
    onLoadMoreChildren: () -> Unit
) {
    val member = row.member
    val canExpand = member.isSubcategory &&
        !row.isCycleReference &&
        row.depth < CategoryTreeFlattener.MAX_EXPAND_DEPTH &&
        (member.subcatCount > 0 || member.pageCount > 0 || member.totalSize > 0)

    val rawChevronProgress by animateFloatAsState(
        targetValue = if (row.isExpanded) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "categoryTreeChevron"
    )
    val chevronRotation = 90f * safeNormalizedFraction(rawChevronProgress)

    val containerColor = when {
        row.depth == 0 -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        member.isSubcategory -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val visualDepth = row.depth.coerceAtMost(5)

    WikiSegmentedItemContainer(
        index = index,
        count = count,
        containerColor = containerColor,
        border = if (!member.isSubcategory) {
            BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        } else null
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .clickable {
                        if (canExpand) onToggleExpand() else onOpenTarget()
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Depth hierarchy guides (fixed widths, zero IntrinsicSize!)
                if (visualDepth > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        repeat(visualDepth) { level ->
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(24.dp)
                                    .clip(CircleShape)
                                    .background(
                                        MaterialTheme.colorScheme.outlineVariant.copy(
                                            alpha = if (level == visualDepth - 1) 0.85f else 0.4f
                                        )
                                    )
                            )
                        }
                    }
                }

                // Expand/collapse chevron or leaf icon
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .then(
                            if (canExpand) Modifier.clickable(role = Role.Button, onClick = onToggleExpand)
                            else Modifier
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        row.isCycleReference -> {
                            Icon(
                                imageVector = Icons.Rounded.Loop,
                                contentDescription = "循环引用",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(17.dp)
                            )
                        }

                        row.isLoading -> {
                            LoadingIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        canExpand -> {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = if (row.isExpanded) "收起子分类" else "展开子分类",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(20.dp)
                                    .graphicsLayer { rotationZ = chevronRotation }
                            )
                        }

                        member.isSubcategory -> {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.size(17.dp)
                            )
                        }

                        else -> {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Article,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.width(4.dp))

                if (member.isSubcategory && !row.isCycleReference) {
                    Icon(
                        imageVector = if (row.isExpanded) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = if (row.depth == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(17.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = member.displayName,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (member.isSubcategory) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (member.isSubcategory) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (row.isCycleReference) {
                                SpecialTonalBadge(
                                    text = "循环引用",
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            } else {
                                if (member.subcatCount > 0) {
                                    SpecialTonalBadge(
                                        text = "${member.subcatCount} 子分类",
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                                if (member.pageCount > 0) {
                                    SpecialTonalBadge(
                                        text = "${member.pageCount} 词条",
                                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                if (member.fileCount > 0) {
                                    SpecialTonalBadge(text = "${member.fileCount} 文件")
                                }
                                if (member.totalSize == 0) {
                                    SpecialTonalBadge(text = "空分类")
                                }
                            }
                        }
                    }
                }

                // Direct open action button
                IconButton(
                    onClick = onOpenTarget,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NorthEast,
                        contentDescription = "打开 ${member.title}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            // Inline branch error + retry
            if (!row.errorMessage.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = (16 + visualDepth * 12).dp, end = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = row.errorMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onRetryNode) {
                        Text("重试")
                    }
                }
            }

            // Inline branch "load more children" control
            if (row.hasMoreChildren) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = (16 + visualDepth * 12).dp, end = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (row.isLoadingMoreChildren) {
                        LoadingIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "正在加载「${member.displayName}」更多子项…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        TextButton(onClick = onLoadMoreChildren) {
                            Text("加载「${member.displayName}」更多子项")
                        }
                    }
                }
            }
        }
    }
}
