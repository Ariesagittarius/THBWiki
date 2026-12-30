package cc.thbwiki.reader.ui.screens.article

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.model.CommentThreadNode
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.WikiUserAccountKind
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.model.buildCommentThreads
import cc.thbwiki.reader.ui.components.FlowThreadCommentComposerBar
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * In-pane Material 3 Expressive comments bottom sheet.
 *
 * Rendered inside `ArticleScreen`'s own layer (rather than a separate top-level Dialog window) so
 * pushing `UserProfileScreen` onto the navigation stack layers cleanly above the open sheet without
 * closing it, preserving the exact sort tab and scroll position on return.
 */
@Composable
internal fun ArticleCommentsBottomSheet(
    commentsState: ArticleCommentsState,
    pageId: Int,
    authState: AuthSessionState,
    onRefreshComments: () -> Unit,
    onUserClick: (username: String, userId: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val visible = commentsState.showCommentsSheet
    val popularComments = commentsState.popularComments
    val latestComments = commentsState.latestComments
    val isLoadingComments = commentsState.isLoadingComments
    val commentTabIndex = commentsState.commentTabIndex
    val popularListState = commentsState.popularCommentsListState
    val latestListState = commentsState.latestCommentsListState
    val expandedThreadIds = commentsState.expandedCommentThreadIds.toSet()
    val isSubmittingComment = commentsState.isSubmittingComment
    val openedProfileFromComments = commentsState.openedProfileFromComments

    val reduceMotion = LocalThbReduceMotion.current
    val motionScheme = MaterialTheme.motionScheme
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 120.dp.toPx() }

    val sheetOffsetY = remember { Animatable(0f) }
    var unoccludedWidthPx by remember { mutableFloatStateOf(0f) }
    var sawRecedeUnderProfile by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (visible) {
            sheetOffsetY.snapTo(0f)
        }
    }

    // Intercept system back only when the comments sheet is active on the foreground ArticleScreen
    BackHandler(enabled = visible && !openedProfileFromComments) {
        if (!isSubmittingComment) onDismiss()
    }

    val showingPopular = when {
        popularComments.isEmpty() -> false
        latestComments.isEmpty() -> true
        else -> commentTabIndex == 0
    }
    val activeListState = if (showingPopular) popularListState else latestListState

    val settleOrDismiss: (Float) -> Unit = { velocityY ->
        scope.launch {
            val shouldDismiss = !isSubmittingComment &&
                (sheetOffsetY.value > dismissThresholdPx || velocityY > 900f)
            if (shouldDismiss) {
                onDismiss()
            } else {
                if (reduceMotion) {
                    sheetOffsetY.snapTo(0f)
                } else {
                    sheetOffsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = motionScheme.fastSpatialSpec()
                    )
                }
            }
        }
    }

    val sheetNestedScroll = remember(activeListState, isSubmittingComment) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy < 0f && sheetOffsetY.value > 0f) {
                    val consumed = dy.coerceAtLeast(-sheetOffsetY.value)
                    scope.launch { sheetOffsetY.snapTo((sheetOffsetY.value + consumed).coerceAtLeast(0f)) }
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                val dy = available.y
                val atTop = activeListState.firstVisibleItemIndex == 0 &&
                    activeListState.firstVisibleItemScrollOffset == 0
                if (source == NestedScrollSource.UserInput && dy > 0f && atTop) {
                    scope.launch { sheetOffsetY.snapTo((sheetOffsetY.value + dy).coerceAtLeast(0f)) }
                    return Offset(0f, dy)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (sheetOffsetY.value > 0f) {
                    settleOrDismiss(available.y)
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (sheetOffsetY.value > 0f) {
                    settleOrDismiss(available.y)
                }
                return Velocity.Zero
            }
        }
    }

    val headerDragState = rememberDraggableState { delta ->
        scope.launch {
            sheetOffsetY.snapTo((sheetOffsetY.value + delta).coerceAtLeast(0f))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val w = coords.boundsInWindow().width
                if (!openedProfileFromComments && w > 0f) {
                    unoccludedWidthPx = w
                    sawRecedeUnderProfile = false
                } else if (openedProfileFromComments && unoccludedWidthPx > 0f) {
                    if (w < unoccludedWidthPx * 0.985f) {
                        sawRecedeUnderProfile = true
                    } else if (sawRecedeUnderProfile && w >= unoccludedWidthPx * 0.995f) {
                        sawRecedeUnderProfile = false
                        commentsState.openedProfileFromComments = false
                    }
                }
            }
    ) {
        // Scrim overlay
        AnimatedVisibility(
            visible = visible,
            enter = if (reduceMotion) fadeIn(snap()) else fadeIn(motionScheme.fastEffectsSpec()),
            exit = if (reduceMotion) fadeOut(snap()) else fadeOut(motionScheme.fastEffectsSpec()),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BottomSheetDefaults.ScrimColor)
                    .pointerInput(openedProfileFromComments) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial)
                                if (openedProfileFromComments) {
                                    sawRecedeUnderProfile = false
                                    commentsState.openedProfileFromComments = false
                                }
                            }
                        }
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { if (!isSubmittingComment) onDismiss() }
                    )
            )
        }

        // Bottom Sheet Panel
        AnimatedVisibility(
            visible = visible,
            enter = if (reduceMotion) {
                fadeIn(snap())
            } else {
                slideInVertically(
                    animationSpec = motionScheme.defaultSpatialSpec<IntOffset>(),
                    initialOffsetY = { it }
                ) + fadeIn(motionScheme.fastEffectsSpec())
            },
            exit = if (reduceMotion) {
                fadeOut(snap())
            } else {
                slideOutVertically(
                    animationSpec = motionScheme.fastSpatialSpec<IntOffset>(),
                    targetOffsetY = { it }
                ) + fadeOut(motionScheme.fastEffectsSpec())
            },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.BottomCenter
            ) {
                val maxSheetHeight = (maxHeight * 0.88f).coerceAtLeast(320.dp)
                Surface(
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    color = BottomSheetDefaults.ContainerColor,
                    tonalElevation = 1.dp,
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxSheetHeight)
                        .graphicsLayer {
                            translationY = sheetOffsetY.value
                        }
                        .pointerInput(openedProfileFromComments) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent(PointerEventPass.Initial)
                                    if (openedProfileFromComments) {
                                        sawRecedeUnderProfile = false
                                        commentsState.openedProfileFromComments = false
                                    }
                                }
                            }
                        }
                        .nestedScroll(sheetNestedScroll)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .imePadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp)
                    ) {
                        // Draggable sheet handle + header bar
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .draggable(
                                    state = headerDragState,
                                    orientation = Orientation.Vertical,
                                    onDragStopped = { velocity -> settleOrDismiss(velocity) }
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            BottomSheetDefaults.DragHandle()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "访客评论",
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.weight(1f)
                                )
                                if (pageId > 0) {
                                    IconButton(
                                        onClick = onRefreshComments,
                                        enabled = !isLoadingComments && !isSubmittingComment,
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = "刷新评论列表",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                                if (popularComments.isNotEmpty() && latestComments.isNotEmpty()) {
                                    val tabs = listOf("热门", "最新")
                                    SingleChoiceSegmentedButtonRow {
                                        tabs.forEachIndexed { idx, label ->
                                            SegmentedButton(
                                                selected = commentTabIndex == idx,
                                                onClick = { commentsState.commentTabIndex = idx },
                                                shape = SegmentedButtonDefaults.itemShape(idx, tabs.size),
                                                label = {
                                                    Text(
                                                        text = label,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { if (!isSubmittingComment) onDismiss() },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "收起评论区",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))

                        val shownThreads = remember(popularComments, latestComments, showingPopular) {
                            if (showingPopular) {
                                buildCommentThreads(popularComments, extraRepliesPool = latestComments)
                            } else {
                                buildCommentThreads(latestComments)
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                        ) {
                            when {
                                isLoadingComments -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 36.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        LoadingIndicator(color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                shownThreads.isEmpty() -> {
                                    Text(
                                        text = "暂无评论，来发表第一条讨论吧",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 24.dp)
                                    )
                                }
                                else -> {
                                    LazyColumn(
                                        state = activeListState,
                                        contentPadding = PaddingValues(bottom = 12.dp)
                                    ) {
                                        itemsIndexed(
                                            items = shownThreads,
                                            key = { idx, t -> "${t.comment.id}_$idx" }
                                        ) { idx, thread ->
                                            if (idx > 0) {
                                                HorizontalDivider(
                                                    thickness = 0.6.dp,
                                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                                                )
                                            }
                                            val isExpanded = thread.comment.id in expandedThreadIds
                                            CommentThreadItem(
                                                thread = thread,
                                                isExpanded = isExpanded,
                                                onToggleExpand = { commentsState.toggleThreadExpand(thread.comment.id) },
                                                onUserClick = onUserClick,
                                                onReplyClick = commentsState::handleReplyCommentClick
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(
                            thickness = 0.6.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                            modifier = Modifier.padding(vertical = 8.dp)
                        )

                        FlowThreadCommentComposerBar(
                            pageId = pageId,
                            authState = authState,
                            draftText = commentsState.commentDraft,
                            onDraftChange = { commentsState.commentDraft = it },
                            replyTarget = commentsState.replyTargetComment,
                            onCancelReply = { commentsState.replyTargetComment = null },
                            isSubmitting = isSubmittingComment,
                            submitError = commentsState.commentSubmitError,
                            onDismissError = { commentsState.commentSubmitError = null },
                            onSubmit = commentsState::submitFlowThreadComment,
                            onRequestLogin = { commentsState.requestCommentLogin(null) },
                            inputFocusRequester = commentsState.commentInputFocusRequester,
                            modifier = Modifier.padding(bottom = 14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun CommentThreadItem(
    thread: CommentThreadNode,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onUserClick: (username: String, userId: Int) -> Unit,
    onReplyClick: (FlowThreadComment) -> Unit
) {
    val allReplies = remember(thread) { thread.flattenReplies() }
    val previewLimit = 3
    val visibleReplies = if (isExpanded || allReplies.size <= previewLimit) {
        allReplies
    } else {
        allReplies.take(previewLimit)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .padding(vertical = 4.dp)
    ) {
        CommentNodeRow(
            node = thread,
            isRoot = true,
            replyCount = thread.totalReplyCount,
            onUserClick = onUserClick,
            onReplyClick = onReplyClick
        )

        visibleReplies.forEach { reply ->
            CommentNodeRow(
                node = reply,
                isRoot = false,
                replyCount = 0,
                onUserClick = onUserClick,
                onReplyClick = onReplyClick
            )
        }

        if (allReplies.size > previewLimit) {
            val remaining = allReplies.size - previewLimit
            Row(
                modifier = Modifier
                    .padding(start = 34.dp, top = 2.dp, bottom = 8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isExpanded) "收起回复" else "展开其余 $remaining 条回复",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(16.dp)
                        .rotate(if (isExpanded) 180f else 0f)
                )
            }
        }
    }
}

@Composable
private fun CommentNodeRow(
    node: CommentThreadNode,
    isRoot: Boolean,
    replyCount: Int,
    onUserClick: (username: String, userId: Int) -> Unit,
    onReplyClick: (FlowThreadComment) -> Unit
) {
    val comment = node.comment
    val dateStr = remember(comment.timestamp) {
        if (comment.timestamp <= 0L) "" else {
            val ms = if (comment.timestamp < 10_000_000_000L) comment.timestamp * 1000L else comment.timestamp
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(ms))
        }
    }

    val accountKind = remember(comment.username, comment.userId) {
        WikiUserIdentity.classifyInitial(comment.username, comment.userId)
    }
    val isGuestOrIp = comment.userId <= 0 ||
        accountKind == WikiUserAccountKind.IP_ADDRESS ||
        accountKind == WikiUserAccountKind.ANONYMOUS_GUEST
    val guestBadgeLabel = when {
        accountKind == WikiUserAccountKind.IP_ADDRESS -> "IP"
        isGuestOrIp -> "访客"
        else -> null
    }
    val profileA11yLabel = when {
        accountKind == WikiUserAccountKind.IP_ADDRESS -> "查看 IP 访客 ${comment.username} 的贡献与主页"
        isGuestOrIp -> "查看匿名访客 ${comment.username} 的主页说明"
        else -> "查看用户 ${comment.username} 的个人主页"
    }

    val avatarInteraction = remember(comment.id) { MutableInteractionSource() }
    val nameInteraction = remember(comment.id) { MutableInteractionSource() }
    val visualDepth = node.depth.coerceAtMost(3)
    val startIndent = when (visualDepth) {
        0 -> 0.dp
        1 -> 28.dp
        2 -> 46.dp
        else -> 62.dp
    }
    val guideColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    val avatarSize = if (isRoot) 36.dp else 26.dp
    val avatarShape = if (isGuestOrIp) RoundedCornerShape(10.dp) else CircleShape
    val avatarBg = when {
        isGuestOrIp -> MaterialTheme.colorScheme.surfaceContainerHigh
        isRoot -> MaterialTheme.colorScheme.primaryContainer
        visualDepth == 1 -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer
    }
    val avatarFg = when {
        isGuestOrIp -> MaterialTheme.colorScheme.onSurfaceVariant
        isRoot -> MaterialTheme.colorScheme.onPrimaryContainer
        visualDepth == 1 -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onTertiaryContainer
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (!isRoot) {
                    Modifier.drawBehind {
                        val lineX = (startIndent - 12.dp).toPx().coerceAtLeast(4f)
                        drawLine(
                            color = guideColor,
                            start = Offset(lineX, 0f),
                            end = Offset(lineX, size.height),
                            strokeWidth = 1.5.dp.toPx()
                        )
                    }
                } else {
                    Modifier
                }
            )
            .padding(start = startIndent)
    ) {
        if (!isRoot) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = if (isRoot) 10.dp else 8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .expressivePressMotion(avatarInteraction, pressedScale = 0.91f)
                    .size(avatarSize)
                    .clip(avatarShape)
                    .background(avatarBg)
                    .then(
                        if (!isGuestOrIp) {
                            Modifier.border(
                                width = 0.75.dp,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                                shape = avatarShape
                            )
                        } else {
                            Modifier.border(
                                width = 0.75.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                shape = avatarShape
                            )
                        }
                    )
                    .clickable(
                        interactionSource = avatarInteraction,
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClickLabel = profileA11yLabel,
                        onClick = { onUserClick(comment.username, comment.userId) }
                    )
                    .semantics {
                        contentDescription = profileA11yLabel
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = comment.username.take(1).uppercase(),
                    style = if (isRoot) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall,
                    color = avatarFg,
                    fontWeight = FontWeight.Bold
                )
                if (!isGuestOrIp) {
                    AsyncImage(
                        model = comment.avatarUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Spacer(Modifier.width(if (isRoot) 10.dp else 8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .expressivePressMotion(nameInteraction, pressedScale = 0.965f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(
                                    interactionSource = nameInteraction,
                                    indication = ripple(bounded = true),
                                    role = Role.Button,
                                    onClickLabel = profileA11yLabel,
                                    onClick = { onUserClick(comment.username, comment.userId) }
                                )
                                .semantics(mergeDescendants = true) {
                                    contentDescription = profileA11yLabel
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = comment.username,
                                style = if (isRoot) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                                color = if (isGuestOrIp) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (isGuestOrIp) FontWeight.Medium else FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (guestBadgeLabel != null) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Text(
                                        text = guestBadgeLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        if (node.depth >= 2 && !node.replyToUsername.isNullOrBlank()) {
                            val replyTargetName = node.replyToUsername
                            val replyTargetInteraction = remember(comment.id, replyTargetName) { MutableInteractionSource() }
                            val replyTargetA11y = "查看用户 $replyTargetName 的个人主页"
                            Text(
                                text = "▸",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "@$replyTargetName",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .expressivePressMotion(replyTargetInteraction, pressedScale = 0.965f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(
                                        interactionSource = replyTargetInteraction,
                                        indication = ripple(bounded = true),
                                        role = Role.Button,
                                        onClickLabel = replyTargetA11y,
                                        onClick = { onUserClick(replyTargetName, 0) }
                                    )
                                    .semantics {
                                        contentDescription = replyTargetA11y
                                    }
                                    .padding(horizontal = 3.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (comment.likeCount > 0) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.ThumbUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "${comment.likeCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = comment.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    lineHeight = 20.sp
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (dateStr.isNotBlank()) {
                        Text(
                            text = dateStr,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isRoot && replyCount > 0) {
                        Text(
                            text = "$replyCount 条回复",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    val replyActionInteraction = remember(comment.id) { MutableInteractionSource() }
                    val replyA11y = "回复 ${comment.username} 的评论"
                    Row(
                        modifier = Modifier
                            .expressivePressMotion(replyActionInteraction, pressedScale = 0.94f)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = replyActionInteraction,
                                indication = ripple(bounded = true),
                                role = Role.Button,
                                onClickLabel = replyA11y,
                                onClick = { onReplyClick(comment) }
                            )
                            .semantics(mergeDescendants = true) {
                                contentDescription = replyA11y
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Reply,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "回复",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
