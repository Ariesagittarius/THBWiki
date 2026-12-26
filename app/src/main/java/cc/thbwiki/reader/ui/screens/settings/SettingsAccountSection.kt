package cc.thbwiki.reader.ui.screens.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.auth.AuthUserSession
import cc.thbwiki.reader.data.model.UserGroupTier
import cc.thbwiki.reader.data.model.UserProfileFormatters
import cc.thbwiki.reader.data.model.WikiUserGroupBadge
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.settings.AccountSettingsSyncState
import cc.thbwiki.reader.ui.components.authOrganicAvatarShape
import cc.thbwiki.reader.ui.components.expressivePressMotion
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsAccountBannerCard(
    authState: AuthSessionState,
    syncState: AccountSettingsSyncState,
    onRequestLogin: () -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onRefreshSync: () -> Unit,
    onRequestLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 0.8.dp,
            color = if (authState is AuthSessionState.LoggedIn) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.58f)
            }
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        AnimatedContent(
            targetState = authState,
            contentKey = { state ->
                when (state) {
                    is AuthSessionState.LoggedIn -> "in_${state.user.userId}_${state.user.username}"
                    is AuthSessionState.LoggingIn -> "logging_in"
                    is AuthSessionState.LoggedOut, is AuthSessionState.Error -> "out"
                }
            },
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec)
                }
            },
            label = "settingsHubAccountBanner"
        ) { state ->
            when (state) {
                is AuthSessionState.LoggedIn -> {
                    LoggedInAccountBannerContent(
                        user = state.user,
                        syncState = syncState,
                        onOpenUserProfile = onOpenUserProfile,
                        onRefreshSync = onRefreshSync,
                        onRequestLogout = onRequestLogout
                    )
                }

                is AuthSessionState.LoggingIn -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            LoadingIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "正在登录 THBWiki…",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (state.username.isNotBlank()) {
                                    Text(
                                        text = state.username,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        LinearWavyProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            amplitude = if (reduceMotion) 0f else 1f,
                            wavelength = 22.dp
                        )
                    }
                }

                is AuthSessionState.LoggedOut, is AuthSessionState.Error -> {
                    val loginInteraction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(MaterialShapes.Cookie9Sided.toShape())
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PersonOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "未登录 THBWiki 账号",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "登录后同步编辑、最近更改与隐藏分类设置",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(
                            onClick = onRequestLogin,
                            shape = CircleShape,
                            interactionSource = loginInteraction,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .expressivePressMotion(loginInteraction)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Login,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "登录",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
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
private fun LoggedInAccountBannerContent(
    user: AuthUserSession,
    syncState: AccountSettingsSyncState,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onRefreshSync: () -> Unit,
    onRequestLogout: () -> Unit
) {
    val wikiUserInfo = remember(user) { user.toWikiUserInfo() }
    val avatarShape = authOrganicAvatarShape(wikiUserInfo)
    val profileInteraction = remember(user.userId) { MutableInteractionSource() }
    val isSyncing = syncState is AccountSettingsSyncState.Syncing

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .expressivePressMotion(profileInteraction, pressedScale = 0.985f)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(
                        interactionSource = profileInteraction,
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClickLabel = "查看 ${user.username} 的个人主页",
                        onClick = { onOpenUserProfile(user.username, user.userId) }
                    )
                    .semantics(mergeDescendants = true) {
                        contentDescription = "查看 ${user.username} 的个人主页"
                    }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(avatarShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = user.username.take(1).uppercase(),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (user.userId > 0) {
                        AsyncImage(
                            model = user.avatarUrl,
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = user.username,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (user.badges.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            user.badges.take(4).forEach { badge ->
                                SettingsGroupBadgePill(badge = badge)
                            }
                        }
                    }
                }
            }

            IconButton(
                onClick = onRefreshSync,
                enabled = !isSyncing
            ) {
                if (isSyncing) {
                    LoadingIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "手动同步账号设置",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        SyncStatusBar(syncState = syncState)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = { onOpenUserProfile(user.username, user.userId) },
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 42.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountCircle,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "个人主页",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            OutlinedButton(
                onClick = onRequestLogout,
                shape = CircleShape,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                ),
                border = BorderStroke(
                    width = 0.9.dp,
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.42f)
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                modifier = Modifier.heightIn(min = 42.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "退出登录",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun SyncStatusBar(syncState: AccountSettingsSyncState) {
    val (bg, fg, icon, text) = when (syncState) {
        is AccountSettingsSyncState.Syncing -> {
            QuadVisual(
                bg = MaterialTheme.colorScheme.surfaceContainer,
                fg = MaterialTheme.colorScheme.primary,
                icon = null,
                text = if (syncState.isSaving) "正在保存设置至账号…" else "正在同步账号设置…"
            )
        }
        is AccountSettingsSyncState.Synced -> {
            val timeLabel = remember(syncState.syncedAtMs) {
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(syncState.syncedAtMs))
            }
            QuadVisual(
                bg = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                fg = MaterialTheme.colorScheme.onSecondaryContainer,
                icon = Icons.Rounded.CloudDone,
                text = "已与账号同步 · $timeLabel"
            )
        }
        is AccountSettingsSyncState.Error -> {
            QuadVisual(
                bg = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                fg = MaterialTheme.colorScheme.onErrorContainer,
                icon = Icons.Rounded.CloudOff,
                text = syncState.message.ifBlank { "账号设置同步失败，点右上角可重试" }
            )
        }
        AccountSettingsSyncState.LoggedOut -> return
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(16.dp)
                )
            } else {
                LoadingIndicator(
                    color = fg,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = fg,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class QuadVisual(
    val bg: androidx.compose.ui.graphics.Color,
    val fg: androidx.compose.ui.graphics.Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector?,
    val text: String
)

@Composable
private fun SettingsGroupBadgePill(
    badge: WikiUserGroupBadge,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (badge.tier) {
        UserGroupTier.ADMIN ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        UserGroupTier.EDITOR ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        UserGroupTier.SPECIAL ->
            MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        UserGroupTier.BOT, UserGroupTier.MEMBER ->
            MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = CircleShape,
        color = bg,
        modifier = modifier
    ) {
        Text(
            text = badge.label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
internal fun SettingsAccountProfileSection(
    user: AuthUserSession?,
    currentTitleLabel: String? = null,
    onOpenTitlesAndAchievements: () -> Unit,
    onOpenWebPreferences: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SettingsSectionHeader(title = "账号与资料")

        SettingsGroupedContainer {
            if (user != null) {
                val groupText = remember(user.groups) {
                    user.badges.joinToString(" · ") { it.label }.ifBlank { "注册用户" }
                }
                val regDateText = remember(user.registrationIso) {
                    UserProfileFormatters.formatRegistrationDate(user.registrationIso)
                }
                val editCountText = remember(user.editCount) {
                    "${UserProfileFormatters.formatEditCount(user.editCount)} 次"
                }
                val totalRows = 7

                SettingsInfoSegmentedRow(
                    label = "用户名",
                    value = user.username,
                    leadingIcon = Icons.Rounded.Badge,
                    index = 0,
                    count = totalRows
                )
                SettingsInfoSegmentedRow(
                    label = "UID",
                    value = "#${user.userId}",
                    leadingIcon = Icons.Rounded.Tag,
                    index = 1,
                    count = totalRows
                )
                SettingsInfoSegmentedRow(
                    label = "用户组",
                    value = groupText,
                    leadingIcon = Icons.Rounded.Groups,
                    index = 2,
                    count = totalRows
                )
                SettingsInfoSegmentedRow(
                    label = "编辑数",
                    value = editCountText,
                    leadingIcon = Icons.Rounded.EditNote,
                    index = 3,
                    count = totalRows
                )
                SettingsInfoSegmentedRow(
                    label = "注册时间",
                    value = regDateText,
                    leadingIcon = Icons.Rounded.CalendarMonth,
                    index = 4,
                    count = totalRows
                )
                SettingsActionSegmentedRow(
                    title = "头衔及成就",
                    supportingText = currentTitleLabel?.takeIf { it.isNotBlank() }
                        ?.let { "当前佩戴：〈$it〉" }
                        ?: "切换个人头衔并查看成就进度",
                    leadingIcon = Icons.Rounded.EmojiEvents,
                    trailingContent = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "进入头衔及成就",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    onClick = onOpenTitlesAndAchievements,
                    index = 5,
                    count = totalRows
                )
                SettingsActionSegmentedRow(
                    title = "在浏览器中管理密码与安全设置",
                    supportingText = "打开 ${ThbWikiSiteConfig.PRIMARY_HOST} 特殊:参数设置",
                    leadingIcon = Icons.Rounded.Security,
                    trailingContent = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "在外部浏览器打开",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = onOpenWebPreferences,
                    index = 6,
                    count = totalRows
                )
            } else {
                SettingsActionSegmentedRow(
                    title = "头衔及成就",
                    supportingText = "登录后可查看成就进度并切换个人头衔",
                    leadingIcon = Icons.Rounded.EmojiEvents,
                    trailingContent = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "进入头衔及成就",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    onClick = onOpenTitlesAndAchievements,
                    index = 0,
                    count = 2
                )
                SettingsActionSegmentedRow(
                    title = "在浏览器中管理密码与安全设置",
                    supportingText = "打开 ${ThbWikiSiteConfig.PRIMARY_HOST} 特殊:参数设置",
                    leadingIcon = Icons.Rounded.Security,
                    trailingContent = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "在外部浏览器打开",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = onOpenWebPreferences,
                    index = 1,
                    count = 2
                )
            }
        }
    }
}
