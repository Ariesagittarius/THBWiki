package cc.thbwiki.reader.ui.screens.article

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import cc.thbwiki.reader.data.model.ContentOrigin
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.editor.CreatePagePreflightResult
import cc.thbwiki.reader.data.editor.CreatePageSkeleton
import cc.thbwiki.reader.data.editor.HotCatEngine
import cc.thbwiki.reader.data.model.CategoryMembersPage
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.RevisionDiffTarget
import cc.thbwiki.reader.data.model.WikiNamespaceMapper
import cc.thbwiki.reader.data.model.WikiTalkPair
import cc.thbwiki.reader.data.repository.LoadedArticle
import cc.thbwiki.reader.ui.components.ArticleHeroHeader
import cc.thbwiki.reader.ui.components.DialogueReaderContent
import cc.thbwiki.reader.ui.components.ExpressiveCategoryChip
import cc.thbwiki.reader.ui.components.LyricsReaderContent
import cc.thbwiki.reader.ui.components.OmakeReaderContent
import cc.thbwiki.reader.ui.components.TouhouStarSectionHeader
import cc.thbwiki.reader.ui.components.WikiBlockView
import cc.thbwiki.reader.ui.components.editor.MissingPageActionCard
import cc.thbwiki.reader.ui.components.templates.DataTableEditorialBlock
import cc.thbwiki.reader.ui.components.templates.DataTableSortState
import cc.thbwiki.reader.ui.theme.ThbAdaptiveMetrics
import coil.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ArticleMainFeedContent(
    title: String,
    data: LoadedArticle,
    listState: LazyListState,
    toolbarHazeState: HazeState,
    adaptive: ThbAdaptiveMetrics,
    isFavorite: Boolean,
    extractedHeroSeed: Color?,
    shouldAnimateEntrance: Boolean,
    isCurrentArticleWatched: Boolean,
    isWatchUpdating: Boolean,
    isHistoricalSnapshot: Boolean,
    isSandboxPage: Boolean,
    hasEditableSections: Boolean,
    canOpenEditor: Boolean,
    isLoggedIn: Boolean,
    talkPair: WikiTalkPair?,
    isSiteDiscussionBoard: Boolean,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    activeSearchHitKey: String?,
    leadFeedItems: List<LeadFeedItem>,
    sectionFeedItems: List<SectionFeedItem>,
    tableScrollStates: MutableMap<String, ScrollState>,
    onTableSortChange: (String, DataTableSortState) -> Unit,
    flowState: ArticleFlowDiscussionState,
    categoryMembers: CategoryMembersPage?,
    isLoadingMoreCategory: Boolean,
    showHiddenCategories: Boolean,
    onOpenArticle: (String) -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleWatch: (() -> Unit)?,
    onShareClick: () -> Unit,
    onEditClick: (() -> Unit)?,
    onPropertiesClick: (() -> Unit)?,
    onWhatLinksHereClick: (() -> Unit)?,
    onPageInfoClick: (() -> Unit)? = null,
    onRecentChangesLinkedClick: (() -> Unit)? = null,
    onCiteThisPageClick: (() -> Unit)? = null,
    onInspectAsTemplateClick: (() -> Unit)? = null,
    onSwitchTalkPeer: (String) -> Unit,
    onHistoryClick: (() -> Unit)?,
    isSavedOffline: Boolean = false,
    isOfflineSaving: Boolean = false,
    onOfflineClick: (() -> Unit)? = null,
    onRemoveOfflineClick: (() -> Unit)? = null,
    onRefreshFromOffline: (() -> Unit)? = null,
    onDownloadFile: (url: String, displayName: String) -> Unit,
    onImageClick: (GalleryImage) -> Unit,
    onReturnToLatestVersion: () -> Unit,
    onInspectRevisionDiff: (RevisionDiffTarget) -> Unit,
    onOpenHistorySheet: () -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onRequestOpenEditor: (section: String?, sectionTitle: String?) -> Unit,
    onOpenEditScopeSheet: () -> Unit,
    onRedrawRandom: () -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onToggleHeimu: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onToggleSectionCollapse: (String) -> Unit,
    onReturnToSubjectFromEmptyTalk: (String) -> Unit,
    onLoadMoreCategoryMembers: (token: String) -> Unit,
    missingPagePreflight: CreatePagePreflightResult? = null,
    isLoadingMissingPreflight: Boolean = false,
    missingPreflightError: String? = null,
    onCreateMissingPage: (CreatePageSkeleton) -> Unit = {},
    onRequestLoginForMissingPage: () -> Unit = {},
    onRefreshMissingPage: () -> Unit = {},
    onRetryMissingPreflight: () -> Unit = {},
    onBackFromMissingPage: () -> Unit = {},
    onOpenHotCat: (() -> Unit)? = null
) {
    val density = LocalDensity.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val sideReadingPad = if (
            adaptive.isMediumOrWider &&
            adaptive.articleMaxReadingWidth != Dp.Unspecified
        ) {
            ((maxWidth - adaptive.articleMaxReadingWidth) / 2).coerceAtLeast(0.dp)
        } else {
            0.dp
        }
        val articleCacheWindow = remember {
            LazyLayoutCacheWindow(aheadFraction = 0.65f, behindFraction = 0.35f)
        }
        LazyColumn(
            state = listState,
            cacheWindow = articleCacheWindow,
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = toolbarHazeState),
            contentPadding = PaddingValues(
                start = sideReadingPad,
                end = sideReadingPad,
                top = 0.dp,
                bottom = 116.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Seamless Edge-to-Edge MD3E Expressive Editorial Hero Header
            item(key = "hero_header") {
                val heroParallaxPx = with(density) { 260.dp.toPx() }
                ArticleHeroHeader(
                    data = data,
                    isFavorite = isFavorite,
                    heroSeedColor = extractedHeroSeed,
                    animateEntrance = shouldAnimateEntrance,
                    scrollProgressProvider = {
                        if (listState.firstVisibleItemIndex > 0) {
                            1f
                        } else {
                            (listState.firstVisibleItemScrollOffset / heroParallaxPx).coerceIn(0f, 1f)
                        }
                    },
                    onParentClick = onOpenArticle,
                    onToggleFavorite = onToggleFavorite,
                    isWatched = isCurrentArticleWatched,
                    isWatchUpdating = isWatchUpdating,
                    onToggleWatch = onToggleWatch,
                    onShareClick = onShareClick,
                    onEditClick = onEditClick,
                    onPropertiesClick = onPropertiesClick,
                    onWhatLinksHereClick = onWhatLinksHereClick,
                    onPageInfoClick = onPageInfoClick,
                    onRecentChangesLinkedClick = onRecentChangesLinkedClick,
                    onCiteThisPageClick = onCiteThisPageClick,
                    onInspectAsTemplateClick = onInspectAsTemplateClick,
                    talkPair = talkPair,
                    isSiteDiscussionBoard = isSiteDiscussionBoard,
                    isHistoricalSnapshot = isHistoricalSnapshot,
                    onSwitchTalkPeer = onSwitchTalkPeer,
                    onHistoryClick = onHistoryClick,
                    isSavedOffline = isSavedOffline,
                    isOfflineSaving = isOfflineSaving,
                    onOfflineClick = onOfflineClick,
                    onRemoveOfflineClick = onRemoveOfflineClick,
                    onDownloadFile = onDownloadFile,
                    onImageClick = onImageClick
                )
            }

            if (data.isOfflineSnapshot) {
                item(key = "offline_snapshot_banner_${data.summary.title}") {
                    ArticleOfflineSnapshotBanner(
                        savedAtMs = data.offlineSavedAtMs,
                        onRefreshOnline = { onRefreshFromOffline?.invoke() },
                        isStale = data.contentOrigin == ContentOrigin.OFFLINE_STALE,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            }

            // 1.15 Restrained MD3E Historical Revision Snapshot Banner (when previewing `oldid`)
            data.revisionSnapshot?.let { snapshot ->
                item(key = "revision_snapshot_banner_${snapshot.revId}") {
                    ArticleRevisionSnapshotBanner(
                        snapshot = snapshot,
                        onReturnToLatest = onReturnToLatestVersion,
                        onInspectDiff = { onInspectRevisionDiff(snapshot.toDiffTarget()) },
                        onOpenHistory = onOpenHistorySheet,
                        onOpenUserProfile = onOpenUserProfile,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            }

            // 1.25 Prominent MD3E Sandbox Editing Guide Banner on 沙盒 pages
            if (isSandboxPage && canOpenEditor && !isHistoricalSnapshot && !data.isMissingPage) {
                item(key = "sandbox_edit_guide_${data.summary.title}") {
                    ArticleSandboxEditGuideBanner(
                        hasEditableSections = hasEditableSections,
                        onEditFullPage = { onRequestOpenEditor(null, null) },
                        onChooseSection = onOpenEditScopeSheet,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            }

            // 1.5 Generic MD3E Random-Draw Banner (e.g. 特殊:分类内随机/幻存神签角色页)
            if (data.randomSourceCategory != null) {
                item(key = "random_draw_banner_${data.summary.title}") {
                    ArticleRandomDrawBanner(
                        categoryName = data.randomSourceCategory,
                        onRedraw = onRedrawRandom,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            }

            // 2. SMW Structured Properties — Google Arts & Culture Icon + Key-Value Rows
            if (data.smwProperties.isNotEmpty()) {
                item(key = "smw_strip") {
                    ArticleEntranceReveal(
                        key = "smw_$title",
                        animate = shouldAnimateEntrance,
                        delayMs = 75,
                        slidePx = 22f
                    ) {
                        ArticleFactInfoList(
                            properties = data.smwProperties,
                            onExternalLinkClick = onExternalLinkClick,
                            onWikiLinkClick = onWikiLinkClick,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // 3. Content Body (Empty Talk state, DSL reader when DSL markers exist, or full HTML AST)
            // (TOC lives in the bottom HorizontalFloatingToolbar sheet, keeping the body clean)
            when {
                data.isMissingPage -> {
                    item(key = "missing_page_action_${data.summary.title}") {
                        MissingPageActionCard(
                            targetTitle = data.summary.title,
                            namespaceId = data.summary.namespace,
                            namespaceLabel = WikiNamespaceMapper.labelForId(data.summary.namespace),
                            preflight = missingPagePreflight,
                            isLoadingPreflight = isLoadingMissingPreflight,
                            preflightError = missingPreflightError,
                            canOpenEditor = canOpenEditor,
                            onCreateWithSkeleton = onCreateMissingPage,
                            onRequestLogin = onRequestLoginForMissingPage,
                            onRefreshPage = onRefreshMissingPage,
                            onRetryPreflight = onRetryMissingPreflight,
                            onBack = onBackFromMissingPage,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                        )
                    }
                }

                data.isEmptyTalkPage -> {
                    item(key = "empty_talk_page_${data.summary.title}") {
                        EmptyTalkPageCard(
                            talkTitle = data.summary.title,
                            talkPair = talkPair,
                            isFlowDefault = data.isFlowDefaultTalkNamespace,
                            isLoggedIn = isLoggedIn,
                            canCreateWikitext = canOpenEditor,
                            onStartFlowTopic = { flowState.openFlowNewTopicComposer() },
                            onCreateWikitextTalk = { onRequestOpenEditor(null, null) },
                            onReturnToSubject = {
                                val subject = talkPair?.subjectTitle ?: return@EmptyTalkPageCard
                                onReturnToSubjectFromEmptyTalk(subject)
                            },
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                        )
                    }
                }

                data.dialogueDoc != null -> {
                    item(key = "dsl_dialogue") {
                        Box(modifier = Modifier.padding(horizontal = 18.dp)) {
                            DialogueReaderContent(doc = data.dialogueDoc, fontScale = fontScale)
                        }
                    }
                }

                data.lyricsDoc != null -> {
                    item(key = "dsl_lyrics") {
                        Box(modifier = Modifier.padding(horizontal = 18.dp)) {
                            LyricsReaderContent(doc = data.lyricsDoc, fontScale = fontScale)
                        }
                    }
                }

                data.omakeDoc != null -> {
                    item(key = "dsl_omake") {
                        Box(modifier = Modifier.padding(horizontal = 18.dp)) {
                            OmakeReaderContent(doc = data.omakeDoc, fontScale = fontScale)
                        }
                    }
                }

                else -> {
                    // Section 0 lead blocks (flattened with chunk-virtualized DataTables for 5,000+ row lists)
                    items(
                        items = leadFeedItems,
                        key = { it.key },
                        contentType = { it.contentType }
                    ) { feedItem ->
                        val isSearchHighlight = activeSearchHitKey == feedItem.key
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 18.dp)
                                .then(
                                    if (isSearchHighlight) {
                                        Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.28f))
                                            .border(
                                                1.dp,
                                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f),
                                                RoundedCornerShape(14.dp)
                                            )
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                    } else {
                                        Modifier
                                    }
                                )
                        ) {
                            when (feedItem) {
                                is LeadFeedItem.Block -> {
                                    WikiBlockView(
                                        block = feedItem.block,
                                        fontScale = fontScale,
                                        revealedHeimuIds = revealedHeimuIds,
                                        onToggleHeimu = onToggleHeimu,
                                        onWikiLinkClick = onWikiLinkClick,
                                        onRedLinkClick = onRedLinkClick,
                                        onExternalLinkClick = onExternalLinkClick,
                                        onFootnoteClick = onFootnoteClick,
                                        onImageClick = onImageClick,
                                        onUserProfileClick = onOpenUserProfile,
                                        onFlowReplyClick = flowState::openFlowReplyComposer,
                                        onFlowNewTopicClick = flowState::openFlowNewTopicComposer,
                                        flowExtraTopics = flowState.flowExtraTopics,
                                        flowHasMoreTopics = flowState.flowHasMoreTopics,
                                        flowIsLoadingMore = flowState.flowIsLoadingMore,
                                        flowLoadMoreError = flowState.flowLoadMoreError,
                                        onFlowLoadMoreClick = flowState::loadMoreFlowTopics
                                    )
                                }

                                is LeadFeedItem.TableChunk -> {
                                    val sharedScroll = remember(feedItem.tableKey) {
                                        tableScrollStates.getOrPut(feedItem.tableKey) {
                                            ScrollState(0)
                                        }
                                    }
                                    DataTableEditorialBlock(
                                        table = feedItem.chunkTable,
                                        fontScale = fontScale,
                                        revealedHeimuIds = revealedHeimuIds,
                                        onToggleHeimu = onToggleHeimu,
                                        onWikiLinkClick = onWikiLinkClick,
                                        onRedLinkClick = onRedLinkClick,
                                        onExternalLinkClick = onExternalLinkClick,
                                        onFootnoteClick = onFootnoteClick,
                                        onImageClick = onImageClick,
                                        precomputedColumnWidthsDp = feedItem.precomputedColumnWidthsDp,
                                        sharedScrollState = sharedScroll,
                                        externalSortState = feedItem.sortState,
                                        onExternalSortChange = { nextSort ->
                                            onTableSortChange(feedItem.tableKey, nextSort)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Continuous Full-Article Sections flattened to block-level LazyColumn items with contentType
                    items(
                        items = sectionFeedItems,
                        key = { it.key },
                        contentType = { it.contentType }
                    ) { feedItem ->
                        val isSearchHighlight = activeSearchHitKey == feedItem.key
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 18.dp)
                                .then(
                                    if (isSearchHighlight) {
                                        Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.28f))
                                            .border(
                                                1.dp,
                                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f),
                                                RoundedCornerShape(14.dp)
                                            )
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                    } else {
                                        Modifier
                                    }
                                )
                        ) {
                            when (feedItem) {
                                is SectionFeedItem.Header -> {
                                    if (feedItem.blockCount > 0) {
                                        val chevronAngle by animateFloatAsState(
                                            targetValue = if (feedItem.isCollapsed) -90f else 0f,
                                            animationSpec = tween(180),
                                            label = "sectionCollapseChevron"
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable {
                                                    onToggleSectionCollapse(feedItem.section.index)
                                                },
                                            verticalAlignment = Alignment.Bottom,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            TouhouStarSectionHeader(
                                                title = feedItem.section.title,
                                                titleSpans = feedItem.section.titleSpans,
                                                fontScale = fontScale,
                                                revealedHeimuIds = revealedHeimuIds,
                                                onToggleHeimu = onToggleHeimu,
                                                onWikiLinkClick = onWikiLinkClick,
                                                onRedLinkClick = onRedLinkClick,
                                                onExternalLinkClick = onExternalLinkClick,
                                                onFootnoteClick = onFootnoteClick,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (canOpenEditor && !isHistoricalSnapshot && feedItem.section.index.toIntOrNull()?.let { it > 0 } == true) {
                                                IconButton(
                                                    onClick = {
                                                        onRequestOpenEditor(
                                                            feedItem.section.index,
                                                            feedItem.section.title
                                                        )
                                                    },
                                                    modifier = Modifier
                                                        .padding(bottom = 2.dp)
                                                        .size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.EditNote,
                                                        contentDescription = "编辑「${feedItem.section.title}」章节",
                                                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.78f),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            if (feedItem.isCollapsed) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                    modifier = Modifier.padding(bottom = 8.dp)
                                                ) {
                                                    Text(
                                                        text = "已折叠",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            Icon(
                                                imageVector = Icons.Rounded.ExpandMore,
                                                contentDescription = if (feedItem.isCollapsed) "展开章节" else "折叠章节",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                                modifier = Modifier
                                                    .padding(bottom = 8.dp)
                                                    .size(20.dp)
                                                    .rotate(chevronAngle)
                                            )
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.Bottom,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            TouhouStarSectionHeader(
                                                title = feedItem.section.title,
                                                titleSpans = feedItem.section.titleSpans,
                                                fontScale = fontScale,
                                                revealedHeimuIds = revealedHeimuIds,
                                                onToggleHeimu = onToggleHeimu,
                                                onWikiLinkClick = onWikiLinkClick,
                                                onRedLinkClick = onRedLinkClick,
                                                onExternalLinkClick = onExternalLinkClick,
                                                onFootnoteClick = onFootnoteClick,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (canOpenEditor && !isHistoricalSnapshot && feedItem.section.index.toIntOrNull()?.let { it > 0 } == true) {
                                                IconButton(
                                                    onClick = {
                                                        onRequestOpenEditor(
                                                            feedItem.section.index,
                                                            feedItem.section.title
                                                        )
                                                    },
                                                    modifier = Modifier
                                                        .padding(bottom = 2.dp)
                                                        .size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.EditNote,
                                                        contentDescription = "编辑「${feedItem.section.title}」章节",
                                                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.78f),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                is SectionFeedItem.Block -> {
                                    WikiBlockView(
                                        block = feedItem.block,
                                        fontScale = fontScale,
                                        revealedHeimuIds = revealedHeimuIds,
                                        onToggleHeimu = onToggleHeimu,
                                        onWikiLinkClick = onWikiLinkClick,
                                        onRedLinkClick = onRedLinkClick,
                                        onExternalLinkClick = onExternalLinkClick,
                                        onFootnoteClick = onFootnoteClick,
                                        onImageClick = onImageClick,
                                        onUserProfileClick = onOpenUserProfile,
                                        onFlowReplyClick = flowState::openFlowReplyComposer,
                                        onFlowNewTopicClick = flowState::openFlowNewTopicComposer,
                                        flowExtraTopics = flowState.flowExtraTopics,
                                        flowHasMoreTopics = flowState.flowHasMoreTopics,
                                        flowIsLoadingMore = flowState.flowIsLoadingMore,
                                        flowLoadMoreError = flowState.flowLoadMoreError,
                                        onFlowLoadMoreClick = flowState::loadMoreFlowTopics
                                    )
                                }

                                is SectionFeedItem.TableChunk -> {
                                    val sharedScroll = remember(feedItem.tableKey) {
                                        tableScrollStates.getOrPut(feedItem.tableKey) {
                                            ScrollState(0)
                                        }
                                    }
                                    DataTableEditorialBlock(
                                        table = feedItem.chunkTable,
                                        fontScale = fontScale,
                                        revealedHeimuIds = revealedHeimuIds,
                                        onToggleHeimu = onToggleHeimu,
                                        onWikiLinkClick = onWikiLinkClick,
                                        onRedLinkClick = onRedLinkClick,
                                        onExternalLinkClick = onExternalLinkClick,
                                        onFootnoteClick = onFootnoteClick,
                                        onImageClick = onImageClick,
                                        precomputedColumnWidthsDp = feedItem.precomputedColumnWidthsDp,
                                        sharedScrollState = sharedScroll,
                                        externalSortState = feedItem.sortState,
                                        onExternalSortChange = { nextSort ->
                                            onTableSortChange(feedItem.tableKey, nextSort)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Category (NS 14) Subcategories, Pages & Media Gallery
            categoryMembers?.let { cm ->
                if (cm.subcategories.isNotEmpty() || cm.pages.isNotEmpty() || cm.files.isNotEmpty()) {
                    item(key = "category_members_section") {
                        CategoryMembersSection(
                            categoryName = data.summary.displayTitle.removePrefix("分类:").removePrefix("Category:"),
                            members = cm,
                            isLoadingMore = isLoadingMoreCategory,
                            onOpenArticle = onOpenArticle,
                            onLoadMore = {
                                val token = cm.nextContinue ?: return@CategoryMembersSection
                                onLoadMoreCategoryMembers(token)
                            },
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // 5. Expressive Larger Categories Strip (visible + optional hidden categories + HotCat quick edit)
            val visibleCategories = data.summary.categories
            val visibleHiddenCategories = if (showHiddenCategories) {
                data.summary.hiddenCategories
            } else {
                emptyList()
            }
            val openHotCat = onOpenHotCat
            val canShowHotCat = openHotCat != null &&
                !isHistoricalSnapshot &&
                !data.isMissingPage &&
                !data.isEmptyTalkPage &&
                HotCatEngine.isSupportedForPage(data.summary.title, data.summary.namespace)
            if (visibleCategories.isNotEmpty() || visibleHiddenCategories.isNotEmpty() || canShowHotCat) {
                item(key = "categories_footer") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                        )
                        if (visibleCategories.isNotEmpty() || canShowHotCat) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "分类",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                if (canShowHotCat && openHotCat != null) {
                                    Surface(
                                        onClick = openHotCat,
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (visibleCategories.isNotEmpty()) {
                                                    Icons.Rounded.Edit
                                                } else {
                                                    Icons.Rounded.Add
                                                },
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = if (visibleCategories.isNotEmpty()) "编辑" else "添加分类",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                    }
                                }
                            }
                            if (visibleCategories.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    verticalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    visibleCategories.take(16).forEachIndexed { idx, cat ->
                                        ExpressiveCategoryChip(
                                            label = cat,
                                            useSecondary = idx % 2 == 0,
                                            onClick = { onOpenArticle("分类:$cat") }
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = "当前页面暂无可见分类",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (visibleHiddenCategories.isNotEmpty()) {
                            Text(
                                text = "隐藏分类",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                visibleHiddenCategories.take(16).forEach { cat ->
                                    Surface(
                                        onClick = { onOpenArticle("分类:$cat") },
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ) {
                                        Text(
                                            text = cat,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryMembersSection(
    categoryName: String,
    members: CategoryMembersPage,
    isLoadingMore: Boolean,
    onOpenArticle: (String) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        if (members.subcategories.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "子分类（${members.subcategories.size}）",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    members.subcategories.forEach { sub ->
                        ExpressiveCategoryChip(
                            label = sub.removePrefix("分类:").removePrefix("Category:"),
                            useSecondary = false,
                            onClick = { onOpenArticle(sub) }
                        )
                    }
                }
            }
        }

        if (members.pages.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "分类「$categoryName」中的页面（${members.pages.size}${if (members.nextContinue != null) "+" else ""}）",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    members.pages.forEachIndexed { idx, pageTitle ->
                        ExpressiveCategoryChip(
                            label = pageTitle,
                            useSecondary = idx % 2 == 0,
                            onClick = { onOpenArticle(pageTitle) }
                        )
                    }
                }
            }
        }

        if (members.files.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "分类「$categoryName」中的媒体文件（${members.files.size}）",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.secondary
                )
                members.files.chunked(3).forEach { rowFiles ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowFiles.forEach { file ->
                            val cleanName = file.title.removePrefix("文件:").removePrefix("File:")
                            Surface(
                                onClick = { onOpenArticle(file.title) },
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column {
                                    if (!file.thumbnailUrl.isNullOrBlank() && !isAudioFilePath(file.title)) {
                                        AsyncImage(
                                            model = file.thumbnailUrl,
                                            contentDescription = cleanName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(92.dp)
                                                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(92.dp)
                                                .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Download,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(28.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = cleanName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                        repeat(3 - rowFiles.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        if (members.nextContinue != null) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    onClick = { if (!isLoadingMore) onLoadMore() },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = if (isLoadingMore) "少女祈祷中…" else "加载更多词条",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}
