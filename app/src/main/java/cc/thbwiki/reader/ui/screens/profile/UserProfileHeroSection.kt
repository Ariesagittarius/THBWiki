package cc.thbwiki.reader.ui.screens.profile

import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.HistoryEdu
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilledTonalToggleButtonDefaults
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.model.LoadedUserProfile
import cc.thbwiki.reader.data.model.UserAchievementInfo
import cc.thbwiki.reader.data.model.UserGroupTier
import cc.thbwiki.reader.data.model.UserProfileFormatters
import cc.thbwiki.reader.data.model.WikiUserAccountKind
import cc.thbwiki.reader.data.model.WikiUserGroupBadge
import cc.thbwiki.reader.data.model.WikiUserInfo
import cc.thbwiki.reader.ui.components.TouhouSparkleIcon
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.components.safeNormalizedFraction
import cc.thbwiki.reader.ui.components.wikiCollapseTransition
import cc.thbwiki.reader.ui.components.wikiExpandTransition
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThbAdaptiveMetrics
import coil.compose.AsyncImage
import coil.request.ImageRequest

internal data class ProfileQuadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)

internal fun buildTopBarSubtitle(
    userInfo: WikiUserInfo,
    profile: LoadedUserProfile?
): String = when (userInfo.accountKind) {
    WikiUserAccountKind.ANONYMOUS_GUEST -> "评论区匿名访客 · 未绑定注册账号"
    WikiUserAccountKind.IP_ADDRESS -> {
        val count = profile?.contributions?.size ?: 0
        if (count > 0) "IP 访客 · 近期公开编辑 $count 条" else "IP 访客 · 公开编辑档案"
    }
    WikiUserAccountKind.MISSING -> "未在 THBWiki 注册的用户名"
    WikiUserAccountKind.REGISTERED -> {
        val parts = buildList {
            if (userInfo.userId > 0) add("UID #${userInfo.userId}")
            val primaryBadge = userInfo.badges.firstOrNull()?.label
            if (!primaryBadge.isNullOrBlank()) add(primaryBadge)
            if (!userInfo.registrationIso.isNullOrBlank()) {
                add("加入 ${UserProfileFormatters.formatTenureDuration(userInfo.registrationIso)}")
            }
        }
        parts.joinToString(" · ").ifBlank { "THBWiki 编者" }
    }
}

@Composable
internal fun organicAvatarShapeFor(userInfo: WikiUserInfo): Shape = when {
    userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS -> MaterialShapes.Clover4Leaf.toShape()
    userInfo.accountKind == WikiUserAccountKind.ANONYMOUS_GUEST ||
        userInfo.accountKind == WikiUserAccountKind.MISSING -> MaterialShapes.Ghostish.toShape()
    userInfo.isPrivilegedStaff -> MaterialShapes.Flower.toShape()
    userInfo.isBot -> MaterialShapes.Gem.toShape()
    else -> MaterialShapes.Cookie9Sided.toShape()
}

@Composable
internal fun MiniOrganicAvatar(
    userInfo: WikiUserInfo,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val shape = organicAvatarShapeFor(userInfo)
    val isRegistered = userInfo.accountKind == WikiUserAccountKind.REGISTERED
    val avatarRequest = remember(context, userInfo.avatarUrl) {
        ImageRequest.Builder(context)
            .data(userInfo.avatarUrl)
            .size(96, 96)
            .build()
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                if (isRegistered) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHighest
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = userInfo.username.take(1).uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (isRegistered) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (isRegistered && userInfo.userId > 0) {
            AsyncImage(
                model = avatarRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Borderless editorial monograph hero stage:
 * - Soft ambient avatar tint + subtle Gensokyo concentric orbital geometry
 * - Large organic `MaterialShapes` portrait with restrained slow-drift halo (disabled under reduceMotion)
 * - Authentic THBWiki user-group organic seals & integrated quick actions (`SplitButtonLayout`)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UserProfileHeroAtelier(
    profile: LoadedUserProfile,
    achievement: UserAchievementInfo?,
    userWikiPageTitle: String?,
    adaptive: ThbAdaptiveMetrics,
    collapsedFractionProvider: () -> Float,
    onAvatarClick: () -> Unit,
    onAchievementTitleClick: (UserAchievementInfo) -> Unit,
    onOpenTalkPage: () -> Unit,
    onOpenUserPageAsArticle: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onOpenContribsInBrowser: () -> Unit,
    onCopyLink: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val userInfo = profile.userInfo
    val reduceMotion = LocalThbReduceMotion.current
    val isDark = LocalThbDarkTheme.current
    val avatarShape = organicAvatarShapeFor(userInfo)
    val haloShape = MaterialShapes.SoftBurst.toShape()
    val sealShape = MaterialShapes.Burst.toShape()
    val isRegistered = userInfo.accountKind == WikiUserAccountKind.REGISTERED
    val avatarInteraction = remember { MutableInteractionSource() }
    val browserBtnInteraction = remember { MutableInteractionSource() }
    val ambientWashRequest = remember(context, userInfo.avatarUrl) {
        ImageRequest.Builder(context)
            .data(userInfo.avatarUrl)
            .size(96, 96)
            .crossfade(false)
            .build()
    }
    val portraitRequest = remember(context, userInfo.avatarUrl) {
        ImageRequest.Builder(context)
            .data(userInfo.avatarUrl)
            .size(256, 256)
            .build()
    }

    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val heroBaseColor = when (userInfo.accountKind) {
        WikiUserAccountKind.REGISTERED -> MaterialTheme.colorScheme.surfaceContainerLow
        WikiUserAccountKind.IP_ADDRESS -> MaterialTheme.colorScheme.surfaceContainerLow
        WikiUserAccountKind.ANONYMOUS_GUEST,
        WikiUserAccountKind.MISSING -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    // Tranquil editorial halo rotation (state read deferred to graphicsLayer to avoid 120Hz full-hero recomposition)
    val haloAngleState: State<Float> = if (reduceMotion || !isRegistered) {
        remember { mutableFloatStateOf(0f) }
    } else {
        val infinite = rememberInfiniteTransition(label = "profileHaloDrift")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 48_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "profileHaloRotation"
        )
    }

    val portraitOuterSize = if (adaptive.isMediumOrWider) 108.dp else 96.dp
    val portraitInnerSize = if (adaptive.isMediumOrWider) 90.dp else 80.dp

    Surface(
        shape = RoundedCornerShape(32.dp),
        color = heroBaseColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Subtle blurred ambient wash sourced from a downsampled avatar bitmap (prevents RenderEffect/FBO OOM)
            if (isRegistered && userInfo.userId > 0) {
                AsyncImage(
                    model = ambientWashRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .blur(56.dp)
                        .alpha(if (isDark) 0.16f else 0.11f)
                )
            }

            // Soft tonal scrim ensuring high contrast across light, dark, and Dynamic Color palettes
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to heroBaseColor.copy(alpha = if (isDark) 0.72f else 0.78f),
                            0.65f to heroBaseColor.copy(alpha = if (isDark) 0.88f else 0.90f),
                            1.0f to heroBaseColor.copy(alpha = 0.96f)
                        )
                    )
            )

            // Quiet Touhou-inspired concentric orbital arcs drawn in semantic theme tokens
            Canvas(modifier = Modifier.matchParentSize()) {
                val center = Offset(size.width * 0.92f, size.height * 0.14f)
                val arcColorPrimary = primary.copy(alpha = if (isDark) 0.11f else 0.08f)
                val arcColorTertiary = tertiary.copy(alpha = if (isDark) 0.09f else 0.07f)
                listOf(54.dp.toPx(), 92.dp.toPx(), 132.dp.toPx()).forEachIndexed { idx, r ->
                    drawCircle(
                        color = if (idx == 1) arcColorTertiary else arcColorPrimary,
                        radius = r,
                        center = center,
                        style = Stroke(width = 1.15.dp.toPx())
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // Organic Portrait Medallion (scroll scale read in draw phase to avoid scroll-frame recomposition)
                    Box(
                        modifier = Modifier
                            .size(portraitOuterSize)
                            .graphicsLayer {
                                val s = if (reduceMotion) 1f else safeNormalizedFraction(
                                    1f - 0.045f * safeNormalizedFraction(collapsedFractionProvider()),
                                    min = 0.95f,
                                    max = 1f
                                )
                                scaleX = s
                                scaleY = s
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { rotationZ = haloAngleState.value }
                                .clip(haloShape)
                                .background(
                                    when {
                                        userInfo.isPrivilegedStaff -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                                        isRegistered -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.62f)
                                        userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS ->
                                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                                        else -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f)
                                    }
                                )
                        )

                        Box(
                            modifier = Modifier
                                .size(portraitInnerSize)
                                .then(
                                    if (isRegistered && userInfo.userId > 0) {
                                        Modifier
                                            .expressivePressMotion(avatarInteraction, pressedScale = 0.92f)
                                            .clip(avatarShape)
                                            .clickable(
                                                interactionSource = avatarInteraction,
                                                indication = ripple(bounded = true),
                                                role = Role.Button,
                                                onClickLabel = "查看大图头像",
                                                onClick = onAvatarClick
                                            )
                                            .semantics {
                                                contentDescription = "${userInfo.username} 的头像，点击查看大图"
                                            }
                                    } else {
                                        Modifier.clip(avatarShape)
                                    }
                                )
                                .background(
                                    if (isRegistered) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isRegistered) {
                                Text(
                                    text = userInfo.username.take(1).uppercase(),
                                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                if (userInfo.userId > 0) {
                                    AsyncImage(
                                        model = portraitRequest,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = if (userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS) {
                                        Icons.Rounded.Public
                                    } else {
                                        Icons.Rounded.PersonOutline
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }

                        // Floating organic role seal
                        val cornerSeal = when {
                            userInfo.isPrivilegedStaff -> Triple(
                                Icons.Rounded.Verified,
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.onPrimary
                            )
                            userInfo.isBot -> Triple(
                                Icons.Rounded.SmartToy,
                                MaterialTheme.colorScheme.tertiary,
                                MaterialTheme.colorScheme.onTertiary
                            )
                            userInfo.accountKind == WikiUserAccountKind.IP_ADDRESS -> Triple(
                                Icons.Rounded.Public,
                                MaterialTheme.colorScheme.secondary,
                                MaterialTheme.colorScheme.onSecondary
                            )
                            else -> null
                        }
                        if (cornerSeal != null) {
                            Surface(
                                shape = sealShape,
                                color = cornerSeal.second,
                                border = BorderStroke(2.5.dp, heroBaseColor),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(28.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = cornerSeal.first,
                                        contentDescription = null,
                                        tint = cornerSeal.third,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Editorial Identity Column
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val eyebrow = when (userInfo.accountKind) {
                            WikiUserAccountKind.REGISTERED -> buildList {
                                add("THBWIKI 编者档案")
                                if (userInfo.userId > 0) add("#${userInfo.userId}")
                            }.joinToString(" · ")
                            WikiUserAccountKind.IP_ADDRESS -> "未登录旅人 · IP 地址编者"
                            WikiUserAccountKind.ANONYMOUS_GUEST -> "雾中访客 · 匿名评论"
                            WikiUserAccountKind.MISSING -> "未检索到注册账号"
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TouhouSparkleIcon(
                                size = 12.dp,
                                color = if (isRegistered) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = eyebrow,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.35.sp
                                ),
                                color = if (isRegistered) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Nickname + Soft Tonal Current Achievement Title Pill (shown only when present)
                        val titleText = achievement?.currentTitle?.takeIf { it.isNotBlank() }
                        CapturedAnimatedVisibility(
                            visible = titleText != null,
                            enter = wikiExpandTransition(),
                            exit = wikiCollapseTransition()
                        ) {
                            val titleInfo = achievement ?: return@CapturedAnimatedVisibility
                            val pillText = titleInfo.currentTitle.orEmpty()
                            val titleInteraction = remember(pillText) { MutableInteractionSource() }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                itemVerticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = userInfo.username,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.88f),
                                    modifier = Modifier
                                        .then(
                                            if (!titleInfo.currentTitleDescription.isNullOrBlank()) {
                                                Modifier
                                                    .expressivePressMotion(titleInteraction, pressedScale = 0.95f)
                                                    .clip(CircleShape)
                                                    .clickable(
                                                        interactionSource = titleInteraction,
                                                        indication = ripple(bounded = true),
                                                        role = Role.Button,
                                                        onClickLabel = "查看头衔成就说明",
                                                        onClick = { onAchievementTitleClick(titleInfo) }
                                                    )
                                            } else {
                                                Modifier
                                            }
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.WorkspacePremium,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = pillText,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        // User group organic seals
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            userInfo.badges.forEach { badge ->
                                UserGroupOrganicSeal(badge = badge)
                            }
                        }

                        // Secondary editorial metadata
                        val metaCaption = when (userInfo.accountKind) {
                            WikiUserAccountKind.REGISTERED -> buildList {
                                if (!userInfo.registrationIso.isNullOrBlank()) {
                                    add("${UserProfileFormatters.formatRegistrationDate(userInfo.registrationIso)} 入驻幻想乡")
                                }
                                UserProfileFormatters.formatGenderLabel(userInfo.gender)?.let { add(it) }
                            }.joinToString(" · ")
                            WikiUserAccountKind.IP_ADDRESS -> "仅展示该 IP 在站内留下的公开编辑记录"
                            WikiUserAccountKind.MISSING -> "该用户名可能尚未注册或已完成更名"
                            WikiUserAccountKind.ANONYMOUS_GUEST -> "评论未绑定注册身份，无法追踪个人编辑档案"
                        }
                        if (metaCaption.isNotBlank()) {
                            Text(
                                text = metaCaption,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Quick Actions Row: Official MD3E SplitButtonLayout + FilledTonalButton
                if (userInfo.accountKind != WikiUserAccountKind.ANONYMOUS_GUEST) {
                    var splitMenuExpanded by remember { mutableStateOf(false) }
                    val arrowRotation by animateFloatAsState(
                        targetValue = if (splitMenuExpanded) 180f else 0f,
                        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
                        label = "profileSplitMenuArrow"
                    )
                    val splitColors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box {
                            SplitButtonLayout(
                                leadingButton = {
                                    SplitButtonDefaults.TonalLeadingButton(
                                        onClick = onOpenTalkPage,
                                        colors = splitColors,
                                        contentPadding = PaddingValues(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Forum,
                                            contentDescription = null,
                                            modifier = Modifier.size(SplitButtonDefaults.LeadingIconSize)
                                        )
                                        Spacer(Modifier.width(7.dp))
                                        Text(
                                            text = "查看讨论页",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                },
                                trailingButton = {
                                    SplitButtonDefaults.TonalTrailingButton(
                                        checked = splitMenuExpanded,
                                        onCheckedChange = { splitMenuExpanded = it },
                                        colors = splitColors
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "更多用户操作",
                                            modifier = Modifier
                                                .size(SplitButtonDefaults.TrailingIconSize)
                                                .rotate(arrowRotation)
                                        )
                                    }
                                }
                            )

                            DropdownMenu(
                                expanded = splitMenuExpanded,
                                onDismissRequest = { splitMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (!userWikiPageTitle.isNullOrBlank()) "以独立词条阅读用户Wiki"
                                            else "以词条页阅读用户页"
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null) },
                                    onClick = {
                                        splitMenuExpanded = false
                                        onOpenUserPageAsArticle()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("在浏览器查看全部贡献") },
                                    leadingIcon = { Icon(Icons.Rounded.HistoryEdu, contentDescription = null) },
                                    onClick = {
                                        splitMenuExpanded = false
                                        onOpenContribsInBrowser()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("复制主页链接") },
                                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        splitMenuExpanded = false
                                        onCopyLink()
                                    }
                                )
                            }
                        }

                        FilledTonalButton(
                            onClick = onOpenInBrowser,
                            interactionSource = browserBtnInteraction,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .expressivePressMotion(browserBtnInteraction, pressedScale = 0.965f)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "在浏览器打开",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                } else {
                    FilledTonalButton(
                        onClick = onBack,
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("返回原词条")
                    }
                }
            }
        }
    }
}

@Composable
internal fun UserGroupOrganicSeal(
    badge: WikiUserGroupBadge,
    modifier: Modifier = Modifier
) {
    val (container, content, icon, emblemShape) = when (badge.tier) {
        UserGroupTier.ADMIN -> ProfileQuadruple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            Icons.Rounded.Shield,
            MaterialShapes.Burst.toShape()
        )
        UserGroupTier.EDITOR -> ProfileQuadruple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            Icons.Rounded.Verified,
            MaterialShapes.Cookie6Sided.toShape()
        )
        UserGroupTier.SPECIAL -> ProfileQuadruple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            Icons.Rounded.AutoAwesome,
            MaterialShapes.Clover4Leaf.toShape()
        )
        UserGroupTier.BOT -> ProfileQuadruple(
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurface,
            Icons.Rounded.SmartToy,
            MaterialShapes.Gem.toShape()
        )
        UserGroupTier.MEMBER -> ProfileQuadruple(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            Icons.Rounded.Badge,
            CircleShape
        )
    }

    Surface(
        shape = CircleShape,
        color = container,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(start = 5.dp, end = 11.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(emblemShape)
                    .background(content.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(11.dp)
                )
            }
            Text(
                text = badge.label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = content,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * Official Material 3 Expressive connected [ButtonGroup] + [TonalToggleButton] switcher for
 * 「个人主页 / 最近编辑」 with spring width expansion and inner-corner shape morphing.
 */
@Composable
internal fun UserProfileModeButtonGroup(
    selectedTab: Int,
    contributionCount: Int,
    hasMoreContributions: Boolean,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val countSuffix = when {
        contributionCount <= 0 -> ""
        hasMoreContributions -> " ($contributionCount+)"
        else -> " ($contributionCount)"
    }
    val items = listOf(
        Triple(0, "个人主页", Icons.Rounded.Badge),
        Triple(1, "最近编辑$countSuffix", Icons.Rounded.HistoryEdu)
    )
    val interactions = remember { List(items.size) { MutableInteractionSource() } }

    // Hoist @Composable MD3E connected button shapes outside the ButtonGroupScope DSL builder
    val leadingShapes = ButtonGroupDefaults.connectedLeadingButtonShapes()
    val middleShapes = ButtonGroupDefaults.connectedMiddleButtonShapes()
    val trailingShapes = ButtonGroupDefaults.connectedTrailingButtonShapes()
    val toggleColors = FilledTonalToggleButtonDefaults.colors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer
    )

    ButtonGroup(
        overflowIndicator = { menuState ->
            ButtonGroupDefaults.OverflowIndicator(menuState = menuState)
        },
        modifier = modifier.fillMaxWidth(),
        expandedRatio = if (reduceMotion) 0f else ButtonGroupDefaults.ExpandedRatio,
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { idx, (tabId, label, icon) ->
            val checked = selectedTab == tabId
            val shapes = when (idx) {
                0 -> leadingShapes
                items.lastIndex -> trailingShapes
                else -> middleShapes
            }
            val interactionSource = interactions[idx]
            customItem(
                buttonGroupContent = {
                    FilledTonalToggleButton(
                        checked = checked,
                        onCheckedChange = { if (!checked) onSelectTab(tabId) },
                        shapes = shapes,
                        interactionSource = interactionSource,
                        colors = toggleColors,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .then(if (reduceMotion) Modifier else Modifier.animateWidth(interactionSource))
                            .semantics { role = Role.Tab }
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                menuContent = { state ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        leadingIcon = { Icon(icon, contentDescription = null) },
                        onClick = {
                            onSelectTab(tabId)
                            state.dismiss()
                        }
                    )
                }
            )
        }
    }
}

@Composable
internal fun UserProfileErrorState(
    errorText: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.48f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 26.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = MaterialShapes.SoftBurst.toShape(),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.size(60.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            FilledTonalButton(
                onClick = onRetry,
                modifier = Modifier.heightIn(min = 44.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("重新加载")
            }
        }
    }
}
