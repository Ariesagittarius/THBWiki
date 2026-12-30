package cc.thbwiki.reader.ui.screens.article

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.editor.ArticleEditRequest
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.NavboxGroup
import cc.thbwiki.reader.data.model.PageRevisionsPage
import cc.thbwiki.reader.data.model.RevisionDiffTarget
import cc.thbwiki.reader.data.model.SmwFilterCondition
import cc.thbwiki.reader.data.model.SmwOperator
import cc.thbwiki.reader.data.model.SmwPivotRequest
import cc.thbwiki.reader.data.model.SubjectSemanticProperty
import cc.thbwiki.reader.data.model.WikiFootnote
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.network.UserProfileExtraApi
import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.editor.HotCatRepository
import cc.thbwiki.reader.data.repository.LoadedArticle
import cc.thbwiki.reader.ui.components.AuthLoginSheet
import cc.thbwiki.reader.ui.components.FlowDiscussionComposerSheet
import cc.thbwiki.reader.ui.components.FullscreenImageViewerDialog
import cc.thbwiki.reader.ui.components.PageHistoryBottomSheet
import cc.thbwiki.reader.ui.components.RevisionDiffBottomSheet
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.components.article.HotCatCategorySheet
import cc.thbwiki.reader.ui.components.rememberSmoothBottomSheetNestedScroll
import cc.thbwiki.reader.ui.theme.FontWeightMappingCard
import cc.thbwiki.reader.ui.theme.ImmersiveThemeToggleRow
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThemeColorSwatchRow
import cc.thbwiki.reader.ui.theme.ThemeModeSelectorCard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Coordinates all modal bottom sheets, dialogs, and in-pane overlays anchored above `ArticleScreen`.
 */
@Composable
internal fun ArticleOverlaysHost(
    context: Context,
    scope: CoroutineScope,
    authRepository: AuthRepository,
    hotCatRepository: HotCatRepository,
    extraApi: UserProfileExtraApi,
    onFetchPageRevisions: suspend (title: String, continueToken: String?) -> PageRevisionsPage,
    onFontScaleChange: (Float) -> Unit,
    onHeadingWeightOffsetChange: (Int) -> Unit,
    onBodyWeightOffsetChange: (Int) -> Unit,
    onThemeModeSelect: (Int) -> Unit,
    onThemeSeedSelect: (Int) -> Unit,
    onImmersiveThemeToggle: (Boolean) -> Unit,
    snackbarHostState: SnackbarHostState,
    article: LoadedArticle?,
    resolvedTitle: String,
    cleanRequestTitle: String,
    activeRevisionSnapshot: ArticleRevisionSnapshot?,
    authState: AuthSessionState,
    navboxes: List<NavboxGroup>,
    fontScale: Float,
    headingWeightOffset: Int,
    bodyWeightOffset: Int,
    themeMode: Int,
    themeSeedIndex: Int,
    immersiveThemeEnabled: Boolean,
    revealedHeimuIds: Set<String>,
    readingNavState: ArticleReadingNavState,
    commentsState: ArticleCommentsState,
    flowState: ArticleFlowDiscussionState,
    viewerImage: GalleryImage?,
    onDismissViewerImage: () -> Unit,
    activeFootnote: WikiFootnote?,
    onDismissFootnote: () -> Unit,
    showTocSheet: Boolean,
    onDismissTocSheet: () -> Unit,
    showNavboxSheet: Boolean,
    onDismissNavboxSheet: () -> Unit,
    showHistorySheet: Boolean,
    onDismissHistorySheet: () -> Unit,
    activeDiffTarget: RevisionDiffTarget?,
    onActiveDiffTargetChange: (RevisionDiffTarget?) -> Unit,
    showEditScopeSheet: Boolean,
    onDismissEditScopeSheet: () -> Unit,
    showEditLoginSheet: Boolean,
    pendingEditAfterLogin: ArticleEditRequest?,
    onClearPendingEditAfterLogin: () -> Unit,
    onDismissEditLoginSheet: () -> Unit,
    showFontSheet: Boolean,
    onDismissFontSheet: () -> Unit,
    showHotCatSheet: Boolean,
    onDismissHotCatSheet: () -> Unit,
    onHotCatEditPublished: () -> Unit,
    onRequestHotCatLogin: () -> Unit,
    onOpenEditor: ((ArticleEditRequest) -> Unit)?,
    onRequestOpenEditor: (section: String?, sectionTitle: String?) -> Unit,
    onPreviewHistoricalRevision: (ArticleRevisionSnapshot) -> Unit,
    onReturnToLatestVersion: () -> Unit,
    onSaveSessionSnapshot: () -> Unit,
    onToggleHeimu: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit
) {
    viewerImage?.let { img ->
        FullscreenImageViewerDialog(image = img, onDismiss = onDismissViewerImage)
    }

    if (flowState.flowComposerOpen) {
        val targetSubtitle = if (flowState.flowComposerIsNewTopic) {
            "发布到「${resolvedTitle.ifBlank { cleanRequestTitle }}」"
        } else if (flowState.flowReplyPost != null) {
            "回复 @${flowState.flowReplyPost!!.authorName} · ${flowState.flowReplyTopic?.title.orEmpty()}"
        } else {
            "回复话题「${flowState.flowReplyTopic?.title.orEmpty()}」"
        }
        FlowDiscussionComposerSheet(
            isNewTopic = flowState.flowComposerIsNewTopic,
            targetSubtitle = targetSubtitle,
            topicTitleDraft = flowState.flowTopicTitleDraft,
            onTopicTitleChange = { flowState.flowTopicTitleDraft = it },
            bodyDraft = flowState.flowBodyDraft,
            onBodyChange = { flowState.flowBodyDraft = it },
            isSubmitting = flowState.isSubmittingFlow,
            errorMessage = flowState.flowSubmitError,
            onDismiss = { flowState.flowComposerOpen = false },
            onSubmit = flowState::submitFlowComposer
        )
    }

    activeFootnote?.let { fn ->
        ArticleFootnoteBottomSheet(
            footnote = fn,
            fontScale = fontScale,
            revealedHeimuIds = revealedHeimuIds,
            onToggleHeimu = onToggleHeimu,
            onWikiLinkClick = readingNavState::handleWikiLinkClick,
            onRedLinkClick = onRedLinkClick,
            onExternalLinkClick = onExternalLinkClick,
            onDismiss = onDismissFootnote
        )
    }

    if (showTocSheet && readingNavState.tocSections.isNotEmpty()) {
        ArticleTocBottomSheet(
            tocSections = readingNavState.tocSections,
            activeTocIndex = readingNavState.activeTocIndex,
            canEditSection = onOpenEditor != null,
            onSelectSection = { idx, anchor, secTitle -> readingNavState.scrollToSection(idx, anchor, secTitle) },
            onEditSection = { idx, secTitle -> onRequestOpenEditor(idx, secTitle) },
            onOpenComments = { commentsState.showCommentsSheet = true },
            onDismiss = onDismissTocSheet
        )
    }

    if (showNavboxSheet) {
        ArticleNavboxBottomSheet(
            showBreadcrumbBar = readingNavState.showBreadcrumbBar,
            displayBreadcrumbs = readingNavState.displayBreadcrumbs,
            navboxes = navboxes,
            onDismissBreadcrumbs = { readingNavState.dismissBreadcrumbs() },
            onOpenArticle = onOpenArticle,
            onDismiss = onDismissNavboxSheet
        )
    }

    // In-pane MD3E Comments Bottom Sheet (stays mounted inside ArticleScreen's layer so navigating to
    // UserProfileScreen places UserProfileScreen cleanly above it without auto-dismissing the drawer,
    // and returning restores the exact open drawer, sort tab, and scroll position).
    ArticleCommentsBottomSheet(
        commentsState = commentsState,
        pageId = article?.summary?.pageId ?: 0,
        authState = authState,
        onRefreshComments = {
            article?.summary?.pageId?.let { pid -> commentsState.reloadComments(pid, forceRefresh = true) }
        },
        onUserClick = { targetUsername, targetUserId ->
            commentsState.openedProfileFromComments = true
            onSaveSessionSnapshot()
            onOpenUserProfile(targetUsername, targetUserId)
        },
        onDismiss = { if (!commentsState.isSubmittingComment) commentsState.showCommentsSheet = false }
    )

    if (showHistorySheet && article != null) {
        PageHistoryBottomSheet(
            articleTitle = resolvedTitle,
            displayTitle = article.summary.displayTitle,
            activePreviewRevId = article.revisionSnapshot?.revId ?: activeRevisionSnapshot?.revId,
            fetchRevisions = onFetchPageRevisions,
            onDismiss = onDismissHistorySheet,
            onInspectDiff = { rev ->
                onDismissHistorySheet()
                onActiveDiffTargetChange(rev.toDiffTarget())
            },
            onPreviewRevision = { snap ->
                onDismissHistorySheet()
                onPreviewHistoricalRevision(snap)
            },
            onReturnToLatest = {
                onDismissHistorySheet()
                onReturnToLatestVersion()
            },
            onOpenUserProfile = { username, userId ->
                onDismissHistorySheet()
                onOpenUserProfile(username, userId)
            }
        )
    }

    activeDiffTarget?.let { diffTarget ->
        val currentSnapshotRevId = article?.revisionSnapshot?.revId ?: activeRevisionSnapshot?.revId
        val viewingThisRev = currentSnapshotRevId != null && currentSnapshotRevId == diffTarget.revId
        RevisionDiffBottomSheet(
            target = diffTarget,
            extraApi = extraApi,
            onDismiss = { onActiveDiffTargetChange(null) },
            onOpenArticle = null,
            onPreviewRevision = { snap ->
                onActiveDiffTargetChange(null)
                onPreviewHistoricalRevision(snap)
            },
            onOpenUserProfile = { username, userId ->
                onActiveDiffTargetChange(null)
                onOpenUserProfile(username, userId)
            },
            isAlreadyPreviewingThisRevision = viewingThisRev,
            onReturnToLatest = if (viewingThisRev) {
                {
                    onActiveDiffTargetChange(null)
                    onReturnToLatestVersion()
                }
            } else null,
            onBrowserLaunchFailed = {
                scope.launch { snackbarHostState.showSnackbar("未找到可用的外部浏览器") }
            }
        )
    }

    if (commentsState.showCommentLoginSheet) {
        val pendingTarget = commentsState.pendingReplyAfterLogin
        val openFlowTopicAfter = commentsState.pendingFlowNewTopicAfterLogin
        AuthLoginSheet(
            authRepository = authRepository,
            contextHint = when {
                openFlowTopicAfter -> "登录 THBWiki 账号后即可在讨论页发起新话题"
                pendingTarget != null -> "登录后即可回复 @${pendingTarget.username} 的评论"
                else -> "登录 THBWiki 账号后即可在评论区或讨论页参与交流"
            },
            onLoginSuccess = { user ->
                if (pendingTarget != null) {
                    commentsState.replyTargetComment = pendingTarget
                }
                commentsState.pendingReplyAfterLogin = null
                Toast.makeText(context, "已登录为 ${user.username}", Toast.LENGTH_SHORT).show()
                if (openFlowTopicAfter) {
                    commentsState.pendingFlowNewTopicAfterLogin = false
                    flowState.openNewTopicComposerDirectly()
                }
            },
            onDismiss = {
                commentsState.showCommentLoginSheet = false
                commentsState.pendingFlowNewTopicAfterLogin = false
                if (commentsState.reopenCommentsSheetAfterLogin) {
                    commentsState.reopenCommentsSheetAfterLogin = false
                    commentsState.showCommentsSheet = true
                }
            }
        )
    }

    if (showEditScopeSheet && onOpenEditor != null && article != null) {
        ArticleEditScopeBottomSheet(
            editableNumericSections = readingNavState.editableNumericSections,
            onSelectScope = { secIdx, secTitle ->
                onRequestOpenEditor(secIdx, secTitle)
            },
            onDismiss = onDismissEditScopeSheet
        )
    }

    if (showHotCatSheet && article != null) {
        HotCatCategorySheet(
            articleTitle = resolvedTitle.ifBlank { article.summary.title },
            renderedVisibleCategories = article.summary.categories,
            renderedHiddenCategories = article.summary.hiddenCategories,
            hotCatRepository = hotCatRepository,
            isLoggedIn = authState is AuthSessionState.LoggedIn,
            onRequestLogin = onRequestHotCatLogin,
            onEditPublished = onHotCatEditPublished,
            onDismiss = onDismissHotCatSheet
        )
    }

    if (showEditLoginSheet) {
        val pendingReq = pendingEditAfterLogin
        AuthLoginSheet(
            authRepository = authRepository,
            contextHint = when {
                pendingReq == null -> "登录 THBWiki 账号后即可编辑词条内容"
                pendingReq.isFullPage -> "登录后将自动进入「${pendingReq.displayTitle}」整页编辑器"
                else -> "登录后将自动进入「${pendingReq.sectionTitle ?: "小节 #${pendingReq.section}"}」编辑器"
            },
            onLoginSuccess = { user ->
                val target = pendingEditAfterLogin
                onClearPendingEditAfterLogin()
                Toast.makeText(context, "已登录为 ${user.username}", Toast.LENGTH_SHORT).show()
                if (target != null) {
                    onOpenEditor?.invoke(target)
                }
            },
            onDismiss = {
                onDismissEditLoginSheet()
                onClearPendingEditAfterLogin()
            }
        )
    }

    if (showFontSheet) {
        ArticleFontAndThemeBottomSheet(
            fontScale = fontScale,
            headingWeightOffset = headingWeightOffset,
            bodyWeightOffset = bodyWeightOffset,
            themeMode = themeMode,
            themeSeedIndex = themeSeedIndex,
            immersiveThemeEnabled = immersiveThemeEnabled,
            onFontScaleChange = onFontScaleChange,
            onHeadingWeightOffsetChange = onHeadingWeightOffsetChange,
            onBodyWeightOffsetChange = onBodyWeightOffsetChange,
            onThemeModeSelect = onThemeModeSelect,
            onThemeSeedSelect = onThemeSeedSelect,
            onImmersiveThemeToggle = onImmersiveThemeToggle,
            onDismiss = onDismissFontSheet
        )
    }
}

@Composable
internal fun ArticleFootnoteBottomSheet(
    footnote: WikiFootnote,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 12.dp)
                .navigationBarsPadding()
        ) {
            Text(
                text = "参考注释 [${footnote.label}]",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(10.dp))
            if (footnote.spans.isNotEmpty()) {
                WikiRichText(
                    spans = footnote.spans,
                    style = MaterialTheme.typography.bodyMedium,
                    fontScale = fontScale,
                    revealedHeimuIds = revealedHeimuIds,
                    onToggleHeimu = onToggleHeimu,
                    onWikiLinkClick = { target ->
                        onDismiss()
                        onWikiLinkClick(target)
                    },
                    onRedLinkClick = { target ->
                        onDismiss()
                        onRedLinkClick(target)
                    },
                    onExternalLinkClick = onExternalLinkClick
                )
            } else {
                Text(
                    text = footnote.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
internal fun ArticleEditScopeBottomSheet(
    editableNumericSections: List<WikiSection>,
    onSelectScope: (section: String?, sectionTitle: String?) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            Text(
                text = "选择编辑范围",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "可编辑整页内容，或选择指定小节快速修改",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
            )
            val editOptions = remember(editableNumericSections) {
                buildList {
                    add(Triple<String?, String?, String>(null, null, "编辑整页内容"))
                    add(Triple<String?, String?, String>("0", "导语", "编辑开头导语"))
                    editableNumericSections.forEach { sec ->
                        add(Triple<String?, String?, String>(sec.index, sec.title, "${sec.number.ifBlank { sec.index }} ${sec.title}"))
                    }
                }
            }
            LazyColumn(
                modifier = Modifier.nestedScroll(rememberSmoothBottomSheetNestedScroll()),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                itemsIndexed(editOptions) { idx, (secIdx, secTitle, label) ->
                    SegmentedListItem(
                        onClick = {
                            onDismiss()
                            onSelectScope(secIdx, secTitle)
                        },
                        shapes = ListItemDefaults.segmentedShapes(idx, editOptions.size),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = if (secIdx == null) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            }
                        ),
                        leadingContent = {
                            Icon(
                                imageVector = if (secIdx == null) Icons.Rounded.AutoAwesome else Icons.Rounded.EditNote,
                                contentDescription = null,
                                tint = if (secIdx == null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(19.dp)
                            )
                        },
                        content = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (secIdx == null) FontWeight.Bold else FontWeight.Medium
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun ArticleFontAndThemeBottomSheet(
    fontScale: Float,
    headingWeightOffset: Int,
    bodyWeightOffset: Int,
    themeMode: Int,
    themeSeedIndex: Int,
    immersiveThemeEnabled: Boolean,
    onFontScaleChange: (Float) -> Unit,
    onHeadingWeightOffsetChange: (Int) -> Unit,
    onBodyWeightOffsetChange: (Int) -> Unit,
    onThemeModeSelect: (Int) -> Unit,
    onThemeSeedSelect: (Int) -> Unit,
    onImmersiveThemeToggle: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 10.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column {
                Text(
                    text = "字号 ${(fontScale * 100).toInt()}%",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(6.dp))
                val clampedScale = fontScale.coerceIn(0.85f, 1.35f)
                val fontSliderState = rememberSliderState(
                    value = clampedScale,
                    steps = 9,
                    trackRange = 0.85f..1.35f
                )
                LaunchedEffect(clampedScale) {
                    if (!fontSliderState.isDragging && fontSliderState.value != clampedScale) {
                        fontSliderState.value = clampedScale
                    }
                }
                Slider(
                    state = fontSliderState,
                    onValueChange = { next ->
                        fontSliderState.value = next
                        onFontScaleChange(next)
                    }
                )
            }
            FontWeightMappingCard(
                headingOffset = headingWeightOffset,
                bodyOffset = bodyWeightOffset,
                onHeadingOffsetChange = onHeadingWeightOffsetChange,
                onBodyOffsetChange = onBodyWeightOffsetChange
            )
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant
            )
            ThemeModeSelectorCard(
                selectedMode = themeMode,
                onSelect = onThemeModeSelect
            )
            ThemeColorSwatchRow(
                selectedIndex = themeSeedIndex,
                onSelect = onThemeSeedSelect,
                modifier = Modifier.padding(vertical = 6.dp)
            )
            ImmersiveThemeToggleRow(
                enabled = immersiveThemeEnabled,
                onToggle = onImmersiveThemeToggle,
                modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * Clean, jargon-free MD3E article attribute browser & similar-article filter bottom sheet.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ArticlePropertiesBottomSheet(
    articleTitle: String,
    properties: List<SubjectSemanticProperty>,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onPivotSearch: (SmwPivotRequest) -> Unit
) {
    val reduceMotion = LocalThbReduceMotion.current
    val motionScheme = MaterialTheme.motionScheme
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    var multiSelectMode by remember { mutableStateOf(false) }
    var selectedPairs by remember { mutableStateOf<Set<Pair<String, String>>>(emptySet()) }

    val isEmptyState = !isLoading && properties.isEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "词条属性",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!isEmptyState) {
                        Text(
                            text = if (multiSelectMode) {
                                "勾选多个属性组合查找同类词条"
                            } else {
                                "点按属性查找同类词条"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (properties.isNotEmpty()) {
                    FilterChip(
                        selected = multiSelectMode,
                        onClick = {
                            multiSelectMode = !multiSelectMode
                            if (!multiSelectMode) selectedPairs = emptySet()
                        },
                        label = {
                            Text(
                                text = "多选",
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            when {
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LoadingIndicator(color = MaterialTheme.colorScheme.primary)
                            Text(
                                text = "正在加载词条属性…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                properties.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "暂无可筛选属性",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        properties.forEach { entry ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = entry.property,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    entry.values.forEach { value ->
                                        val pair = entry.property to value
                                        val isSelected = pair in selectedPairs
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            },
                                            border = if (isSelected) {
                                                BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                                            } else null,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable {
                                                    if (multiSelectMode) {
                                                        selectedPairs = if (isSelected) {
                                                            selectedPairs - pair
                                                        } else {
                                                            selectedPairs + pair
                                                        }
                                                    } else {
                                                        onDismiss()
                                                        onPivotSearch(
                                                            SmwPivotRequest(
                                                                sourceTitle = articleTitle,
                                                                conditions = listOf(
                                                                    SmwFilterCondition(
                                                                        property = entry.property,
                                                                        operator = SmwOperator.EQUALS,
                                                                        value = value,
                                                                        values = listOf(value)
                                                                    )
                                                                )
                                                            )
                                                        )
                                                    }
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                if (multiSelectMode && isSelected) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                                Text(
                                                    text = value,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = if (isSelected) {
                                                        MaterialTheme.colorScheme.onPrimaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurface
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (!multiSelectMode) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.NorthEast,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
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
                }
            }

            AnimatedVisibility(
                visible = multiSelectMode && selectedPairs.isNotEmpty(),
                enter = if (reduceMotion) {
                    fadeIn(snap())
                } else {
                    fadeIn(motionScheme.fastEffectsSpec()) +
                        expandVertically(animationSpec = motionScheme.fastSpatialSpec<IntSize>())
                },
                exit = if (reduceMotion) {
                    fadeOut(snap())
                } else {
                    fadeOut(motionScheme.fastEffectsSpec()) +
                        shrinkVertically(animationSpec = motionScheme.fastSpatialSpec<IntSize>())
                }
            ) {
                Column(modifier = Modifier.padding(top = 6.dp, bottom = 16.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            val grouped = selectedPairs.groupBy({ it.first }, { it.second })
                            val conditions = grouped.map { (prop, vals) ->
                                SmwFilterCondition(
                                    property = prop,
                                    operator = SmwOperator.EQUALS,
                                    value = vals.first(),
                                    values = vals
                                )
                            }
                            onDismiss()
                            onPivotSearch(
                                SmwPivotRequest(
                                    sourceTitle = articleTitle,
                                    conditions = conditions
                                )
                            )
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("查找同类词条（${selectedPairs.size} 项属性）")
                    }
                }
            }

            if (!multiSelectMode || selectedPairs.isEmpty()) {
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}
