package cc.thbwiki.reader.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatAlignLeft
import androidx.compose.material.icons.automirrored.outlined.WrapText
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.Highlight
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.SpaceBar
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import cc.thbwiki.reader.data.editor.LocalEditorPreferences
import cc.thbwiki.reader.data.editor.ParserFunctionDocStatus
import cc.thbwiki.reader.data.settings.EditorDefaultsSnapshot
import cc.thbwiki.reader.data.settings.WikiEditFont

@Composable
internal fun SettingsEditorSubScreen(
    editingFeaturesEnabled: Boolean,
    onEditingFeaturesEnabledChange: (Boolean) -> Unit,
    editorDefaults: EditorDefaultsSnapshot,
    isLoggedIn: Boolean,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onRequestLogin: () -> Unit,
    onOpenEditorView: () -> Unit,
    parserFunctionDocStatus: ParserFunctionDocStatus = ParserFunctionDocStatus(),
    onOpenParserFunctionDocCache: () -> Unit = {},
    onMinorDefaultChange: (Boolean) -> Unit,
    onForceEditSummaryChange: (Boolean) -> Unit,
    onUseEditWarningChange: (Boolean) -> Unit,
    onEditFontChange: (WikiEditFont) -> Unit,
    modifier: Modifier = Modifier
) {
    val fontEntries = WikiEditFont.entries
    val selectedFontIndex = fontEntries.indexOf(editorDefaults.editFont).coerceAtLeast(0)

    NeuralSettingsPageScaffold(
        title = "编辑",
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        modifier = modifier
    ) {
        item(key = "editor_master_switch") {
            NeuralSettingsCard {
                NeuralSettingsSwitchRow(
                    title = "启用编辑功能",
                    subtitle = "关闭后隐藏所有编辑入口",
                    leadingIcon = Icons.Outlined.EditNote,
                    checked = editingFeaturesEnabled,
                    onCheckedChange = onEditingFeaturesEnabledChange
                )
            }
        }

        if (editingFeaturesEnabled) {
            if (!isLoggedIn) {
                item(key = "editor_login_notice") {
                    NeuralSettingsLoginNotice(
                        message = "登录后可同步发布与编辑偏好",
                        onRequestLogin = onRequestLogin
                    )
                }
            }

            item(key = "editor_publish_section") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    NeuralSettingsSectionLabel("发布偏好")
                    NeuralSettingsCard {
                        NeuralSettingsSwitchRow(
                            title = "默认标记为小编辑",
                            leadingIcon = Icons.Outlined.EditNote,
                            checked = editorDefaults.minorDefault,
                            onCheckedChange = onMinorDefaultChange,
                            enabled = isLoggedIn
                        )
                        NeuralSettingsDivider()
                        NeuralSettingsSwitchRow(
                            title = "空白摘要提醒",
                            subtitle = "发布前提醒填写摘要",
                            leadingIcon = Icons.Outlined.RateReview,
                            checked = editorDefaults.forceEditSummary,
                            onCheckedChange = onForceEditSummaryChange,
                            enabled = isLoggedIn
                        )
                        NeuralSettingsDivider()
                        NeuralSettingsSwitchRow(
                            title = "未保存离开提醒",
                            subtitle = "有未保存更改时离开确认",
                            leadingIcon = Icons.Outlined.WarningAmber,
                            checked = editorDefaults.useEditWarning,
                            onCheckedChange = onUseEditWarningChange,
                            enabled = isLoggedIn
                        )
                        NeuralSettingsDivider()
                        NeuralSettingsPickerRow(
                            title = "编辑区字体",
                            options = fontEntries.map { it.displayLabel },
                            selectedIndex = selectedFontIndex,
                            onSelect = { idx -> onEditFontChange(fontEntries[idx]) },
                            leadingIcon = Icons.Outlined.FontDownload,
                            enabled = isLoggedIn
                        )
                    }
                }
            }

            item(key = "editor_local_view_entry") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    NeuralSettingsSectionLabel("编辑器")
                    NeuralSettingsCard {
                        NeuralSettingsNavRow(
                            title = "编辑器外观与辅助",
                            subtitle = "行号、换行与语法检查",
                            leadingIcon = Icons.Outlined.Tune,
                            onClick = onOpenEditorView
                        )
                        NeuralSettingsDivider()
                        val docSubtitle = when {
                            parserFunctionDocStatus.isLoading -> "正在下载…"
                            !parserFunctionDocStatus.isCached -> "未下载"
                            parserFunctionDocStatus.updateAvailable -> "有可用更新 · ${parserFunctionDocStatus.entryCount} 个函数"
                            else -> "已缓存 · ${parserFunctionDocStatus.entryCount} 个函数"
                        }
                        NeuralSettingsNavRow(
                            title = "解析函数文档",
                            subtitle = docSubtitle,
                            leadingIcon = Icons.Outlined.Functions,
                            onClick = onOpenParserFunctionDocCache
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsEditorViewSubScreen(
    localEditorPrefs: LocalEditorPreferences,
    onLocalEditorPrefsChange: ((LocalEditorPreferences) -> LocalEditorPreferences) -> Unit,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    NeuralSettingsPageScaffold(
        title = "编辑器外观与辅助",
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        modifier = modifier
    ) {
        item(key = "editor_view_display") {
            Column(modifier = Modifier.fillMaxWidth()) {
                NeuralSettingsSectionLabel("显示")
                NeuralSettingsCard {
                    NeuralSettingsSwitchRow(
                        title = "显示行号",
                        leadingIcon = Icons.Outlined.FormatListNumbered,
                        checked = localEditorPrefs.showLineNumbers,
                        onCheckedChange = { checked ->
                            onLocalEditorPrefsChange { it.copy(showLineNumbers = checked) }
                        }
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsSwitchRow(
                        title = "自动换行",
                        subtitle = "按屏幕宽度折行，关闭后可横向滚动",
                        leadingIcon = Icons.AutoMirrored.Outlined.WrapText,
                        checked = localEditorPrefs.wordWrap,
                        onCheckedChange = { checked ->
                            onLocalEditorPrefsChange { it.copy(wordWrap = checked) }
                        }
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsSwitchRow(
                        title = "高亮当前行",
                        leadingIcon = Icons.Outlined.Highlight,
                        checked = localEditorPrefs.highlightCurrentLine,
                        onCheckedChange = { checked ->
                            onLocalEditorPrefsChange { it.copy(highlightCurrentLine = checked) }
                        }
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsSwitchRow(
                        title = "显示不可见字符",
                        subtitle = "标出空格、制表符与零宽字符",
                        leadingIcon = Icons.Outlined.SpaceBar,
                        checked = localEditorPrefs.showInvisibleChars,
                        onCheckedChange = { checked ->
                            onLocalEditorPrefsChange { it.copy(showInvisibleChars = checked) }
                        }
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsSwitchRow(
                        title = "缩进参考线",
                        subtitle = "显示模板、表格与章节的层级参考线",
                        leadingIcon = Icons.AutoMirrored.Outlined.FormatAlignLeft,
                        checked = localEditorPrefs.showIndentGuides,
                        onCheckedChange = { checked ->
                            onLocalEditorPrefsChange { it.copy(showIndentGuides = checked) }
                        }
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsSwitchRow(
                        title = "粘性标题栏",
                        subtitle = "滚动时在顶部固定当前章节标题",
                        leadingIcon = Icons.Outlined.PushPin,
                        checked = localEditorPrefs.stickyScroll,
                        onCheckedChange = { checked ->
                            onLocalEditorPrefsChange { it.copy(stickyScroll = checked) }
                        }
                    )
                }
            }
        }

        item(key = "editor_view_assist") {
            Column(modifier = Modifier.fillMaxWidth()) {
                NeuralSettingsSectionLabel("输入与检查")
                NeuralSettingsCard {
                    NeuralSettingsSwitchRow(
                        title = "自动闭合括号与标签",
                        subtitle = "输入 [[、{{ 或 HTML 标签时自动补全",
                        leadingIcon = Icons.Outlined.Code,
                        checked = localEditorPrefs.autoCloseBracketsAndTags,
                        onCheckedChange = { checked ->
                            onLocalEditorPrefsChange { it.copy(autoCloseBracketsAndTags = checked) }
                        }
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsSwitchRow(
                        title = "匹配括号与标签",
                        subtitle = "高亮与光标相邻的配对符号",
                        leadingIcon = Icons.Outlined.DataObject,
                        checked = localEditorPrefs.bracketMatching,
                        onCheckedChange = { checked ->
                            onLocalEditorPrefsChange { it.copy(bracketMatching = checked) }
                        }
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsSwitchRow(
                        title = "高亮选中匹配项",
                        subtitle = "选中文字时，标出文档中的相同内容",
                        leadingIcon = Icons.Outlined.FindInPage,
                        checked = localEditorPrefs.highlightSelectionMatches,
                        onCheckedChange = { checked ->
                            onLocalEditorPrefsChange { it.copy(highlightSelectionMatches = checked) }
                        }
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsSwitchRow(
                        title = "本地语法检查",
                        subtitle = "提示未闭合标签、全角符号与参数异常",
                        leadingIcon = Icons.Outlined.BugReport,
                        checked = localEditorPrefs.enableLocalLint,
                        onCheckedChange = { checked ->
                            onLocalEditorPrefsChange { it.copy(enableLocalLint = checked) }
                        }
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsSwitchRow(
                        title = "十六进制颜色预览",
                        subtitle = "在源码中直接显示色值对应的色块",
                        leadingIcon = Icons.Outlined.Palette,
                        checked = localEditorPrefs.enableColorPreview,
                        onCheckedChange = { checked ->
                            onLocalEditorPrefsChange { it.copy(enableColorPreview = checked) }
                        }
                    )
                }
            }
        }
    }
}
