package cc.thbwiki.reader.ui.screens.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import cc.thbwiki.reader.data.settings.ContentRatingPolicy

@Composable
internal fun SettingsContentRatingSubScreen(
    policy: ContentRatingPolicy,
    isLoggedIn: Boolean,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onRequestLogin: () -> Unit,
    onShowR15Change: (Boolean) -> Unit,
    onShowR18Change: (Boolean) -> Unit,
    onShowR18GChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    NeuralSettingsPageScaffold(
        title = "内容分级",
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        modifier = modifier
    ) {
        if (!isLoggedIn) {
            item(key = "rating_login_notice") {
                NeuralSettingsLoginNotice(
                    message = "登录后可同步分级显示设置",
                    onRequestLogin = onRequestLogin
                )
            }
        }

        item(key = "rating_switches") {
            NeuralSettingsCard {
                NeuralSettingsSwitchRow(
                    title = "显示 R-15 内容",
                    subtitle = "直接显示 R-15 图片",
                    leadingIcon = Icons.Outlined.Shield,
                    checked = isLoggedIn && policy.showR15,
                    onCheckedChange = onShowR15Change,
                    enabled = isLoggedIn
                )
                NeuralSettingsDivider()
                NeuralSettingsSwitchRow(
                    title = "显示 R-18 内容",
                    subtitle = "直接显示 R-18 图片",
                    leadingIcon = Icons.Outlined.VisibilityOff,
                    checked = isLoggedIn && policy.showR18,
                    onCheckedChange = onShowR18Change,
                    enabled = isLoggedIn
                )
                NeuralSettingsDivider()
                NeuralSettingsSwitchRow(
                    title = "显示 R-18G 内容",
                    subtitle = "直接显示 R-18G 图片",
                    leadingIcon = Icons.Outlined.WarningAmber,
                    checked = isLoggedIn && policy.showR18G,
                    onCheckedChange = onShowR18GChange,
                    enabled = isLoggedIn
                )
            }
        }
    }
}
