package cc.thbwiki.reader.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.FlowModerationState
import cc.thbwiki.reader.data.model.FlowPostItem
import cc.thbwiki.reader.data.model.FlowTopicItem
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val AVATAR_USER_ID_REGEX = Regex("thwikicc_wiki_(\\d+)_")

private fun extractThbUserId(avatarUrl: String?): Int {
    if (avatarUrl.isNullOrBlank()) return 0
    return AVATAR_USER_ID_REGEX.find(avatarUrl)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
}

/**
 * Pure-native Material 3 Expressive renderer for MediaWiki StructuredDiscussions (`Extension:Flow`)
 * discussion pages (`Topic:<uuid>`) and multi-topic Flow boards (`WikiBlock.FlowDiscussion`).
 *
 * Design principles:
 * - Single-layer editorial tonal hierarchy (`surfaceContainerLow` / `surfaceContainerLowest`) with
 *   hairline accents, zero double-boxed tables, and razor-aligned 34dp utility action bars.
 * - Authentic MD3E organic shapes (`Cookie6Sided`, `Sunny`, `Cookie9Sided`), connected sort toggle
 *   (`WikiConnectedModeGroup`), and physics-driven spring motion respecting [LocalThbReduceMotion].
 * - Direct routing from author avatar/name to native `UserProfileScreen` via [onUserProfileClick].
 * - Native interactive participation: create new topic on boards and reply to any open topic/post.
 */
@Composable
fun WikiFlowDiscussionBlock(
    discussion: WikiBlock.FlowDiscussion,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit,
    onUserProfileClick: ((username: String, userId: Int) -> Unit)? = null,
    onFlowReplyClick: ((topic: FlowTopicItem, replyToPost: FlowPostItem?) -> Unit)? = null,
    onFlowNewTopicClick: (() -> Unit)? = null,
    extraTopics: List<FlowTopicItem> = emptyList(),
    hasMoreTopics: Boolean = false,
    isLoadingMoreTopics: Boolean = false,
    loadMoreError: String? = null,
    onLoadMoreTopics: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = LocalThbDarkTheme.current
    val allTopics = remember(discussion.topics, extraTopics) {
        if (extraTopics.isEmpty()) {
            discussion.topics
        } else {
            val seen = HashSet<String>(discussion.topics.size + extraTopics.size)
            buildList(discussion.topics.size + extraTopics.size) {
                for (t in discussion.topics) {
                    if (seen.add(t.topicId)) add(t)
                }
                for (t in extraTopics) {
                    if (seen.add(t.topicId)) add(t)
                }
            }
        }
    }
    val showBoardBanner = discussion.boardHeaderBlocks.isNotEmpty() ||
        (!discussion.isSingleTopic && onFlowNewTopicClick != null)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (showBoardBanner) {
            val boardBadgeShape = MaterialShapes.Cookie6Sided.toShape()
            val boardGlow = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDark) 0.16f else 0.24f)

            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.30f else 0.36f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(boardGlow, Color.Transparent),
                                    center = Offset(size.width * 0.10f, size.height * 0.12f),
                                    radius = size.width * 0.62f
                                ),
                                center = Offset(size.width * 0.10f, size.height * 0.12f),
                                radius = size.width * 0.62f
                            )
                        }
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(boardBadgeShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Forum,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = "实时讨论板",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "已加载 ${allTopics.size} 个话题",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (!discussion.isSingleTopic && onFlowNewTopicClick != null) {
                            Button(
                                onClick = onFlowNewTopicClick,
                                shape = RoundedCornerShape(100.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.heightIn(min = 38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AddComment,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "发起新话题",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                )
                            }
                        }
                    }

                    if (discussion.boardHeaderBlocks.isNotEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            discussion.boardHeaderBlocks.forEach { childBlock ->
                                WikiBlockView(
                                    block = childBlock,
                                    fontScale = fontScale,
                                    revealedHeimuIds = revealedHeimuIds,
                                    onToggleHeimu = onToggleHeimu,
                                    onWikiLinkClick = onWikiLinkClick,
                                    onRedLinkClick = onRedLinkClick,
                                    onExternalLinkClick = onExternalLinkClick,
                                    onFootnoteClick = onFootnoteClick,
                                    onImageClick = onImageClick,
                                    onUserProfileClick = onUserProfileClick
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!discussion.isSingleTopic && allTopics.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(MaterialShapes.SoftBurst.toShape())
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Forum,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Text(
                        text = "当前讨论板还没有话题",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "你可以点击上方「发起新话题」开启本页的第一条讨论。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        allTopics.forEachIndexed { topicIdx, topic ->
            FlowTopicSection(
                topic = topic,
                isSingleTopic = discussion.isSingleTopic,
                defaultExpanded = discussion.isSingleTopic || topicIdx == 0,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick,
                onUserProfileClick = onUserProfileClick,
                onFlowReplyClick = onFlowReplyClick
            )
        }

        // Streaming pagination footer for multi-topic Flow boards
        if (!discussion.isSingleTopic && onLoadMoreTopics != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!loadMoreError.isNullOrBlank()) {
                    Text(
                        text = loadMoreError,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                when {
                    isLoadingMoreTopics -> {
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "正在加载更多话题…",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    hasMoreTopics -> {
                        val loadMoreInteraction = remember { MutableInteractionSource() }
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(100.dp))
                                .expressivePressMotion(loadMoreInteraction, pressedScale = 0.96f)
                                .clickable(
                                    interactionSource = loadMoreInteraction,
                                    indication = ripple(bounded = true),
                                    role = Role.Button,
                                    onClick = onLoadMoreTopics
                                )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (!loadMoreError.isNullOrBlank()) "重试加载更多话题" else "加载更多话题",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                    extraTopics.isNotEmpty() -> {
                        Text(
                            text = "已加载全部历史话题",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowTopicSection(
    topic: FlowTopicItem,
    isSingleTopic: Boolean,
    defaultExpanded: Boolean,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit,
    onUserProfileClick: ((username: String, userId: Int) -> Unit)?,
    onFlowReplyClick: ((topic: FlowTopicItem, replyToPost: FlowPostItem?) -> Unit)?
) {
    val isDark = LocalThbDarkTheme.current
    val reduceMotion = LocalThbReduceMotion.current

    var expanded by remember(topic.topicId, defaultExpanded) { mutableStateOf(defaultExpanded) }
    // 0 = Chronological (earliest first), 1 = Latest first
    var sortMode by remember(topic.topicId) { mutableIntStateOf(0) }

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "flowTopicChevronRotation"
    )

    val isOpen = topic.moderationState == FlowModerationState.OPEN
    val isResolved = topic.moderationState == FlowModerationState.LOCKED_RESOLVED
    val isRestricted = topic.moderationState == FlowModerationState.HIDDEN ||
        topic.moderationState == FlowModerationState.DELETED

    val emblemShape = when (topic.moderationState) {
        FlowModerationState.LOCKED_RESOLVED -> MaterialShapes.Sunny.toShape()
        FlowModerationState.OPEN -> MaterialShapes.Cookie6Sided.toShape()
        FlowModerationState.HIDDEN, FlowModerationState.DELETED -> MaterialShapes.SoftBurst.toShape()
    }

    val accentContainer = when (topic.moderationState) {
        FlowModerationState.LOCKED_RESOLVED -> MaterialTheme.colorScheme.tertiaryContainer
        FlowModerationState.OPEN -> MaterialTheme.colorScheme.primaryContainer
        FlowModerationState.HIDDEN, FlowModerationState.DELETED -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val onAccentContainer = when (topic.moderationState) {
        FlowModerationState.LOCKED_RESOLVED -> MaterialTheme.colorScheme.onTertiaryContainer
        FlowModerationState.OPEN -> MaterialTheme.colorScheme.onPrimaryContainer
        FlowModerationState.HIDDEN, FlowModerationState.DELETED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusLabel = when (topic.moderationState) {
        FlowModerationState.LOCKED_RESOLVED -> "已解决 · 已锁定"
        FlowModerationState.OPEN -> "讨论中"
        FlowModerationState.HIDDEN -> "已隐藏"
        FlowModerationState.DELETED -> "已删除"
    }
    val statusIcon = when (topic.moderationState) {
        FlowModerationState.LOCKED_RESOLVED -> Icons.Rounded.CheckCircle
        FlowModerationState.OPEN -> Icons.Rounded.Forum
        FlowModerationState.HIDDEN, FlowModerationState.DELETED -> Icons.Rounded.VisibilityOff
    }

    val opAuthorName = remember(topic.posts) { topic.posts.firstOrNull()?.authorName }
    val ambientGlowColor = accentContainer.copy(alpha = if (isDark) 0.16f else 0.24f)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Editorial Topic Header Card
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(
                width = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.32f else 0.38f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(ambientGlowColor, Color.Transparent),
                                center = Offset(size.width * 0.12f, size.height * 0.14f),
                                radius = size.width * 0.65f
                            ),
                            center = Offset(size.width * 0.12f, size.height * 0.14f),
                            radius = size.width * 0.65f
                        )
                    }
                    .then(
                        if (!isSingleTopic) {
                            Modifier.clickable(
                                role = Role.Button,
                                onClick = { expanded = !expanded }
                            )
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Top row: organic status emblem + status capsule + optional collapse chevron
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(emblemShape)
                            .background(accentContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = statusLabel,
                            tint = onAccentContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(100.dp),
                                color = accentContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (isResolved) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lock,
                                            contentDescription = null,
                                            tint = onAccentContainer,
                                            modifier = Modifier.size(11.dp)
                                        )
                                    }
                                    Text(
                                        text = statusLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = 0.2.sp
                                        ),
                                        color = onAccentContainer
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(100.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Text(
                                    text = "${topic.replyCount} 条发言",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }

                        if (topic.updatedTimestamp.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "更新于 ${topic.updatedTimestamp}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (!isSingleTopic) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.ExpandMore,
                                    contentDescription = if (expanded) "收起话题" else "展开话题",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .graphicsLayer { rotationZ = chevronRotation }
                                )
                            }
                        }
                    }
                }

                // Editorial Topic Title
                Text(
                    text = topic.title,
                    style = (if (isSingleTopic) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge).copy(
                        fontWeight = FontWeight.Bold,
                        lineHeight = (if (isSingleTopic) 30f else 26f).sp * fontScale.coerceIn(0.9f, 1.25f)
                    ),
                    color = if (isRestricted) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )

                // Optional Moderation Notice
                if (!topic.moderationNotice.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = topic.moderationNotice,
                            style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                // Optional Topic Summary Callout
                if (topic.summaryBlocks.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = if (isDark) 0.34f else 0.48f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "话题摘要",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.4.sp
                                ),
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            topic.summaryBlocks.forEach { summaryBlock ->
                                WikiBlockView(
                                    block = summaryBlock,
                                    fontScale = fontScale,
                                    revealedHeimuIds = revealedHeimuIds,
                                    onToggleHeimu = onToggleHeimu,
                                    onWikiLinkClick = onWikiLinkClick,
                                    onRedLinkClick = onRedLinkClick,
                                    onExternalLinkClick = onExternalLinkClick,
                                    onFootnoteClick = onFootnoteClick,
                                    onImageClick = onImageClick,
                                    onUserProfileClick = onUserProfileClick
                                )
                            }
                        }
                    }
                }

                // Razor-aligned 34dp Utility Bar: Sort Toggle + Reply / Open Topic / History
                val hasSort = topic.posts.size >= 2 && expanded
                val hasReply = isOpen && onFlowReplyClick != null
                val hasTopicJump = !isSingleTopic && !topic.topicPageTarget.isNullOrBlank()
                val hasHistory = !topic.historyUrl.isNullOrBlank()
                if (hasSort || hasReply || hasTopicJump || hasHistory) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasSort) {
                            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                                WikiConnectedModeGroup(
                                    options = listOf("时间正序", "最新优先"),
                                    selectedIndex = sortMode,
                                    onSelect = { sortMode = it },
                                    compact = true
                                )
                            }
                        }
                        if (hasReply) {
                            FlowActionPill(
                                label = "回复话题",
                                icon = Icons.AutoMirrored.Rounded.Reply,
                                emphasized = true,
                                onClick = { onFlowReplyClick?.invoke(topic, null) }
                            )
                        }
                        if (hasTopicJump) {
                            FlowActionPill(
                                label = "打开话题",
                                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                                onClick = { topic.topicPageTarget?.let(onWikiLinkClick) }
                            )
                        }
                        if (hasHistory) {
                            FlowActionPill(
                                label = "修订历史",
                                icon = Icons.Rounded.History,
                                onClick = { topic.historyUrl?.let(onExternalLinkClick) }
                            )
                        }
                    }
                }
            }
        }

        // 2. Threaded Posts List (with MD3E expand/collapse + directional sort transition)
        AnimatedVisibility(
            visible = expanded,
            enter = wikiExpandTransition(),
            exit = wikiCollapseTransition()
        ) {
            if (topic.posts.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "此话题暂无可见发言。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)
                    )
                }
            } else {
                val sortForwardTransform = wikiDirectionalContentTransform(forward = true, slideDistance = 14.dp)
                val sortBackwardTransform = wikiDirectionalContentTransform(forward = false, slideDistance = 14.dp)
                AnimatedContent(
                    targetState = sortMode,
                    transitionSpec = {
                        if (targetState > initialState) sortForwardTransform else sortBackwardTransform
                    },
                    label = "flowTopicSortContent"
                ) { activeSort ->
                    val orderedPosts = remember(topic.posts, activeSort) {
                        val indexed = topic.posts.mapIndexed { idx, post -> idx + 1 to post }
                        if (activeSort == 1) indexed.reversed() else indexed
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        orderedPosts.forEachIndexed { displayIdx, (floorNumber, post) ->
                            FlowPostNode(
                                topic = topic,
                                post = post,
                                floorLabel = "#$floorNumber",
                                isOriginalPoster = opAuthorName != null &&
                                    floorNumber > 1 &&
                                    post.authorName == opAuthorName &&
                                    !post.isAnonymous,
                                canReply = isOpen && onFlowReplyClick != null,
                                depth = 0,
                                parentAuthorName = null,
                                staggerIndex = displayIdx,
                                fontScale = fontScale,
                                revealedHeimuIds = revealedHeimuIds,
                                onToggleHeimu = onToggleHeimu,
                                onWikiLinkClick = onWikiLinkClick,
                                onRedLinkClick = onRedLinkClick,
                                onExternalLinkClick = onExternalLinkClick,
                                onFootnoteClick = onFootnoteClick,
                                onImageClick = onImageClick,
                                onUserProfileClick = onUserProfileClick,
                                onFlowReplyClick = onFlowReplyClick
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowPostNode(
    topic: FlowTopicItem,
    post: FlowPostItem,
    floorLabel: String?,
    isOriginalPoster: Boolean,
    canReply: Boolean,
    depth: Int,
    parentAuthorName: String?,
    staggerIndex: Int,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit,
    onUserProfileClick: ((username: String, userId: Int) -> Unit)?,
    onFlowReplyClick: ((topic: FlowTopicItem, replyToPost: FlowPostItem?) -> Unit)?
) {
    val isDark = LocalThbDarkTheme.current
    val reduceMotion = LocalThbReduceMotion.current
    val density = LocalDensity.current

    // One-shot staggered entrance for first 6 root cards (respects LocalThbReduceMotion)
    val shouldAnimateEntrance = depth == 0 && staggerIndex < 6 && !reduceMotion
    val entranceAlpha = remember(post.postId) { Animatable(if (shouldAnimateEntrance) 0f else 1f) }
    val entranceOffsetPx = remember(post.postId) {
        Animatable(if (shouldAnimateEntrance) with(density) { 12.dp.toPx() } else 0f)
    }

    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    LaunchedEffect(post.postId, shouldAnimateEntrance) {
        if (shouldAnimateEntrance) {
            delay((staggerIndex * 42L).coerceAtMost(210L))
            launch { entranceAlpha.animateTo(1f, animationSpec = effectsSpec) }
            launch { entranceOffsetPx.animateTo(0f, animationSpec = spatialSpec) }
        }
    }

    var showAchievementDesc by remember(post.postId) { mutableStateOf(false) }
    var repliesExpanded by remember(post.postId) { mutableStateOf(true) }
    val repliesChevronRotation by animateFloatAsState(
        targetValue = if (repliesExpanded) 180f else 0f,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "flowRepliesChevron"
    )

    val containerColor = when {
        depth == 0 && !isDark -> MaterialTheme.colorScheme.surfaceContainerLowest
        depth == 0 && isDark -> MaterialTheme.colorScheme.surfaceContainerLow
        depth == 1 -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val cardRadius = if (depth == 0) 22.dp else 18.dp
    val avatarSize = if (depth == 0) 38.dp else 30.dp
    val authorInteraction = remember { MutableInteractionSource() }
    val extractedUserId = remember(post.authorAvatarUrl) { extractThbUserId(post.authorAvatarUrl) }
    val canOpenAuthorProfile = !post.isAnonymous && (onUserProfileClick != null || !post.authorTargetPage.isNullOrBlank())

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = entranceAlpha.value
                translationY = entranceOffsetPx.value
            },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(cardRadius),
            color = containerColor,
            border = BorderStroke(
                width = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.28f else 0.34f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (depth == 0) 16.dp else 14.dp,
                        vertical = if (depth == 0) 14.dp else 12.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Deep-nesting reply hint when visual indentation is capped
                if (depth > 3 && !parentAuthorName.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Reply,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "回复 @$parentAuthorName",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                        )
                    }
                }

                // Author Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Tactile clickable avatar + username -> routes to native UserProfileScreen!
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .expressivePressMotion(authorInteraction, pressedScale = 0.98f)
                            .then(
                                if (canOpenAuthorProfile) {
                                    Modifier.clickable(
                                        interactionSource = authorInteraction,
                                        indication = ripple(bounded = true),
                                        role = Role.Button,
                                        onClick = {
                                            if (onUserProfileClick != null) {
                                                onUserProfileClick(post.authorName, extractedUserId)
                                            } else {
                                                post.authorTargetPage?.let(onWikiLinkClick)
                                            }
                                        }
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FlowAuthorAvatar(
                            avatarUrl = post.authorAvatarUrl,
                            authorName = post.authorName,
                            isAnonymous = post.isAnonymous,
                            size = avatarSize
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                itemVerticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = post.authorName,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (post.isAnonymous) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                if (isOriginalPoster) {
                                    Surface(
                                        shape = RoundedCornerShape(100.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "楼主",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                        )
                                    }
                                }

                                if (!post.authorAchievementTitle.isNullOrBlank()) {
                                    val hasDesc = !post.authorAchievementDesc.isNullOrBlank()
                                    Surface(
                                        shape = RoundedCornerShape(100.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(
                                            alpha = if (showAchievementDesc) 0.95f else 0.62f
                                        ),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(100.dp))
                                            .then(
                                                if (hasDesc) {
                                                    Modifier.clickable { showAchievementDesc = !showAchievementDesc }
                                                } else {
                                                    Modifier
                                                }
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text(
                                                text = post.authorAchievementTitle,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Medium
                                                ),
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (hasDesc) {
                                                Icon(
                                                    imageVector = Icons.Rounded.AutoAwesome,
                                                    contentDescription = "查看头衔说明",
                                                    tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.72f),
                                                    modifier = Modifier.size(10.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (post.timestamp.isNotBlank()) {
                                Text(
                                    text = post.timestamp,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (!floorLabel.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = floorLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                // Interactive Achievement Flavor Text Disclosure
                AnimatedVisibility(
                    visible = showAchievementDesc && !post.authorAchievementDesc.isNullOrBlank(),
                    enter = wikiExpandTransition(),
                    exit = wikiCollapseTransition()
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.36f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(14.dp)
                            )
                            Text(
                                text = post.authorAchievementDesc.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                // Post Body (native WikiBlockView stack or graceful moderation state)
                when {
                    post.bodyBlocks.isNotEmpty() -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            post.bodyBlocks.forEach { childBlock ->
                                WikiBlockView(
                                    block = childBlock,
                                    fontScale = fontScale,
                                    revealedHeimuIds = revealedHeimuIds,
                                    onToggleHeimu = onToggleHeimu,
                                    onWikiLinkClick = onWikiLinkClick,
                                    onRedLinkClick = onRedLinkClick,
                                    onExternalLinkClick = onExternalLinkClick,
                                    onFootnoteClick = onFootnoteClick,
                                    onImageClick = onImageClick,
                                    onUserProfileClick = onUserProfileClick
                                )
                            }
                        }
                    }
                    post.isModerated -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VisibilityOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = post.moderationNote ?: "该发言已被版务隐藏或移除。",
                                    style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Footer Action Bar: Collapsible Replies Toggle + Per-Post Reply Button
                val showRepliesToggle = post.replies.isNotEmpty()
                val showPostReply = canReply && !post.isModerated
                if (showRepliesToggle || showPostReply) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showRepliesToggle) {
                            val totalNested = remember(post.replies) { countNestedReplies(post.replies) }
                            Surface(
                                shape = RoundedCornerShape(100.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(100.dp))
                                    .clickable(role = Role.Button) { repliesExpanded = !repliesExpanded }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Reply,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (repliesExpanded) "收起 $totalNested 条回复" else "展开 $totalNested 条回复",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .size(15.dp)
                                            .graphicsLayer { rotationZ = repliesChevronRotation }
                                    )
                                }
                            }
                        } else {
                            Spacer(modifier = Modifier.width(1.dp))
                        }

                        if (showPostReply) {
                            val replyInteraction = remember { MutableInteractionSource() }
                            Surface(
                                shape = RoundedCornerShape(100.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(100.dp))
                                    .expressivePressMotion(replyInteraction, pressedScale = 0.95f)
                                    .clickable(
                                        interactionSource = replyInteraction,
                                        indication = ripple(bounded = true),
                                        role = Role.Button,
                                        onClick = { onFlowReplyClick?.invoke(topic, post) }
                                    )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Reply,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "回复",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Nested Replies Branch with Curved Thread Guide Rail
        if (post.replies.isNotEmpty()) {
            val shouldIndent = depth < 3
            val railColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.52f else 0.62f)
            AnimatedVisibility(
                visible = repliesExpanded,
                enter = wikiExpandTransition(),
                exit = wikiCollapseTransition()
            ) {
                // Draw the curved thread guide rail via drawBehind instead of Row(IntrinsicSize.Min)
                // so nested WikiBlockView trees containing SubcomposeLayout never crash on intrinsic queries.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (shouldIndent) {
                                Modifier
                                    .drawBehind {
                                        val railWidthPx = 18.dp.toPx()
                                        val x = railWidthPx * 0.45f
                                        val strokePx = 1.5.dp.toPx()
                                        val radiusPx = 7.dp.toPx()
                                        val endY = (size.height - 14.dp.toPx()).coerceAtLeast(radiusPx)
                                        val path = Path().apply {
                                            moveTo(x, 0f)
                                            lineTo(x, endY - radiusPx)
                                            quadraticTo(x, endY, x + radiusPx, endY)
                                            lineTo(railWidthPx, endY)
                                        }
                                        drawPath(
                                            path = path,
                                            color = railColor,
                                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                                        )
                                    }
                                    .padding(start = 18.dp)
                            } else {
                                Modifier
                            }
                        ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    post.replies.forEachIndexed { rIdx, childReply ->
                        FlowPostNode(
                            topic = topic,
                            post = childReply,
                            floorLabel = null,
                            isOriginalPoster = false,
                            canReply = canReply,
                            depth = depth + 1,
                            parentAuthorName = post.authorName,
                            staggerIndex = rIdx,
                            fontScale = fontScale,
                            revealedHeimuIds = revealedHeimuIds,
                            onToggleHeimu = onToggleHeimu,
                            onWikiLinkClick = onWikiLinkClick,
                            onRedLinkClick = onRedLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onFootnoteClick = onFootnoteClick,
                            onImageClick = onImageClick,
                            onUserProfileClick = onUserProfileClick,
                            onFlowReplyClick = onFlowReplyClick
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FlowAuthorAvatar(
    avatarUrl: String?,
    authorName: String,
    isAnonymous: Boolean,
    size: Dp
) {
    val context = LocalContext.current
    val avatarShape = if (isAnonymous) CircleShape else MaterialShapes.Cookie9Sided.toShape()
    val monogram = remember(authorName) {
        authorName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(avatarShape)
            .background(
                if (isAnonymous) {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                } else {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (!avatarUrl.isNullOrBlank() && !isAnonymous) {
            val request = remember(avatarUrl, context) {
                ImageRequest.Builder(context)
                    .data(avatarUrl)
                    .size(96, 96)
                    .precision(Precision.INEXACT)
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = "$authorName 的头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size)
                    .clip(avatarShape)
            )
        } else if (isAnonymous) {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(size * 0.54f)
            )
        } else {
            Text(
                text = monogram,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun FlowActionPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    emphasized: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor = if (emphasized) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fgColor = if (emphasized) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(100.dp),
        color = bgColor,
        modifier = Modifier
            .heightIn(min = 34.dp)
            .clip(RoundedCornerShape(100.dp))
            .expressivePressMotion(interactionSource, pressedScale = 0.96f)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = fgColor,
                maxLines = 1
            )
        }
    }
}

/**
 * Material 3 Expressive bottom sheet for replying to a StructuredDiscussions (`Extension:Flow`)
 * topic or specific post, or starting a new topic on a Flow board.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlowDiscussionComposerSheet(
    isNewTopic: Boolean,
    targetSubtitle: String,
    topicTitleDraft: String,
    onTopicTitleChange: (String) -> Unit,
    bodyDraft: String,
    onBodyChange: (String) -> Unit,
    isSubmitting: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val badgeShape = MaterialShapes.Cookie6Sided.toShape()
    val canSubmit = !isSubmitting &&
        bodyDraft.trim().isNotEmpty() &&
        (!isNewTopic || topicTitleDraft.trim().isNotEmpty())

    ModalBottomSheet(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(badgeShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isNewTopic) Icons.Rounded.AddComment else Icons.AutoMirrored.Rounded.Reply,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isNewTopic) "发起新话题" else "参与讨论回复",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = targetSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            AnimatedVisibility(
                visible = !errorMessage.isNullOrBlank(),
                enter = wikiExpandTransition(),
                exit = wikiCollapseTransition()
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            if (isNewTopic) {
                OutlinedTextField(
                    value = topicTitleDraft,
                    onValueChange = onTopicTitleChange,
                    enabled = !isSubmitting,
                    singleLine = true,
                    label = { Text("话题标题") },
                    placeholder = { Text("简明概括要讨论的问题或建议…") },
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = bodyDraft,
                onValueChange = onBodyChange,
                enabled = !isSubmitting,
                minLines = 4,
                maxLines = 8,
                label = { Text(if (isNewTopic) "正文内容（支持 Wikitext）" else "回复内容（支持 Wikitext）") },
                placeholder = { Text("输入你的想法、补充信息或 Wikitext 链接…") },
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isSubmitting
                ) {
                    Text("取消")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onSubmit,
                    enabled = canSubmit,
                    shape = RoundedCornerShape(100.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("发布中…")
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isNewTopic) "发布话题" else "发送回复")
                    }
                }
            }
        }
    }
}

private fun countNestedReplies(replies: List<FlowPostItem>): Int {
    var count = 0
    for (r in replies) {
        count += 1 + countNestedReplies(r.replies)
    }
    return count
}
