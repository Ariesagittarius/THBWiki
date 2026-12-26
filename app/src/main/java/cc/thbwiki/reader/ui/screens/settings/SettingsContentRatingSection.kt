package cc.thbwiki.reader.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.settings.ContentRatingPolicy

private val CONTENT_RATING_OPTIONS = listOf("隐藏", "显示")

@Composable
internal fun SettingsContentRatingSection(
    policy: ContentRatingPolicy,
    isLoggedIn: Boolean,
    onRequestLogin: () -> Unit,
    onShowR15Change: (Boolean) -> Unit,
    onShowR18Change: (Boolean) -> Unit,
    onShowR18GChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SettingsSectionHeader(
            title = "内容分级与安全",
            badge = "账号同步"
        )

        if (!isLoggedIn) {
            SettingsLoginRequiredNotice(
                message = "未登录默认隐藏全部分级图片，登录后可同步站点显示策略",
                onRequestLogin = onRequestLogin
            )
        }

        SettingsGroupedContainer {
            SettingsConnectedChoiceSegmentedRow(
                title = "擦边球作品（R-15）",
                supportingText = "控制标记为 R-15 的封面与词条插图显示方式",
                options = CONTENT_RATING_OPTIONS,
                selectedIndex = if (isLoggedIn && policy.showR15) 1 else 0,
                onSelect = { idx -> onShowR15Change(idx == 1) },
                leadingIcon = Icons.Rounded.Shield,
                enabled = isLoggedIn,
                index = 0,
                count = 3
            )
            SettingsConnectedChoiceSegmentedRow(
                title = "限制浏览的作品（R-18）",
                supportingText = "控制标记为 R-18 的图片，隐藏时可单图点按临时查看",
                options = CONTENT_RATING_OPTIONS,
                selectedIndex = if (isLoggedIn && policy.showR18) 1 else 0,
                onSelect = { idx -> onShowR18Change(idx == 1) },
                leadingIcon = Icons.Rounded.VisibilityOff,
                enabled = isLoggedIn,
                index = 1,
                count = 3
            )
            SettingsConnectedChoiceSegmentedRow(
                title = "猎奇作品（R-18G）",
                supportingText = "控制标记为 R-18G 的高敏感图片显示方式",
                options = CONTENT_RATING_OPTIONS,
                selectedIndex = if (isLoggedIn && policy.showR18G) 1 else 0,
                onSelect = { idx -> onShowR18GChange(idx == 1) },
                leadingIcon = Icons.Rounded.WarningAmber,
                enabled = isLoggedIn,
                index = 2,
                count = 3
            )
        }
    }
}
