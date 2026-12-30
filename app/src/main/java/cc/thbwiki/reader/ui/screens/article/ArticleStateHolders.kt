package cc.thbwiki.reader.ui.screens.article

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.FlowPostItem
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.FlowTopicItem
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.repository.LoadedArticle
import cc.thbwiki.reader.ui.components.templates.DataTableSortState
import cc.thbwiki.reader.ui.navigation.InArticleNavigationAction
import cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter
import cc.thbwiki.reader.ui.viewmodel.ArticleUiState
import cc.thbwiki.reader.ui.viewmodel.ArticleViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * UI-element adapter for inline FlowThread comments and composer interactions inside an article.
 * Business state and coroutines live in [ArticleViewModel]; pure UI scroll & focus state stay here.
 */
@Stable
internal class ArticleCommentsState(
    private val viewModel: ArticleViewModel,
    private val uiStateProvider: () -> ArticleUiState,
    val popularCommentsListState: LazyListState,
    val latestCommentsListState: LazyListState,
    val commentInputFocusRequester: FocusRequester,
    private val onCommentsReloaded: () -> Unit
) {
    val popularComments: List<FlowThreadComment> get() = uiStateProvider().popularComments
    val latestComments: List<FlowThreadComment> get() = uiStateProvider().latestComments
    val commentsLoaded: Boolean get() = uiStateProvider().commentsLoaded
    val isLoadingComments: Boolean get() = uiStateProvider().isLoadingComments

    var commentDraft: String
        get() = uiStateProvider().commentDraft
        set(value) = viewModel.updateCommentDraft(value)

    var replyTargetComment: FlowThreadComment?
        get() = uiStateProvider().replyTargetComment
        set(value) = viewModel.setReplyTargetComment(value)

    val isSubmittingComment: Boolean get() = uiStateProvider().isSubmittingComment

    var commentSubmitError: String?
        get() = uiStateProvider().commentSubmitError
        set(value) = viewModel.setCommentSubmitError(value)

    var showCommentLoginSheet: Boolean
        get() = uiStateProvider().showCommentLoginSheet
        set(value) = viewModel.setShowCommentLoginSheet(value)

    var reopenCommentsSheetAfterLogin: Boolean
        get() = uiStateProvider().reopenCommentsSheetAfterLogin
        set(value) = viewModel.setReopenCommentsSheetAfterLogin(value)

    var pendingReplyAfterLogin: FlowThreadComment?
        get() = uiStateProvider().pendingReplyAfterLogin
        set(value) = viewModel.setPendingReplyAfterLogin(value)

    var pendingFlowNewTopicAfterLogin: Boolean
        get() = uiStateProvider().pendingFlowNewTopicAfterLogin
        set(value) = viewModel.setPendingFlowNewTopicAfterLogin(value)

    var openedProfileFromComments: Boolean
        get() = uiStateProvider().openedProfileFromComments
        set(value) = viewModel.setOpenedProfileFromComments(value)

    var showCommentsSheet: Boolean
        get() = uiStateProvider().showCommentsSheet
        set(value) = viewModel.setShowCommentsSheet(value)

    var commentTabIndex: Int
        get() = uiStateProvider().commentTabIndex
        set(value) = viewModel.setCommentTabIndex(value)

    val expandedCommentThreadIds: List<String> get() = uiStateProvider().expandedCommentThreadIds

    fun reloadComments(pageId: Int, forceRefresh: Boolean = true) {
        viewModel.reloadComments(pageId, forceRefresh = forceRefresh, onReloaded = onCommentsReloaded)
    }

    fun requestCommentLogin(pendingReply: FlowThreadComment? = null) {
        viewModel.requestCommentLogin(pendingReply)
    }

    fun handleReplyCommentClick(target: FlowThreadComment) {
        viewModel.handleReplyCommentClick(target)
    }

    fun submitFlowThreadComment() {
        viewModel.submitFlowThreadComment(onCommentsReloaded = onCommentsReloaded)
    }

    fun toggleThreadExpand(threadId: String) {
        viewModel.toggleThreadExpand(threadId)
    }
}

@Composable
internal fun rememberArticleCommentsState(
    title: String,
    viewModel: ArticleViewModel,
    uiState: ArticleUiState,
    initialPopularScrollIndex: Int,
    initialPopularScrollOffset: Int,
    initialLatestScrollIndex: Int,
    initialLatestScrollOffset: Int,
    onCommentsReloaded: () -> Unit
): ArticleCommentsState {
    val commentInputFocusRequester = remember(title) { FocusRequester() }
    val popularCommentsListState = rememberSaveable(
        title,
        "comments_sheet_popular",
        saver = LazyListState.Saver
    ) {
        LazyListState(
            firstVisibleItemIndex = initialPopularScrollIndex,
            firstVisibleItemScrollOffset = initialPopularScrollOffset
        )
    }
    val latestCommentsListState = rememberSaveable(
        title,
        "comments_sheet_latest",
        saver = LazyListState.Saver
    ) {
        LazyListState(
            firstVisibleItemIndex = initialLatestScrollIndex,
            firstVisibleItemScrollOffset = initialLatestScrollOffset
        )
    }

    val currentUiState by rememberUpdatedState(uiState)
    val currentOnCommentsReloaded by rememberUpdatedState(onCommentsReloaded)

    return remember(
        viewModel,
        popularCommentsListState,
        latestCommentsListState,
        commentInputFocusRequester
    ) {
        ArticleCommentsState(
            viewModel = viewModel,
            uiStateProvider = { currentUiState },
            popularCommentsListState = popularCommentsListState,
            latestCommentsListState = latestCommentsListState,
            commentInputFocusRequester = commentInputFocusRequester,
            onCommentsReloaded = { currentOnCommentsReloaded() }
        )
    }
}

/**
 * UI-element adapter for StructuredDiscussions (`Extension:Flow`) streaming pagination & composer sheets.
 */
@Stable
internal class ArticleFlowDiscussionState(
    private val viewModel: ArticleViewModel,
    private val uiStateProvider: () -> ArticleUiState,
    private val boardPageProvider: () -> String
) {
    var flowComposerOpen: Boolean
        get() = uiStateProvider().flowComposerOpen
        set(value) = viewModel.setFlowComposerOpen(value)

    val flowComposerIsNewTopic: Boolean get() = uiStateProvider().flowComposerIsNewTopic
    val flowReplyTopic: FlowTopicItem? get() = uiStateProvider().flowReplyTopic
    val flowReplyPost: FlowPostItem? get() = uiStateProvider().flowReplyPost

    var flowTopicTitleDraft: String
        get() = uiStateProvider().flowTopicTitleDraft
        set(value) = viewModel.updateFlowTopicTitleDraft(value)

    var flowBodyDraft: String
        get() = uiStateProvider().flowBodyDraft
        set(value) = viewModel.updateFlowBodyDraft(value)

    val isSubmittingFlow: Boolean get() = uiStateProvider().isSubmittingFlow
    val flowSubmitError: String? get() = uiStateProvider().flowSubmitError

    val flowExtraTopics: List<FlowTopicItem> get() = uiStateProvider().flowExtraTopics
    val flowHasMoreTopics: Boolean get() = uiStateProvider().flowHasMoreTopics
    val flowIsLoadingMore: Boolean get() = uiStateProvider().flowIsLoadingMore
    val flowLoadMoreError: String? get() = uiStateProvider().flowLoadMoreError

    fun loadMoreFlowTopics() {
        viewModel.loadMoreFlowTopics(boardPageProvider())
    }

    fun openFlowReplyComposer(topic: FlowTopicItem, post: FlowPostItem?) {
        viewModel.openFlowReplyComposer(topic, post)
    }

    fun openFlowNewTopicComposer() {
        viewModel.openFlowNewTopicComposer()
    }

    fun openNewTopicComposerDirectly() {
        viewModel.openNewTopicComposerDirectly()
    }

    fun submitFlowComposer() {
        viewModel.submitFlowComposer(boardPageProvider())
    }
}

@Composable
internal fun rememberArticleFlowDiscussionState(
    viewModel: ArticleViewModel,
    uiState: ArticleUiState,
    boardPageProvider: () -> String
): ArticleFlowDiscussionState {
    val currentUiState by rememberUpdatedState(uiState)
    val currentBoardPageProvider by rememberUpdatedState(boardPageProvider)

    return remember(viewModel) {
        ArticleFlowDiscussionState(
            viewModel = viewModel,
            uiStateProvider = { currentUiState },
            boardPageProvider = { currentBoardPageProvider() }
        )
    }
}

/**
 * State holder for in-article reading navigation: TOC tracking, in-page search indexing & hits,
 * same-page breadcrumb trail, wiki link routing, and pixel-exact TOC/anchor/search scrolling.
 */
@Stable
internal class ArticleReadingNavState(
    pendingScrollTargetState: MutableState<PendingScrollTarget?>,
    showSearchBarState: MutableState<Boolean>,
    searchQueryState: MutableState<String>,
    activeSearchHitIndexState: MutableIntState,
    searchEntriesState: MutableState<List<ArticleSearchEntry>>,
    pendingSearchScrollKeyState: MutableState<String?>,
    activeScrollJobState: MutableState<Job?>,
    isBreadcrumbDismissedState: MutableState<Boolean>,
    val samePageHops: SnapshotStateList<SamePageJumpNode>,
    val tocSections: List<WikiSection>,
    val editableNumericSections: List<WikiSection>,
    val isSandboxPage: Boolean,
    val leadFeedItems: List<LeadFeedItem>,
    val sectionFeedItems: List<SectionFeedItem>,
    private val onUpdateTableSort: (String, DataTableSortState) -> Unit,
    activeTocIndexState: State<Int?>,
    val searchHits: List<ArticleSearchEntry>,
    val safeSearchHitIdx: Int,
    val activeSearchHitKey: String?,
    val displayBreadcrumbs: List<BreadcrumbUiItem>,
    val showBreadcrumbBar: Boolean,
    private val listState: LazyListState,
    private val scope: CoroutineScope,
    private val cleanRequestTitleProvider: () -> String,
    private val resolvedTitleProvider: () -> String,
    private val parsedRequestRefProvider: () -> WikiTargetRef,
    private val onExpandCollapsedSection: (String) -> Unit,
    private val onOpenArticle: (String) -> Unit,
    private val onUpdateArticleInPlace: ((String) -> Unit)?,
    private val onOpenUserProfile: (username: String, userId: Int) -> Unit
) {
    var pendingScrollTarget by pendingScrollTargetState
    var showSearchBar by showSearchBarState
    var searchQuery by searchQueryState
    var activeSearchHitIndex by activeSearchHitIndexState
    var searchEntries by searchEntriesState
    var pendingSearchScrollKey by pendingSearchScrollKeyState
    var activeScrollJob by activeScrollJobState
    var isBreadcrumbDismissed by isBreadcrumbDismissedState
    val activeTocIndex by activeTocIndexState

    fun updateTableSort(tableKey: String, sortState: DataTableSortState) {
        onUpdateTableSort(tableKey, sortState)
    }

    fun clearSearchIndex() {
        searchEntries = emptyList()
    }

    fun toggleSearchBar() {
        showSearchBar = !showSearchBar
        if (!showSearchBar) {
            searchQuery = ""
            activeSearchHitIndex = 0
        }
    }

    fun clearSearchQuery() {
        searchQuery = ""
        activeSearchHitIndex = 0
    }

    fun closeSearchBar() {
        showSearchBar = false
        searchQuery = ""
        activeSearchHitIndex = 0
    }

    fun dismissBreadcrumbs() {
        isBreadcrumbDismissed = true
        samePageHops.clear()
    }

    fun navigateSearchHit(delta: Int) {
        if (searchHits.isEmpty()) return
        val next = (safeSearchHitIdx + delta + searchHits.size) % searchHits.size
        activeSearchHitIndex = next
        val hit = searchHits[next]
        if (hit.sectionIndex != null) {
            onExpandCollapsedSection(hit.sectionIndex)
        }
        pendingSearchScrollKey = hit.itemKey
    }

    fun recordSamePageJump(label: String, sectionIndex: String?, anchor: String?) {
        val cleanLabel = label.trim().removePrefix("#")
        if (cleanLabel.isBlank()) return
        isBreadcrumbDismissed = false
        val last = samePageHops.lastOrNull()
        if (last?.label != cleanLabel) {
            samePageHops.add(
                SamePageJumpNode(
                    label = cleanLabel,
                    sectionIndex = sectionIndex?.takeIf { it.isNotBlank() },
                    anchor = anchor?.takeIf { it.isNotBlank() },
                    returnScrollIndex = listState.firstVisibleItemIndex,
                    returnScrollOffset = listState.firstVisibleItemScrollOffset
                )
            )
        }
    }

    fun scrollToSection(sectionIndex: String, anchor: String = "", targetTitle: String = "", recordJump: Boolean = true) {
        if (recordJump) {
            recordSamePageJump(
                label = targetTitle.ifBlank { anchor },
                sectionIndex = sectionIndex,
                anchor = anchor.ifBlank { targetTitle }
            )
        }
        pendingScrollTarget = PendingScrollTarget(
            sectionIndex = sectionIndex,
            anchor = anchor.ifBlank { targetTitle },
            title = targetTitle
        )
    }

    fun scrollToAnchor(anchor: String, recordJump: Boolean = true) {
        val clean = anchor.trim().removePrefix("#")
        if (clean.isNotEmpty()) {
            if (recordJump) {
                val displayLabel = when {
                    clean.startsWith("cite_ref", ignoreCase = true) ||
                        clean.startsWith("cite ref", ignoreCase = true) -> "原文"
                    clean.startsWith("cite_note", ignoreCase = true) ||
                        clean.startsWith("cite note", ignoreCase = true) -> "注释"
                    else -> clean
                }
                recordSamePageJump(label = displayLabel, sectionIndex = null, anchor = clean)
            }
            pendingScrollTarget = PendingScrollTarget(anchor = clean, title = clean)
        }
    }

    fun restoreScrollPosition(index: Int, offset: Int) {
        pendingScrollTarget = null
        activeScrollJob?.cancel()
        activeScrollJob = scope.launch {
            withFrameNanos { }
            listState.animateScrollToItem(index.coerceAtLeast(0), offset.coerceAtLeast(0))
        }
    }

    fun handleWikiLinkClick(rawTarget: String) {
        when (
            val action = ThbWikiLinkRouter.resolveInArticleNavigation(
                currentCleanTitle = cleanRequestTitleProvider(),
                currentResolvedTitle = resolvedTitleProvider(),
                currentQueryParams = parsedRequestRefProvider().queryParams,
                rawTarget = rawTarget
            )
        ) {
            is InArticleNavigationAction.ScrollToAnchor -> scrollToAnchor(action.fragment)
            is InArticleNavigationAction.ReplaceInPlace -> {
                val targetStr = action.routeTarget
                val update = onUpdateArticleInPlace
                if (update != null) {
                    update(targetStr)
                } else {
                    onOpenArticle(targetStr)
                }
            }
            is InArticleNavigationAction.OpenUserProfile -> onOpenUserProfile(action.username, 0)
            is InArticleNavigationAction.OpenArticle -> onOpenArticle(action.routeTarget)
        }
    }
}

@Composable
internal fun rememberArticleReadingNavState(
    title: String,
    parsedRequestRef: WikiTargetRef,
    cleanRequestTitle: String,
    resolvedTitle: String,
    originLabel: String,
    breadcrumbs: List<String>,
    article: LoadedArticle?,
    isDslArticle: Boolean,
    isHistoricalSnapshot: Boolean,
    canOpenEditor: Boolean,
    collapsedSectionIndices: Set<String>,
    onExpandCollapsedSection: (String) -> Unit,
    listState: LazyListState,
    scope: CoroutineScope,
    onReturnToOrigin: () -> Unit,
    onBreadcrumbClick: (Int) -> Unit,
    onOpenArticle: (String) -> Unit,
    onUpdateArticleInPlace: ((String) -> Unit)?,
    onOpenUserProfile: (username: String, userId: Int) -> Unit
): ArticleReadingNavState {
    val density = LocalDensity.current

    val pendingScrollTargetState = remember(title) {
        mutableStateOf(
            parsedRequestRef.fragment?.let { frag ->
                PendingScrollTarget(anchor = frag, title = frag)
            }
        )
    }
    val showSearchBarState = remember(title) { mutableStateOf(false) }
    val searchQueryState = remember(title) { mutableStateOf("") }
    val activeSearchHitIndexState = remember(title) { mutableIntStateOf(0) }
    val searchEntriesState = remember(title) { mutableStateOf<List<ArticleSearchEntry>>(emptyList()) }
    val pendingSearchScrollKeyState = remember(title) { mutableStateOf<String?>(null) }
    val activeScrollJobState = remember { mutableStateOf<Job?>(null) }
    val samePageHops = remember(title) { mutableStateListOf<SamePageJumpNode>() }
    val isBreadcrumbDismissedState = rememberSaveable(title) { mutableStateOf(false) }

    val tocSections = remember(article) {
        val data = article ?: return@remember emptyList()
        data.sections.ifEmpty { data.parsedSections.map { it.section } }
    }
    val editableNumericSections = remember(tocSections) {
        tocSections.filter { it.index.toIntOrNull()?.let { n -> n > 0 } == true }
    }
    val isSandboxPage = remember(resolvedTitle) {
        isSandboxArticleTitle(resolvedTitle)
    }
    var tableSortStates by remember(title) {
        mutableStateOf<Map<String, DataTableSortState>>(emptyMap())
    }
    val leadFeedItems = remember(article, tableSortStates) {
        buildLeadFeedItems(article, tableSortStates)
    }
    val sectionFeedItems = remember(article, collapsedSectionIndices, tableSortStates) {
        buildSectionFeedItems(article, collapsedSectionIndices, tableSortStates)
    }
    val feedKeyToTocIndex = remember(tocSections, sectionFeedItems) {
        buildFeedKeyToTocIndex(tocSections, sectionFeedItems)
    }

    val readingLineOffsetPx = with(density) { 96.dp.roundToPx() }
    val activeTocIndexState = remember(feedKeyToTocIndex, readingLineOffsetPx) {
        derivedStateOf {
            if (feedKeyToTocIndex.isEmpty()) return@derivedStateOf null
            val visible = listState.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) return@derivedStateOf null
            var lastCrossedTocIdx: Int? = null
            var firstVisibleTocIdx: Int? = null
            for (info in visible) {
                val keyStr = info.key as? String ?: continue
                val tocIdx = feedKeyToTocIndex[keyStr] ?: continue
                if (firstVisibleTocIdx == null) firstVisibleTocIdx = tocIdx
                if (info.offset <= readingLineOffsetPx) {
                    lastCrossedTocIdx = tocIdx
                }
            }
            if (lastCrossedTocIdx != null) {
                lastCrossedTocIdx
            } else {
                // If user hasn't scrolled past any section yet (still in hero/lead), return null
                val firstVisibleKey = visible.firstOrNull()?.key as? String
                if (firstVisibleKey != null && firstVisibleKey in feedKeyToTocIndex) firstVisibleTocIdx else null
            }
        }
    }

    // Build in-page search index off the main thread only when the user opens in-page search
    var indexedSearchSortStates by remember(title, article) {
        mutableStateOf<Map<String, DataTableSortState>?>(null)
    }
    LaunchedEffect(showSearchBarState.value, article, tableSortStates) {
        val data = article
        if (!showSearchBarState.value || data == null || isDslArticle) return@LaunchedEffect
        if (searchEntriesState.value.isNotEmpty() && indexedSearchSortStates == tableSortStates) {
            return@LaunchedEffect
        }
        val snapshotSort = tableSortStates
        searchEntriesState.value = withContext(Dispatchers.Default) {
            buildArticleSearchEntries(data, snapshotSort)
        }
        indexedSearchSortStates = snapshotSort
    }

    val trimmedSearchQuery = searchQueryState.value.trim()
    val searchHits = remember(trimmedSearchQuery, searchEntriesState.value) {
        if (trimmedSearchQuery.isEmpty()) emptyList()
        else {
            val needle = trimmedSearchQuery.lowercase()
            searchEntriesState.value.filter { it.lowercaseText.contains(needle) }
        }
    }
    val safeSearchHitIdx = if (searchHits.isEmpty()) 0 else activeSearchHitIndexState.intValue.coerceIn(0, searchHits.lastIndex)
    val activeSearchHitKey = if (showSearchBarState.value && searchHits.isNotEmpty()) {
        searchHits[safeSearchHitIdx].itemKey
    } else null

    val currentExpandSection by rememberUpdatedState(onExpandCollapsedSection)
    LaunchedEffect(trimmedSearchQuery, searchHits.size) {
        activeSearchHitIndexState.intValue = 0
        if (showSearchBarState.value && searchHits.isNotEmpty()) {
            val hit = searchHits.first()
            if (hit.sectionIndex != null) {
                currentExpandSection(hit.sectionIndex)
            }
            pendingSearchScrollKeyState.value = hit.itemKey
        }
    }

    val isSandboxBannerVisible = isSandboxPage && canOpenEditor && !isHistoricalSnapshot

    // Deterministic, pixel-exact TOC & #anchor scroll engine across the full-page LazyColumn feed
    LaunchedEffect(pendingScrollTargetState.value, leadFeedItems, sectionFeedItems, article) {
        val target = pendingScrollTargetState.value ?: return@LaunchedEffect
        val data = article ?: return@LaunchedEffect
        val topBarClearancePx = with(density) { -84.dp.roundToPx() }
        when (
            val resolution = resolvePendingScrollTarget(
                target = target,
                data = data,
                sectionFeedItems = sectionFeedItems,
                collapsedSectionIndices = collapsedSectionIndices,
                isSandboxBannerVisible = isSandboxBannerVisible,
                leadFeedItems = leadFeedItems
            )
        ) {
            is PendingScrollResolution.ExpandSection -> {
                currentExpandSection(resolution.sectionIndex)
            }
            is PendingScrollResolution.ScrollTo -> {
                pendingScrollTargetState.value = null
                activeScrollJobState.value?.cancel()
                activeScrollJobState.value = scope.launch {
                    withFrameNanos { }
                    listState.animateScrollToItem(resolution.targetIndex.coerceAtLeast(0), topBarClearancePx)
                }
            }
            PendingScrollResolution.Clear -> {
                pendingScrollTargetState.value = null
            }
        }
    }

    // Scroll to active in-page search hit (after any auto-expansion of collapsed sections)
    LaunchedEffect(pendingSearchScrollKeyState.value, leadFeedItems, sectionFeedItems, article) {
        val targetKey = pendingSearchScrollKeyState.value ?: return@LaunchedEffect
        val data = article ?: return@LaunchedEffect
        val topBarClearancePx = with(density) { -112.dp.roundToPx() }
        val targetIndex = resolveSearchScrollIndex(
            targetKey = targetKey,
            data = data,
            sectionFeedItems = sectionFeedItems,
            isSandboxBannerVisible = isSandboxBannerVisible,
            leadFeedItems = leadFeedItems
        )
        if (targetIndex >= 0) {
            pendingSearchScrollKeyState.value = null
            activeScrollJobState.value?.cancel()
            activeScrollJobState.value = scope.launch {
                withFrameNanos { }
                listState.animateScrollToItem(targetIndex, topBarClearancePx)
            }
        }
    }

    val effectiveArticleTrail = remember(breadcrumbs, title, article?.summary?.displayTitle) {
        if (breadcrumbs.isNotEmpty()) {
            breadcrumbs
        } else {
            listOf(article?.summary?.displayTitle ?: WikiTargetRef.parse(title).pageTitle.ifBlank { title })
        }
    }

    fun restorePosition(index: Int, offset: Int) {
        pendingScrollTargetState.value = null
        activeScrollJobState.value?.cancel()
        activeScrollJobState.value = scope.launch {
            withFrameNanos { }
            listState.animateScrollToItem(index.coerceAtLeast(0), offset.coerceAtLeast(0))
        }
    }

    val displayBreadcrumbs = buildList {
        add(
            BreadcrumbUiItem(
                label = originLabel.ifBlank { "返回" },
                isCurrent = false,
                onClick = {
                    samePageHops.clear()
                    onReturnToOrigin()
                }
            )
        )
        effectiveArticleTrail.forEachIndexed { idx, articleLabel ->
            val isLastArticle = idx == effectiveArticleTrail.lastIndex
            val isCurrent = isLastArticle && samePageHops.isEmpty()
            add(
                BreadcrumbUiItem(
                    label = articleLabel,
                    isCurrent = isCurrent,
                    onClick = {
                        if (isLastArticle) {
                            val firstHop = samePageHops.firstOrNull()
                            samePageHops.clear()
                            if (firstHop != null) {
                                restorePosition(firstHop.returnScrollIndex, firstHop.returnScrollOffset)
                            }
                        } else {
                            samePageHops.clear()
                            onBreadcrumbClick(idx)
                        }
                    }
                )
            )
        }
        samePageHops.forEachIndexed { hopIdx, hop ->
            val isCurrent = hopIdx == samePageHops.lastIndex
            add(
                BreadcrumbUiItem(
                    label = "#${hop.label}",
                    isCurrent = isCurrent,
                    isSamePage = true,
                    onClick = {
                        if (!isCurrent) {
                            val nextHop = samePageHops.getOrNull(hopIdx + 1)
                            while (samePageHops.size > hopIdx + 1) {
                                samePageHops.removeAt(samePageHops.lastIndex)
                            }
                            if (nextHop != null) {
                                restorePosition(nextHop.returnScrollIndex, nextHop.returnScrollOffset)
                            } else if (!hop.sectionIndex.isNullOrBlank()) {
                                pendingScrollTargetState.value = PendingScrollTarget(
                                    sectionIndex = hop.sectionIndex,
                                    anchor = hop.anchor.orEmpty().ifBlank { hop.label },
                                    title = hop.label
                                )
                            } else if (!hop.anchor.isNullOrBlank()) {
                                val clean = hop.anchor.trim()
                                if (clean.isNotEmpty()) {
                                    pendingScrollTargetState.value = PendingScrollTarget(anchor = clean, title = clean)
                                }
                            }
                        }
                    }
                )
            )
        }
    }
    val showBreadcrumbBar = !isBreadcrumbDismissedState.value && displayBreadcrumbs.size >= 2

    val currentCleanTitle by rememberUpdatedState(cleanRequestTitle)
    val currentResolvedTitle by rememberUpdatedState(resolvedTitle)
    val currentParsedRef by rememberUpdatedState(parsedRequestRef)
    val currentOpenArticle by rememberUpdatedState(onOpenArticle)
    val currentUpdateInPlace by rememberUpdatedState(onUpdateArticleInPlace)
    val currentOpenUserProfile by rememberUpdatedState(onOpenUserProfile)

    return ArticleReadingNavState(
        pendingScrollTargetState = pendingScrollTargetState,
        showSearchBarState = showSearchBarState,
        searchQueryState = searchQueryState,
        activeSearchHitIndexState = activeSearchHitIndexState,
        searchEntriesState = searchEntriesState,
        pendingSearchScrollKeyState = pendingSearchScrollKeyState,
        activeScrollJobState = activeScrollJobState,
        isBreadcrumbDismissedState = isBreadcrumbDismissedState,
        samePageHops = samePageHops,
        tocSections = tocSections,
        editableNumericSections = editableNumericSections,
        isSandboxPage = isSandboxPage,
        leadFeedItems = leadFeedItems,
        sectionFeedItems = sectionFeedItems,
        onUpdateTableSort = { tableKey, nextSort ->
            tableSortStates = if (nextSort.isSorted) {
                tableSortStates + (tableKey to nextSort)
            } else {
                tableSortStates - tableKey
            }
        },
        activeTocIndexState = activeTocIndexState,
        searchHits = searchHits,
        safeSearchHitIdx = safeSearchHitIdx,
        activeSearchHitKey = activeSearchHitKey,
        displayBreadcrumbs = displayBreadcrumbs,
        showBreadcrumbBar = showBreadcrumbBar,
        listState = listState,
        scope = scope,
        cleanRequestTitleProvider = { currentCleanTitle },
        resolvedTitleProvider = { currentResolvedTitle },
        parsedRequestRefProvider = { currentParsedRef },
        onExpandCollapsedSection = { secIdx -> currentExpandSection(secIdx) },
        onOpenArticle = { target -> currentOpenArticle(target) },
        onUpdateArticleInPlace = currentUpdateInPlace,
        onOpenUserProfile = { u, id -> currentOpenUserProfile(u, id) }
    )
}
