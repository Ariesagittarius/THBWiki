package cc.thbwiki.reader.ui.screens.profile

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.HistoryEdu
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.UserPageContentState
import cc.thbwiki.reader.data.model.UserProfileFormatters
import cc.thbwiki.reader.data.model.UserSocialProfileData
import cc.thbwiki.reader.data.model.WikiUserAccountKind
import cc.thbwiki.reader.data.model.WikiUserInfo
import cc.thbwiki.reader.ui.components.ExpressiveCategoryChip
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.TouhouSparkleIcon
import cc.thbwiki.reader.ui.components.TouhouStarSectionHeader
import cc.thbwiki.reader.ui.components.WikiBlockView
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UserIntroPageSection(
    userInfo: WikiUserInfo,
    pageState: UserPageContentState,
    userWikiPageTitle: String?,
    onDemandUserWikiState: UserPageContentState?,
    isUserWikiExpanded: Boolean,
    isLoadingUserWiki: Boolean,
    socialProfile: UserSocialProfileData?,
    isLoadingExtras: Boolean,
    userPageId: Int,
    visitorPopularComments: List<FlowThreadComment>,
    visitorLatestComments: List<FlowThreadComment>,
    visitorCommentsLoaded: Boolean,
    isLoadingVisitorComments: Boolean,
    contributionCount: Int,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onOpenAsArticle: (String) -> Unit,
    onLoadUserWiki: () -> Unit,
    onRetryUserWiki: () -> Unit,
    onCollapseUserWiki: () -> Unit,
    onOpenVisitorComments: () -> Unit,
    onSwitchToContributions: () -> Unit,
    onOpenTalkPage: () -> Unit,
    onRetry: () -> Unit
) {
    val loadedFallbackPage = (pageState as? UserPageContentState.Loaded)?.takeIf { it.hasRenderableContent }
    val hasUserWikiEntry = !userWikiPageTitle.isNullOrBlank()
    val hasSocialContent = socialProfile?.hasSocialContent == true
    val showVisitorEntry = userPageId > 0 && userInfo.accountKind == WikiUserAccountKind.REGISTERED

    if (pageState is UserPageContentState.Loading && !hasSocialContent && !hasUserWikiEntry) {
        ExpressiveLoadingView(message = "正在排版用户介绍页…", contained = false)
        return
    }

    if (isLoadingExtras && loadedFallbackPage == null && !hasSocialContent && !hasUserWikiEntry) {
        ExpressiveLoadingView(message = "正在加载社交档案…", contained = false)
        return
    }

    if (!hasSocialContent && loadedFallbackPage == null && !hasUserWikiEntry && !showVisitorEntry) {
        when (pageState) {
            is UserPageContentState.Error -> {
                UserProfileErrorState(
                    errorText = pageState.message,
                    onRetry = onRetry
                )
            }
            else -> {
                UserPageEmptyCard(
                    userInfo = userInfo,
                    contributionCount = contributionCount,
                    onSwitchToContributions = onSwitchToContributions,
                    onOpenTalkPage = onOpenTalkPage
                )
            }
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // ① Horizontal scrolling friends avatar capsule wall (only when friends exist)
        if (socialProfile != null && socialProfile.friends.isNotEmpty()) {
            UserFriendsCarouselSection(
                friends = socialProfile.friends,
                totalCount = socialProfile.totalFriendsCount,
                viewAllUrl = socialProfile.friendsAllUrl,
                onOpenUserProfile = onOpenUserProfile,
                onOpenExternalUrl = onExternalLinkClick
            )
        }

        // ② About Me & Basic Info Card + Collapsible MD3E Interest Drawer
        if (socialProfile != null &&
            (!socialProfile.aboutMe.isNullOrBlank() ||
                socialProfile.personalInfo.isNotEmpty() ||
                socialProfile.interestFields.isNotEmpty())
        ) {
            UserBioAndInterestsSection(
                aboutMe = socialProfile.aboutMe,
                personalInfo = socialProfile.personalInfo,
                interestFields = socialProfile.interestFields,
                onWikiLinkClick = onWikiLinkClick,
                onExternalLinkClick = onExternalLinkClick
            )
        }

        // ③ On-demand `用户Wiki:` section (deferred until explicit click) or fallback `用户:` page
        if (hasUserWikiEntry) {
            val rawWikiTitle = userWikiPageTitle.orEmpty()
            val shortWikiTitle = rawWikiTitle
                .removePrefix("用户Wiki:")
                .removePrefix("UserWiki:")
                .ifBlank { userInfo.username }

            if (!isUserWikiExpanded) {
                UserWikiOnDemandCard(
                    displayName = shortWikiTitle,
                    isAlreadyCached = onDemandUserWikiState is UserPageContentState.Loaded,
                    onLoadInline = onLoadUserWiki,
                    onOpenAsArticle = { onOpenAsArticle(rawWikiTitle) }
                )
            } else {
                when (val wikiState = onDemandUserWikiState) {
                    null, is UserPageContentState.Loading -> {
                        UserWikiOnDemandStatusCard(
                            displayName = shortWikiTitle,
                            isLoading = true,
                            statusText = "正在加载用户Wiki…",
                            onRetry = null,
                            onCollapse = onCollapseUserWiki,
                            onOpenAsArticle = { onOpenAsArticle(rawWikiTitle) }
                        )
                    }
                    is UserPageContentState.Error -> {
                        UserWikiOnDemandStatusCard(
                            displayName = shortWikiTitle,
                            isLoading = false,
                            statusText = wikiState.message.ifBlank { "加载用户Wiki失败" },
                            onRetry = onRetryUserWiki,
                            onCollapse = onCollapseUserWiki,
                            onOpenAsArticle = { onOpenAsArticle(rawWikiTitle) }
                        )
                    }
                    is UserPageContentState.NotCreated -> {
                        UserWikiOnDemandStatusCard(
                            displayName = shortWikiTitle,
                            isLoading = false,
                            statusText = "该用户Wiki暂无可展示的正文内容",
                            onRetry = null,
                            onCollapse = onCollapseUserWiki,
                            onOpenAsArticle = { onOpenAsArticle(rawWikiTitle) }
                        )
                    }
                    is UserPageContentState.Loaded -> {
                        if (wikiState.hasRenderableContent) {
                            UserWikiInlineContentBlock(
                                loadedPage = wikiState,
                                isUserWikiNs = true,
                                fontScale = fontScale,
                                revealedHeimuIds = revealedHeimuIds,
                                onToggleHeimu = onToggleHeimu,
                                onWikiLinkClick = onWikiLinkClick,
                                onRedLinkClick = onRedLinkClick,
                                onExternalLinkClick = onExternalLinkClick,
                                onFootnoteClick = onFootnoteClick,
                                onImageClick = onImageClick,
                                onCollapse = onCollapseUserWiki,
                                onOpenAsArticle = onOpenAsArticle
                            )
                        } else {
                            UserWikiOnDemandStatusCard(
                                displayName = shortWikiTitle,
                                isLoading = false,
                                statusText = "该用户Wiki暂无可展示的正文内容",
                                onRetry = null,
                                onCollapse = onCollapseUserWiki,
                                onOpenAsArticle = { onOpenAsArticle(rawWikiTitle) }
                            )
                        }
                    }
                }
            }
        } else if (loadedFallbackPage != null) {
            UserWikiInlineContentBlock(
                loadedPage = loadedFallbackPage,
                isUserWikiNs = false,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick,
                onCollapse = null,
                onOpenAsArticle = onOpenAsArticle
            )
        } else if (!hasSocialContent) {
            // Only show blank-folio card when both SocialProfile and Wiki pages are empty
            UserPageEmptyCard(
                userInfo = userInfo,
                contributionCount = contributionCount,
                onSwitchToContributions = onSwitchToContributions,
                onOpenTalkPage = onOpenTalkPage
            )
        }

        // ④ Compact recent social activities + FlowThread visitor comments entry
        if (socialProfile != null && socialProfile.recentActivities.isNotEmpty()) {
            UserRecentSocialActivitiesSection(
                activities = socialProfile.recentActivities,
                onOpenUserProfile = { targetName -> onOpenUserProfile(targetName, 0) }
            )
        }

        if (showVisitorEntry) {
            UserVisitorCommentsEntryCard(
                ownerUsername = userInfo.username,
                popularComments = visitorPopularComments,
                latestComments = visitorLatestComments,
                commentsLoaded = visitorCommentsLoaded,
                isLoading = isLoadingVisitorComments,
                onClick = onOpenVisitorComments
            )
        }
    }
}

/**
 * Lightweight on-demand entry card for `用户Wiki:<name>`.
 * Avoids fetching, parsing, and composing large custom wiki markup until the user explicitly taps.
 */
@Composable
private fun UserWikiOnDemandCard(
    displayName: String,
    isAlreadyCached: Boolean,
    onLoadInline: () -> Unit,
    onOpenAsArticle: () -> Unit
) {
    val openArticleInteraction = remember(displayName) { MutableInteractionSource() }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = MaterialShapes.Cookie6Sided.toShape(),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "用户Wiki · $displayName",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isAlreadyCached) "已缓存" else "按需加载",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onLoadInline,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (isAlreadyCached) "展开用户Wiki" else "加载用户Wiki",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .expressivePressMotion(openArticleInteraction, pressedScale = 0.96f)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = openArticleInteraction,
                            indication = ripple(bounded = true),
                            role = Role.Button,
                            onClickLabel = "以独立词条打开",
                            onClick = onOpenAsArticle
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "独立词条打开",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UserWikiOnDemandStatusCard(
    displayName: String,
    isLoading: Boolean,
    statusText: String,
    onRetry: (() -> Unit)?,
    onCollapse: () -> Unit,
    onOpenAsArticle: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    TouhouSparkleIcon(size = 13.dp, color = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "用户Wiki · $displayName",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(
                    onClick = onCollapse,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "收起",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isLoading) {
                    LoadingIndicator(modifier = Modifier.size(22.dp))
                } else {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            }

            if (!isLoading) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onRetry != null) {
                        FilledTonalButton(
                            onClick = onRetry,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "重试",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                    TextButton(
                        onClick = onOpenAsArticle,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "以独立词条打开",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UserWikiInlineContentBlock(
    loadedPage: UserPageContentState.Loaded,
    isUserWikiNs: Boolean,
    fontScale: Float,
    revealedHeimuIds: Set<String>,
    onToggleHeimu: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRedLinkClick: (String) -> Unit,
    onExternalLinkClick: (String) -> Unit,
    onFootnoteClick: (String) -> Unit,
    onImageClick: (GalleryImage) -> Unit,
    onCollapse: (() -> Unit)?,
    onOpenAsArticle: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                TouhouSparkleIcon(size = 13.dp, color = MaterialTheme.colorScheme.primary)
                Text(
                    text = if (isUserWikiNs) {
                        "用户Wiki · ${loadedPage.displayTitle.removePrefix("用户Wiki:").removePrefix("UserWiki:")}"
                    } else {
                        "个人介绍页 · ${loadedPage.displayTitle}"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (onCollapse != null) {
                val collapseInteraction = remember(loadedPage.pageTitle) { MutableInteractionSource() }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .expressivePressMotion(collapseInteraction, pressedScale = 0.95f)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = collapseInteraction,
                            indication = ripple(bounded = true),
                            role = Role.Button,
                            onClickLabel = "收起用户Wiki",
                            onClick = onCollapse
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ExpandLess,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "收起",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            val openArticleInteraction = remember(loadedPage.pageTitle) { MutableInteractionSource() }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .expressivePressMotion(openArticleInteraction, pressedScale = 0.95f)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = openArticleInteraction,
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClickLabel = "以独立词条打开",
                        onClick = { onOpenAsArticle(loadedPage.pageTitle) }
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (onCollapse != null) "独立打开" else "以独立词条打开",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        loadedPage.leadBlocks.forEach { block ->
            WikiBlockView(
                block = block,
                fontScale = fontScale,
                revealedHeimuIds = revealedHeimuIds,
                onToggleHeimu = onToggleHeimu,
                onWikiLinkClick = onWikiLinkClick,
                onRedLinkClick = onRedLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onFootnoteClick = onFootnoteClick,
                onImageClick = onImageClick
            )
        }

        loadedPage.sections.forEach { parsedSec ->
            if (parsedSec.section.title.isNotBlank()) {
                TouhouStarSectionHeader(
                    title = parsedSec.section.title,
                    titleSpans = parsedSec.section.titleSpans
                )
            }
            parsedSec.blocks.forEach { block ->
                WikiBlockView(
                    block = block,
                    fontScale = fontScale,
                    revealedHeimuIds = revealedHeimuIds,
                    onToggleHeimu = onToggleHeimu,
                    onWikiLinkClick = onWikiLinkClick,
                    onRedLinkClick = onRedLinkClick,
                    onExternalLinkClick = onExternalLinkClick,
                    onFootnoteClick = onFootnoteClick,
                    onImageClick = onImageClick
                )
            }
        }

        if (loadedPage.categories.isNotEmpty()) {
            HorizontalDivider(
                thickness = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                modifier = Modifier.padding(top = 10.dp)
            )
            Text(
                text = "用户页分类",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                loadedPage.categories.forEachIndexed { idx, cat ->
                    ExpressiveCategoryChip(
                        label = cat,
                        useSecondary = idx % 2 == 0,
                        onClick = { onWikiLinkClick("分类:$cat") }
                    )
                }
            }
        }
    }
}

/**
 * Warm, editorial empty-folio state when `用户:<name>` has not been created yet.
 */
@Composable
private fun UserPageEmptyCard(
    userInfo: WikiUserInfo,
    contributionCount: Int,
    onSwitchToContributions: () -> Unit,
    onOpenTalkPage: () -> Unit
) {
    val isDark = LocalThbDarkTheme.current
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary

    val (eyebrow, title, description, icon) = when (userInfo.accountKind) {
        WikiUserAccountKind.IP_ADDRESS -> ProfileQuadruple(
            "IP 访客档案",
            "未登录旅人 · 暂无用户页",
            "该评论或编辑来自 IP 地址「${userInfo.username}」，未绑定注册用户页。你可以切换到「最近编辑」浏览公开修订记录。",
            Icons.Rounded.Public
        )
        WikiUserAccountKind.MISSING -> ProfileQuadruple(
            "档案未检索到",
            "尚未找到该用户的介绍页",
            "THBWiki 服务器未返回「${userInfo.username}」的个人介绍页，该账号可能尚未创建用户页或已完成更名。",
            Icons.Rounded.PersonOutline
        )
        else -> {
            val editFootprint = userInfo.editCount?.takeIf { it > 0 }?.let {
                "不过 Ta 已在幻想乡留下 ${UserProfileFormatters.formatEditCount(it)} 次修订足迹，"
            }.orEmpty()
            ProfileQuadruple(
                "用户页留白",
                "这一页仍留白待墨",
                "${userInfo.username} 尚未撰写「用户:${userInfo.username}」介绍页。${editFootprint}不妨翻阅 Ta 的最近编辑或前往讨论页看看。",
                Icons.Rounded.AutoAwesome
            )
        }
    }

    val outerShape = when (userInfo.accountKind) {
        WikiUserAccountKind.IP_ADDRESS -> MaterialShapes.Clover4Leaf.toShape()
        WikiUserAccountKind.MISSING -> MaterialShapes.Ghostish.toShape()
        else -> MaterialShapes.Flower.toShape()
    }

    Surface(
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val c = Offset(size.width * 0.5f, 76.dp.toPx())
                drawCircle(
                    color = primary.copy(alpha = if (isDark) 0.08f else 0.06f),
                    radius = 74.dp.toPx(),
                    center = c,
                    style = Stroke(width = 1.dp.toPx())
                )
                drawCircle(
                    color = tertiary.copy(alpha = if (isDark) 0.08f else 0.06f),
                    radius = 104.dp.toPx(),
                    center = c,
                    style = Stroke(width = 1.dp.toPx())
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 26.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier.size(84.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(MaterialShapes.SoftBurst.toShape())
                            .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f))
                    )
                    Surface(
                        shape = outerShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(62.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    TouhouSparkleIcon(
                        size = 13.dp,
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                    )
                }

                Text(
                    text = eyebrow,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp
                    ),
                    color = MaterialTheme.colorScheme.primary
                )

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (contributionCount > 0) {
                        FilledTonalButton(
                            onClick = onSwitchToContributions,
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.HistoryEdu,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text("查看最近编辑 ($contributionCount)")
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onOpenTalkPage,
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Forum,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text("前往用户讨论页")
                        }
                    }
                }
            }
        }
    }
}
