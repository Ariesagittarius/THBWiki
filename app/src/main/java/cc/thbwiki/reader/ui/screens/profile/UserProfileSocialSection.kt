package cc.thbwiki.reader.ui.screens.profile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Interests
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.UserProfileInfoField
import cc.thbwiki.reader.data.model.UserSocialActivityItem
import cc.thbwiki.reader.data.model.UserSocialActivityKind
import cc.thbwiki.reader.data.model.UserSocialRelationItem
import cc.thbwiki.reader.ui.components.ExpressiveExternalLinkChipGroup
import cc.thbwiki.reader.ui.components.ExternalLinkExtractor
import cc.thbwiki.reader.ui.components.TouhouSparkleIcon
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.components.wikiCollapseTransition
import cc.thbwiki.reader.ui.components.wikiExpandTransition
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage
import coil.request.ImageRequest

/**
 * ① Horizontal scrolling MD3E friends avatar capsule wall.
 * Clicking any friend capsule navigates straight to that user's profile screen.
 */
@Composable
internal fun UserFriendsCarouselSection(
    friends: List<UserSocialRelationItem>,
    totalCount: Int?,
    viewAllUrl: String?,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onOpenExternalUrl: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TouhouSparkleIcon(size = 12.dp, color = MaterialTheme.colorScheme.primary)
                Text(
                    text = "好友",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val badgeCount = totalCount ?: friends.size
                if (badgeCount > 0) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f)
                    ) {
                        Text(
                            text = "$badgeCount",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            if (!viewAllUrl.isNullOrBlank()) {
                val allInteraction = remember(viewAllUrl) { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = allInteraction,
                            indication = ripple(bounded = true),
                            role = Role.Button,
                            onClick = { onOpenExternalUrl(viewAllUrl) }
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "查看全部",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }

        val friendContext = LocalContext.current
        val friendAvatarShape = MaterialShapes.Cookie9Sided.toShape()
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(
                items = friends,
                key = { idx, friend -> "friend_${idx}_${friend.username}" }
            ) { _, friend ->
                val capsuleInteraction = remember(friend.username) { MutableInteractionSource() }
                val friendAvatarRequest = remember(friendContext, friend.avatarUrl) {
                    ImageRequest.Builder(friendContext)
                        .data(friend.avatarUrl)
                        .size(112, 112)
                        .build()
                }
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .expressivePressMotion(capsuleInteraction, pressedScale = 0.95f)
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(
                            interactionSource = capsuleInteraction,
                            indication = ripple(bounded = true),
                            role = Role.Button,
                            onClickLabel = "查看好友 ${friend.username} 的主页",
                            onClick = { onOpenUserProfile(friend.username, friend.userId) }
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(start = 7.dp, end = 13.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(friendAvatarShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = friend.username.take(1).uppercase(),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            AsyncImage(
                                model = friendAvatarRequest,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Text(
                            text = friend.username,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 132.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * ② About Me & Basic Info Monograph Card + Collapsible MD3E Interest Drawer
 * (defaults collapsed with a 2-item preview and expands with spring motion to avoid form walls).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UserBioAndInterestsSection(
    aboutMe: String?,
    personalInfo: List<UserProfileInfoField>,
    interestFields: List<UserProfileInfoField>,
    onWikiLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit
) {
    val reduceMotion = LocalThbReduceMotion.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!aboutMe.isNullOrBlank() || personalInfo.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TouhouSparkleIcon(size = 12.dp, color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = "个人简介",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (!aboutMe.isNullOrBlank()) {
                        val accentColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                        Text(
                            text = aboutMe,
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .drawBehind {
                                    drawLine(
                                        color = accentColor,
                                        start = Offset(0f, 4.dp.toPx()),
                                        end = Offset(0f, size.height - 4.dp.toPx()),
                                        strokeWidth = 2.5.dp.toPx()
                                    )
                                }
                                .padding(start = 12.dp)
                        )
                    }

                    if (personalInfo.isNotEmpty()) {
                        val hasExternalLink: (UserProfileInfoField) -> Boolean = { f ->
                            !f.linkUrl.isNullOrBlank() ||
                                f.value.contains("http://", ignoreCase = true) ||
                                f.value.contains("https://", ignoreCase = true)
                        }
                        val shortPills = personalInfo.filter {
                            !hasExternalLink(it) && !it.value.contains('\n') && it.value.length <= 24
                        }
                        val detailedRows = personalInfo.filter {
                            hasExternalLink(it) || it.value.contains('\n') || it.value.length > 24
                        }

                        if (shortPills.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                shortPills.forEach { field ->
                                    val clickable = !field.wikiTarget.isNullOrBlank() || !field.linkUrl.isNullOrBlank()
                                    val pillInteraction = remember(field.label, field.value) { MutableInteractionSource() }
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier.then(
                                            if (clickable) {
                                                Modifier
                                                    .expressivePressMotion(pillInteraction, pressedScale = 0.96f)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable(
                                                        interactionSource = pillInteraction,
                                                        indication = ripple(bounded = true),
                                                        role = Role.Button,
                                                        onClick = {
                                                            when {
                                                                !field.wikiTarget.isNullOrBlank() -> onWikiLinkClick(field.wikiTarget)
                                                                !field.linkUrl.isNullOrBlank() -> onExternalLinkClick(field.linkUrl)
                                                            }
                                                        }
                                                    )
                                            } else {
                                                Modifier
                                            }
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Text(
                                                text = field.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = field.value,
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = if (clickable) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (detailedRows.isNotEmpty()) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                detailedRows.forEach { field ->
                                    ProfileKeyValueLine(
                                        field = field,
                                        onWikiLinkClick = onWikiLinkClick,
                                        onExternalLinkClick = onExternalLinkClick
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Collapsible MD3E Interest Drawer (defaults collapsed with 2-item preview)
        if (interestFields.isNotEmpty()) {
            var expanded by rememberSaveable(interestFields.size) { mutableStateOf(false) }
            val chevronAngle by animateFloatAsState(
                targetValue = if (expanded) 180f else 0f,
                animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "interestDrawerChevron"
            )
            val headerInteraction = remember { MutableInteractionSource() }

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .clickable(
                                interactionSource = headerInteraction,
                                indication = ripple(bounded = true),
                                role = Role.Button,
                                onClickLabel = if (expanded) "收起兴趣档案" else "展开兴趣档案",
                                onClick = { expanded = !expanded }
                            )
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        Surface(
                            shape = MaterialShapes.Clover4Leaf.toShape(),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Interests,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Text(
                                    text = "兴趣档案",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Text(
                                        text = "${interestFields.size} 项",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            if (!expanded) {
                                val previewLine = interestFields.take(2).joinToString(" · ") { f ->
                                    "${f.label}：${f.value.replace('\n', ' ')}"
                                }
                                Text(
                                    text = previewLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(20.dp)
                                .rotate(chevronAngle)
                        )
                    }

                    AnimatedVisibility(
                        visible = expanded,
                        enter = wikiExpandTransition(),
                        exit = wikiCollapseTransition()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, end = 18.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HorizontalDivider(
                                thickness = 0.6.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                            interestFields.forEachIndexed { idx, field ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        thickness = 0.5.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                    )
                                }
                                ProfileKeyValueLine(
                                    field = field,
                                    onWikiLinkClick = onWikiLinkClick,
                                    onExternalLinkClick = onExternalLinkClick
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileKeyValueLine(
    field: UserProfileInfoField,
    onWikiLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit
) {
    val linkExtract = remember(field.value, field.linkUrl) {
        ExternalLinkExtractor.extractFromValues(
            values = listOf(field.value),
            fallbackUrl = field.linkUrl
        )
    }

    if (linkExtract.hasLinks && field.wikiTarget.isNullOrBlank()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = field.label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            if (linkExtract.remainingText.isNotBlank()) {
                Text(
                    text = linkExtract.remainingText,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            ExpressiveExternalLinkChipGroup(
                links = linkExtract.links,
                onExternalLinkClick = onExternalLinkClick,
                onWikiLinkClick = onWikiLinkClick
            )
        }
        return
    }

    val clickable = !field.wikiTarget.isNullOrBlank() || !field.linkUrl.isNullOrBlank()
    val interaction = remember(field.label, field.value) { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (clickable) {
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(
                            interactionSource = interaction,
                            indication = ripple(bounded = true),
                            role = Role.Button,
                            onClick = {
                                when {
                                    !field.wikiTarget.isNullOrBlank() -> onWikiLinkClick(field.wikiTarget)
                                    !field.linkUrl.isNullOrBlank() -> onExternalLinkClick(field.linkUrl)
                                }
                            }
                        )
                        .padding(vertical = 2.dp)
                } else {
                    Modifier
                }
            ),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = field.label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            if (!field.linkUrl.isNullOrBlank()) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.78f),
                    modifier = Modifier.size(12.dp)
                )
            }
        }
        Text(
            text = field.value,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * ④-A Compact recent social activities feed rendered with official MD3E [SegmentedListItem].
 */
@Composable
internal fun UserRecentSocialActivitiesSection(
    activities: List<UserSocialActivityItem>,
    onOpenUserProfile: (String) -> Unit
) {
    var showAll by rememberSaveable(activities.size) { mutableStateOf(false) }
    val previewLimit = 4
    val visibleItems = if (showAll || activities.size <= previewLimit) activities else activities.take(previewLimit)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TouhouSparkleIcon(size = 12.dp, color = MaterialTheme.colorScheme.primary)
                Text(
                    text = "近期社交动态",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (activities.size > previewLimit) {
                Text(
                    text = if (showAll) "收起" else "展开全部 (${activities.size})",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { showAll = !showAll }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            visibleItems.forEachIndexed { index, item ->
                val (icon, container, tint) = when (item.kind) {
                    UserSocialActivityKind.FRIEND -> Triple(
                        Icons.Rounded.PersonAdd,
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    UserSocialActivityKind.FOE -> Triple(
                        Icons.Rounded.Bolt,
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                        MaterialTheme.colorScheme.onErrorContainer
                    )
                    UserSocialActivityKind.GIFT -> Triple(
                        Icons.Rounded.CardGiftcard,
                        MaterialTheme.colorScheme.tertiaryContainer,
                        MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    UserSocialActivityKind.EDIT -> Triple(
                        Icons.Rounded.EditNote,
                        MaterialTheme.colorScheme.secondaryContainer,
                        MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    UserSocialActivityKind.COMMENT -> Triple(
                        Icons.Rounded.Forum,
                        MaterialTheme.colorScheme.secondaryContainer,
                        MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    else -> Triple(
                        Icons.Rounded.Group,
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val canOpenUser = !item.targetUsername.isNullOrBlank()
                val rowInteraction = remember(item.summary, item.relativeTime, index) { MutableInteractionSource() }
                SegmentedListItem(
                    onClick = {
                        item.targetUsername?.let(onOpenUserProfile)
                    },
                    enabled = canOpenUser,
                    shapes = ListItemDefaults.segmentedShapes(index = index, count = visibleItems.size),
                    colors = ListItemDefaults.segmentedColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    interactionSource = rowInteraction,
                    modifier = if (canOpenUser) {
                        Modifier.expressivePressMotion(rowInteraction, pressedScale = 0.985f)
                    } else {
                        Modifier
                    },
                    leadingContent = {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(MaterialShapes.Cookie6Sided.toShape())
                                .background(container),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    },
                    supportingContent = if (!item.detailText.isNullOrBlank() || item.relativeTime.isNotBlank()) {
                        {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                if (!item.detailText.isNullOrBlank()) {
                                    val detailDisplay = if (item.kind == UserSocialActivityKind.GIFT) {
                                        "礼物：${item.detailText}"
                                    } else {
                                        item.detailText
                                    }
                                    Text(
                                        text = detailDisplay,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (item.kind == UserSocialActivityKind.GIFT) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            }
                                        ),
                                        color = if (item.kind == UserSocialActivityKind.GIFT) {
                                            MaterialTheme.colorScheme.tertiary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (item.relativeTime.isNotBlank()) {
                                    Text(
                                        text = item.relativeTime,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else null,
                    trailingContent = if (canOpenUser) {
                        {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null,
                    content = {
                        Text(
                            text = item.summary,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }
    }
}
