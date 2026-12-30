package cc.thbwiki.reader.ui.screens.profile

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.model.CommentThreadNode
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.WikiFootnote
import cc.thbwiki.reader.data.model.buildCommentThreads
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.FlowThreadCommentComposerBar
import cc.thbwiki.reader.ui.components.WikiRichText
import cc.thbwiki.reader.ui.components.expressivePressMotion
import coil.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun UserProfileFootnoteBottomSheet(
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
                    onRedLinkClick = onRedLinkClick,
                    onExternalLinkClick = onExternalLinkClick
                )
            } else {
                Text(
                    text = footnote.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

/**
 * ④-B Entry card for FlowThread visitor comments attached to `用户:<name>` (`pageid`).
 */
@Composable
internal fun UserVisitorCommentsEntryCard(
    ownerUsername: String,
    popularComments: List<FlowThreadComment>,
    latestComments: List<FlowThreadComment>,
    commentsLoaded: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit
) {
    val totalCount = remember(popularComments, latestComments) {
        (popularComments + latestComments).distinctBy { it.id }.size
    }
    val previewComment = popularComments.firstOrNull() ?: latestComments.firstOrNull()
    val cardInteraction = remember { MutableInteractionSource() }
    val cardShape = RoundedCornerShape(24.dp)

    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .expressivePressMotion(cardInteraction, pressedScale = 0.985f)
            .clip(cardShape)
            .clickable(
                interactionSource = cardInteraction,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClickLabel = "打开访客留言板",
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = MaterialShapes.SoftBurst.toShape(),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Forum,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = "访客留言板",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (commentsLoaded && totalCount > 0) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                        ) {
                            Text(
                                text = "$totalCount 条",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                val subtitle = when {
                    isLoading && !commentsLoaded -> "正在读取访客留言…"
                    previewComment != null -> "${previewComment.username}：${previewComment.text.replace('\n', ' ')}"
                    commentsLoaded -> "暂无访客留言 · 点击给 $ownerUsername 留下一句话"
                    else -> "查看或发表 $ownerUsername 主页访客留言"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * In-place native MD3E FlowThread visitor comments sheet reusing [buildCommentThreads] and
 * [FlowThreadCommentComposerBar] for `用户:<name>` (`pageid`).
 */
@Composable
internal fun UserVisitorCommentsBottomSheet(
    ownerUsername: String,
    pageId: Int,
    authState: AuthSessionState,
    popularComments: List<FlowThreadComment>,
    latestComments: List<FlowThreadComment>,
    isLoading: Boolean,
    draftText: String,
    onDraftChange: (String) -> Unit,
    replyTarget: FlowThreadComment?,
    onSelectReplyTarget: (FlowThreadComment) -> Unit,
    onCancelReply: () -> Unit,
    isSubmitting: Boolean,
    submitError: String?,
    onDismissError: () -> Unit,
    onSubmit: () -> Unit,
    onRequestLogin: () -> Unit,
    onRefresh: () -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    inputFocusRequester: FocusRequester,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val maxListHeight = (screenHeightDp * 0.48f).coerceIn(200f, 460f).dp

    val threads = remember(popularComments, latestComments) {
        val merged = (latestComments + popularComments).distinctBy { it.id }
        buildCommentThreads(merged)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                        shape = MaterialShapes.SoftBurst.toShape(),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Forum,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "$ownerUsername 的访客留言",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "FlowThread 主页留言 · 页面 #$pageId",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRefresh, enabled = !isLoading) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "刷新留言"
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭访客留言"
                        )
                    }
                }
            }

            if (isLoading && threads.isEmpty()) {
                ExpressiveLoadingView(message = "正在加载访客留言…", contained = false)
            } else if (threads.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "这里还没有访客留言，来做第一位留言的幻想乡访客吧。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 28.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxListHeight),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(
                        items = threads,
                        key = { idx, thread -> "${thread.comment.id}_$idx" }
                    ) { _, thread ->
                        VisitorCommentThreadCard(
                            thread = thread,
                            onUserClick = onOpenUserProfile,
                            onReplyClick = onSelectReplyTarget
                        )
                    }
                }
            }

            FlowThreadCommentComposerBar(
                pageId = pageId,
                authState = authState,
                draftText = draftText,
                onDraftChange = onDraftChange,
                replyTarget = replyTarget,
                onCancelReply = onCancelReply,
                isSubmitting = isSubmitting,
                submitError = submitError,
                onDismissError = onDismissError,
                onSubmit = onSubmit,
                onRequestLogin = onRequestLogin,
                inputFocusRequester = inputFocusRequester,
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }
    }
}

@Composable
private fun VisitorCommentThreadCard(
    thread: CommentThreadNode,
    onUserClick: (username: String, userId: Int) -> Unit,
    onReplyClick: (FlowThreadComment) -> Unit
) {
    val replies = remember(thread) { thread.flattenReplies() }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VisitorCommentRow(
                node = thread,
                isReply = false,
                onUserClick = onUserClick,
                onReplyClick = onReplyClick
            )
            if (replies.isNotEmpty()) {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
                replies.forEach { reply ->
                    VisitorCommentRow(
                        node = reply,
                        isReply = true,
                        onUserClick = onUserClick,
                        onReplyClick = onReplyClick
                    )
                }
            }
        }
    }
}

@Composable
private fun VisitorCommentRow(
    node: CommentThreadNode,
    isReply: Boolean,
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
    val avatarShape = if (isReply) CircleShape else MaterialShapes.Cookie9Sided.toShape()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (isReply) 20.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(if (isReply) 26.dp else 34.dp)
                .clip(avatarShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .border(0.6.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f), avatarShape)
                .clickable { onUserClick(comment.username, comment.userId) },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = comment.username.take(1).uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            if (comment.userId > 0) {
                AsyncImage(
                    model = comment.avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isReply && !node.replyToUsername.isNullOrBlank()) {
                        "${comment.username} ▸ ${node.replyToUsername}"
                    } else {
                        comment.username
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clickable { onUserClick(comment.username, comment.userId) }
                )
                if (dateStr.isNotBlank()) {
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }

            Text(
                text = comment.text,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (comment.likeCount > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ThumbUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "${comment.likeCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(
                    onClick = { onReplyClick(comment) },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(26.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Reply,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = "回复",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }
    }
}
