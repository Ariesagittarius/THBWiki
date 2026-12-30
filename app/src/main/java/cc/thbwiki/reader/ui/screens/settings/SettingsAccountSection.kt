package cc.thbwiki.reader.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PersonAddAlt
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.auth.AuthUserSession
import cc.thbwiki.reader.data.auth.SavedAccountSummary
import cc.thbwiki.reader.data.settings.AccountSettingsSyncState
import coil.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun SettingsAccountSubScreen(
    authState: AuthSessionState,
    syncState: AccountSettingsSyncState,
    savedAccounts: List<SavedAccountSummary>,
    switchingAccountKey: String?,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onRequestLogin: () -> Unit,
    onRequestAddAccount: () -> Unit,
    onSwitchAccount: (SavedAccountSummary) -> Unit,
    onRemoveSavedAccount: (SavedAccountSummary) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onRefreshSync: () -> Unit,
    onOpenWebPreferences: () -> Unit,
    onRequestLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = rememberSettingsNeuralColors()
    val isSyncing = syncState is AccountSettingsSyncState.Syncing
    val isAnySwitching = switchingAccountKey != null
    var pendingRemoveAccount by remember { mutableStateOf<SavedAccountSummary?>(null) }

    NeuralSettingsPageScaffold(
        title = "管理账号",
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        modifier = modifier
    ) {
        when (authState) {
            is AuthSessionState.LoggedIn -> {
                val user = authState.user
                item(key = "account_header") {
                    AccountCompactHeaderCard(
                        user = user,
                        syncState = syncState
                    )
                }

                item(key = "account_actions") {
                    NeuralSettingsCard {
                        NeuralSettingsNavRow(
                            title = "个人主页",
                            leadingIcon = Icons.Outlined.AccountCircle,
                            onClick = { onOpenUserProfile(user.username, user.userId) }
                        )
                        NeuralSettingsDivider()
                        NeuralSettingsActionRow(
                            title = "同步账号偏好",
                            subtitle = when (syncState) {
                                is AccountSettingsSyncState.Syncing ->
                                    if (syncState.isSaving) "正在保存更改…" else "正在从站点同步…"
                                is AccountSettingsSyncState.Error ->
                                    syncState.message.ifBlank { "上次同步未完成，点击重试" }
                                is AccountSettingsSyncState.Synced -> {
                                    val time = remember(syncState.syncedAtMs) {
                                        SimpleDateFormat("HH:mm", Locale.getDefault())
                                            .format(Date(syncState.syncedAtMs))
                                    }
                                    "上次同步时间：$time"
                                }
                                AccountSettingsSyncState.LoggedOut -> null
                            },
                            leadingIcon = Icons.Outlined.Sync,
                            isLoading = isSyncing,
                            onClick = onRefreshSync
                        )
                        NeuralSettingsDivider()
                        NeuralSettingsNavRow(
                            title = "网页端参数设置",
                            subtitle = "密码、邮箱与安全",
                            leadingIcon = Icons.Outlined.Security,
                            isExternal = true,
                            onClick = onOpenWebPreferences
                        )
                    }
                }

                item(key = "account_multi_switcher") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        NeuralSettingsSectionLabel("多账号")
                        NeuralSettingsCard {
                            if (savedAccounts.size > 1) {
                                savedAccounts.forEachIndexed { index, account ->
                                    val isActive = account.userId == user.userId
                                    val isSwitchingThis = switchingAccountKey == account.accountKey
                                    SavedAccountRow(
                                        account = account,
                                        isActive = isActive,
                                        isSwitching = isSwitchingThis,
                                        enabled = !isAnySwitching,
                                        onSelect = {
                                            if (!isActive && !isAnySwitching) {
                                                onSwitchAccount(account)
                                            }
                                        },
                                        onRequestRemove = if (!isActive) {
                                            { pendingRemoveAccount = account }
                                        } else {
                                            null
                                        }
                                    )
                                    NeuralSettingsDivider()
                                }
                            }
                            NeuralSettingsActionRow(
                                title = "添加其他账号",
                                subtitle = "本地加密保存，随时切换",
                                leadingIcon = Icons.Outlined.PersonAddAlt,
                                onClick = {
                                    if (!isAnySwitching) onRequestAddAccount()
                                }
                            )
                        }
                    }
                }

                item(key = "account_logout") {
                    NeuralSettingsCard {
                        NeuralSettingsActionRow(
                            title = if (savedAccounts.size > 1) "退出当前账号" else "退出登录",
                            leadingIcon = Icons.AutoMirrored.Outlined.Logout,
                            isDestructive = true,
                            onClick = {
                                if (!isAnySwitching) onRequestLogout()
                            }
                        )
                    }
                }
            }

            is AuthSessionState.LoggingIn -> {
                item(key = "account_logging_in") {
                    NeuralSettingsCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = colors.accent,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "正在登录",
                                    fontSize = 16.sp,
                                    color = colors.titleText
                                )
                                if (authState.username.isNotBlank()) {
                                    Text(
                                        text = authState.username,
                                        fontSize = 13.5.sp,
                                        color = colors.subtitleText
                                    )
                                }
                            }
                        }
                    }
                }
            }

            is AuthSessionState.LoggedOut, is AuthSessionState.Error -> {
                if (savedAccounts.isNotEmpty()) {
                    item(key = "account_saved_list") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            NeuralSettingsSectionLabel("已保存账号")
                            NeuralSettingsCard {
                                savedAccounts.forEachIndexed { index, account ->
                                    if (index > 0) {
                                        NeuralSettingsDivider()
                                    }
                                    SavedAccountRow(
                                        account = account,
                                        isActive = false,
                                        isSwitching = switchingAccountKey == account.accountKey,
                                        enabled = !isAnySwitching,
                                        onSelect = {
                                            if (!isAnySwitching) onSwitchAccount(account)
                                        },
                                        onRequestRemove = { pendingRemoveAccount = account }
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "account_logged_out") {
                    NeuralSettingsCard {
                        NeuralSettingsActionRow(
                            title = if (savedAccounts.isNotEmpty()) "登录其他账号" else "登录 THBWiki 账号",
                            subtitle = "同步偏好与编辑设置",
                            leadingIcon = Icons.AutoMirrored.Outlined.Login,
                            onClick = onRequestLogin
                        )
                        NeuralSettingsDivider()
                        NeuralSettingsNavRow(
                            title = "网页端参数设置",
                            subtitle = "密码、邮箱与安全",
                            leadingIcon = Icons.Outlined.Security,
                            isExternal = true,
                            onClick = onOpenWebPreferences
                        )
                    }
                }
            }
        }
    }

    pendingRemoveAccount?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRemoveAccount = null },
            title = { Text("移除已保存账号") },
            text = {
                Text("将清除 ${target.username} 在本设备的加密会话，不影响当前登录状态。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRemoveAccount = null
                        onRemoveSavedAccount(target)
                    }
                ) {
                    Text(
                        text = "移除",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoveAccount = null }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun SavedAccountRow(
    account: SavedAccountSummary,
    isActive: Boolean,
    isSwitching: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    onRequestRemove: (() -> Unit)?
) {
    val colors = rememberSettingsNeuralColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(enabled = enabled && !isActive, onClick = onSelect)
            .padding(start = 18.dp, end = if (onRequestRemove != null) 8.dp else 18.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(colors.divider),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = account.username.take(1).uppercase(),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.titleText
            )
            if (account.userId > 0) {
                AsyncImage(
                    model = account.avatarUrl,
                    contentDescription = account.username,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = account.username,
                fontSize = 15.5.sp,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                color = colors.titleText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (isSwitching) "正在切换…" else account.primaryGroupLabel,
                fontSize = 12.5.sp,
                color = if (isSwitching) colors.accent else colors.subtitleText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        when {
            isSwitching -> {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = colors.accent,
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .size(18.dp)
                )
            }
            isActive -> {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "当前",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
            onRequestRemove != null -> {
                IconButton(
                    onClick = onRequestRemove,
                    enabled = enabled
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "移除 ${account.username}",
                        tint = colors.subtitleText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountCompactHeaderCard(
    user: AuthUserSession,
    syncState: AccountSettingsSyncState
) {
    val colors = rememberSettingsNeuralColors()
    val groupLabel = remember(user.badges) {
        user.badges.firstOrNull()?.label ?: "注册用户"
    }
    val statusSuffix = when (syncState) {
        is AccountSettingsSyncState.Error -> " · 同步未完成"
        else -> ""
    }

    NeuralSettingsCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(colors.divider),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = user.username.take(1).uppercase(),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.titleText
                )
                if (user.userId > 0) {
                    AsyncImage(
                        model = user.avatarUrl,
                        contentDescription = user.username,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = user.username,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.titleText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$groupLabel$statusSuffix",
                    fontSize = 13.5.sp,
                    color = if (syncState is AccountSettingsSyncState.Error) {
                        colors.destructive
                    } else {
                        colors.subtitleText
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
