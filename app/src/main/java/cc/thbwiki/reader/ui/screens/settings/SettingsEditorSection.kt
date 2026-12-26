package cc.thbwiki.reader.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.settings.EditorDefaultsSnapshot
import cc.thbwiki.reader.data.settings.WikiEditFont

@Composable
internal fun SettingsEditorSection(
    editorDefaults: EditorDefaultsSnapshot,
    isLoggedIn: Boolean,
    onRequestLogin: () -> Unit,
    onMinorDefaultChange: (Boolean) -> Unit,
    onForceEditSummaryChange: (Boolean) -> Unit,
    onUseEditWarningChange: (Boolean) -> Unit,
    onEditFontChange: (WikiEditFont) -> Unit,
    modifier: Modifier = Modifier
) {
    val fontEntries = WikiEditFont.entries
    val selectedFontIndex = fontEntries.indexOf(editorDefaults.editFont).coerceAtLeast(0)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SettingsSectionHeader(
            title = "编辑偏好",
            badge = "账号同步"
        )

        if (!isLoggedIn) {
            SettingsLoginRequiredNotice(
                message = "登录后可同步编辑偏好至 THBWiki 账号",
                onRequestLogin = onRequestLogin
            )
        }

        SettingsGroupedContainer {
            SettingsSwitchSegmentedRow(
                title = "默认标记为小编辑",
                supportingText = "进入编辑器时默认勾选小编辑属性",
                leadingIcon = Icons.Rounded.EditNote,
                checked = editorDefaults.minorDefault,
                onCheckedChange = onMinorDefaultChange,
                enabled = isLoggedIn,
                index = 0,
                count = 4
            )
            SettingsSwitchSegmentedRow(
                title = "空白编辑摘要提醒",
                supportingText = "发布前若未填写编辑摘要则弹窗提示确认",
                leadingIcon = Icons.Rounded.RateReview,
                checked = editorDefaults.forceEditSummary,
                onCheckedChange = onForceEditSummaryChange,
                enabled = isLoggedIn,
                index = 1,
                count = 4
            )
            SettingsSwitchSegmentedRow(
                title = "未保存离开警告",
                supportingText = "存在未发布改动时退出编辑器前弹窗确认",
                leadingIcon = Icons.Rounded.WarningAmber,
                checked = editorDefaults.useEditWarning,
                onCheckedChange = onUseEditWarningChange,
                enabled = isLoggedIn,
                index = 2,
                count = 4
            )
            SettingsConnectedChoiceSegmentedRow(
                title = "编辑区字体样式",
                supportingText = "作用于 Wikitext 源码编辑区域",
                options = fontEntries.map { it.displayLabel },
                selectedIndex = selectedFontIndex,
                onSelect = { idx -> onEditFontChange(fontEntries[idx]) },
                leadingIcon = Icons.Rounded.FontDownload,
                enabled = isLoggedIn,
                index = 3,
                count = 4
            )
        }
    }
}
